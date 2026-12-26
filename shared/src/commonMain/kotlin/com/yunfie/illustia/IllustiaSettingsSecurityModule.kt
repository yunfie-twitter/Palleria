package com.yunfie.illustia

import com.yunfie.illustia.models.HomeFeedKind
import com.yunfie.illustia.models.Restrict
import com.yunfie.illustia.models.SearchAgeRestriction
import com.yunfie.illustia.models.SearchBookmarkFilter
import com.yunfie.illustia.models.SearchDuration
import com.yunfie.illustia.models.SearchSort
import com.yunfie.illustia.models.SearchTarget
import com.yunfie.illustia.models.SearchWorkType
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.ViewModelDepsApi
import com.yunfie.illustia.platform.currentTimeMillis
import com.yunfie.illustia.security.LockoutPolicy
import com.yunfie.illustia.settings.AppHapticMode
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.STARTUP_VIEW_HISTORY_LIMIT
import com.yunfie.illustia.ui.screens.CalculatorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MIN_NOVEL_FONT_SIZE = 12f
private const val MAX_NOVEL_FONT_SIZE = 32f
private const val MIN_TTS_SPEECH_RATE = 0.5f
private const val MAX_TTS_SPEECH_RATE = 2.5f
private const val MIN_TTS_PITCH = 0.5f
private const val MAX_TTS_PITCH = 2.0f

private fun canRefreshProfileOnStartup(
    settings: com.yunfie.illustia.settings.AppSettings,
    isLocked: Boolean,
): Boolean = settings.isLoggedIn && !isLocked && !settings.privacyModeEnabled

/** Settings mutations, app/privacy locking, and calculator-backed unlock behavior. */
@Suppress("LargeClass")
abstract class IllustiaSettingsSecurityModule(
    deps: ViewModelDepsApi,
) : IllustiaViewModelFoundation(deps) {
    abstract fun refreshHome(forceRefresh: Boolean = false)

    abstract fun submitSearch(
        word: String = _uiState.value.searchDraft,
        forceRefresh: Boolean = false,
    )

    final override fun submitSearchFromBrowse(query: String) {
        submitSearch(word = query, forceRefresh = false)
    }

    fun loadDeferredStartupData() {
        if (!deferredStartupDataStarted.compareAndSet(false, true)) return
        observeAppUpdateDownloadWorkerProgress()

        viewModelScope.launch(Dispatchers.Default) {
            val fullSettings = repository.readSettings(STARTUP_VIEW_HISTORY_LIMIT)
            val normalizedFullSettings =
                if (fullSettings.useDynamicColor && !deviceProfile.supportsDynamicColor) {
                    fullSettings.copy(useDynamicColor = false)
                } else {
                    fullSettings
                }
            if (normalizedFullSettings != fullSettings) {
                repository.saveSettings(normalizedFullSettings, fullSettings)
            }
            _uiState.update { current ->
                val hydratedSettings = current.settings.withHydratedRoomCollections(normalizedFullSettings)
                current.withSettings(hydratedSettings).copy(
                    currentAccount = current.currentAccount ?: hydratedSettings.resolveLoggedInAccount(),
                )
            }

            val activeSettings = _uiState.value.settings
            if (canRefreshProfileOnStartup(activeSettings, _uiState.value.appLocked)) {
                launch {
                    refreshCurrentAccountProfile(activeSettings)
                }
            }
        }
    }

    override fun loadFullViewHistory() {
        viewModelScope.launch(Dispatchers.Default) {
            val fullHistory = repository.readFullViewHistory()
            val bookmarkedIds =
                _uiState.value.bookmarkItems
                    .asSequence()
                    .map { it.id }
                    .toSet()
            val syncedHistory =
                if (bookmarkedIds.isNotEmpty()) {
                    fullHistory.map { illust ->
                        if (illust.id in bookmarkedIds && !illust.isBookmarked) {
                            illust.copy(isBookmarked = true)
                        } else {
                            illust
                        }
                    }
                } else {
                    fullHistory
                }
            _uiState.update { current ->
                current.withSettings(current.settings.copy(viewHistory = syncedHistory))
            }
        }
    }

    override fun loadInitialHomeIfNeeded() {
        val state = _uiState.value
        if (state.homeItems.isNotEmpty()) return
        if (state.settings.refreshToken.isBlank()) {
            // ゲストは推薦フィード（要ログイン）が使えないため、ランキングを初期表示にする。
            if (state.settings.browseAsGuest && state.homeKind != HomeFeedKind.Ranking) {
                _uiState.update { it.copy(homeKind = HomeFeedKind.Ranking) }
            }
            if (state.homeKind == HomeFeedKind.Ranking) refreshHome()
            return
        }
        refreshHome()
    }

    override fun updateRefreshToken(value: String) {
        updateSettings { it.copy(refreshToken = value) }
    }

    fun updateBookmarkUserId(value: String) {
        updateSettings { it.copy(bookmarkUserId = value.toLongOrNull()) }
        viewModelScope.launch(Dispatchers.Default) {
            refreshCurrentAccountProfile(_uiState.value.settings)
        }
    }

    fun completeOnboardingSetup() {
        updateSettings { it.copy(onboardingSetupCompleted = true) }
    }

    fun continueAsGuest() {
        // ゲスト閲覧を永続化し、設定ページ表示後に本編へ遷移できるよう状態を更新する。
        updateSettings { it.copy(onboardingSetupCompleted = true, browseAsGuest = true) }
    }

    fun testPixivConnection() {
        if (_uiState.value.connectionTestState == ConnectionTestState.Testing) return
        _uiState.update { it.copy(connectionTestState = ConnectionTestState.Testing) }
        viewModelScope.launch(Dispatchers.Default) {
            val ok =
                runCatching {
                    repository.trendingTags(forceRefresh = true)
                }.isSuccess
            val mode = _uiState.value.settings.pixivNetworkMode
            _uiState.update {
                it.copy(
                    connectionTestState =
                        if (ok) {
                            ConnectionTestState.Success
                        } else {
                            ConnectionTestState.Failed(mode)
                        },
                )
            }
        }
    }

    /** 認証必須の操作の前に呼ぶ。未ログインなら「ログインが必要です」を出して false を返す。 */
    protected fun requireLogin(): Boolean {
        if (_uiState.value.settings.isLoggedIn) return true
        _uiState.update { it.copy(message = str(StringKey.ErrorLoginRequired)) }
        return false
    }

    fun updateAppLanguage(value: String) {
        updateSettings { it.copy(appLanguage = value) }
    }

    fun updateAppFont(value: String) {
        updateSettings { it.copy(appFont = value) }
    }

    fun updateThemeMode(value: String) {
        updateSettings { it.copy(themeMode = value) }
    }

    fun updateUseDynamicColor(value: Boolean) {
        updateSettings {
            it.copy(useDynamicColor = value && deviceProfile.supportsDynamicColor)
        }
    }

    fun updateSeedColor(value: Long) {
        updateSettings { it.copy(seedColor = value) }
    }

    fun updateAllowR18(value: Boolean) {
        updateSettings { it.copy(allowR18 = value) }
    }

    fun updateAllowR18G(value: Boolean) {
        updateSettings { it.copy(allowR18G = value) }
    }

    fun updateHighQuality(value: Boolean) {
        updateSettings { it.copy(highQualityImages = value) }
    }

    fun updateWideColorGamut(value: Boolean) {
        updateSettings { it.copy(wideColorGamutEnabled = value) }
    }

    fun updateSmoothTransitions(value: Boolean) {
        updateSettings { it.copy(smoothTransitions = value) }
    }

    fun updateHapticMode(value: String) {
        updateSettings { it.copy(hapticMode = value) }
    }

    fun updateHapticsEnabled(enabled: Boolean) {
        updateHapticMode(if (enabled) AppHapticMode.Rich.value else AppHapticMode.Off.value)
    }

    fun requestPermissionRationale(type: PermissionRationaleType) {
        _uiState.update { it.copy(pendingPermissionRationale = type) }
    }

    fun dismissPermissionRationale() {
        _uiState.update { it.copy(pendingPermissionRationale = null) }
    }

    fun updatePrefetchImages(value: Boolean) {
        updateSettings { it.copy(prefetchImages = value) }
    }

    fun updateAutoLoadMore(value: Boolean) {
        updateSettings { it.copy(autoLoadMore = value) }
    }

    fun updateNotchOptimization(value: Boolean) {
        updateSettings { it.copy(notchOptimization = value) }
    }

    override fun updateConfirmOnLongPressSave(value: Boolean) {
        updateSettings { it.copy(confirmOnLongPressSave = value) }
    }

    fun updateDoubleBackToExit(value: Boolean) {
        updateSettings { it.copy(doubleBackToExit = value) }
    }

    fun updateSecureWindow(value: Boolean) {
        updateSettings { it.copy(secureWindow = value) }
    }

    // ─── Privacy Mode 設定値更新 ────────────────────────────────────────────────

    override fun updatePrivacyModeAutoLockTiming(value: String) {
        updateSettings { it.copy(privacyModeAutoLockTiming = value) }
    }

    override fun updateHideRecents(value: Boolean) {
        updateSettings { it.copy(hideRecents = value) }
    }

    override fun updateHideNotifications(value: Boolean) {
        updateSettings { it.copy(hideNotifications = value) }
    }

    override fun updateSendTelemetry(value: Boolean) {
        updateSettings { it.copy(sendTelemetry = value) }
        telemetryControl.setEnabled(value)
    }

    override fun updateDiscordRpcEnabled(value: Boolean) {
        updateSettings { it.copy(discordRpcEnabled = value) }
    }

    override fun updateDiscordToken(value: String) {
        updateSettings { it.copy(discordToken = value) }
    }

    override fun updateDiscordApplicationId(value: String) {
        updateSettings { it.copy(discordApplicationId = value) }
    }

    override fun updateDiscordRpcShowArtworkDetails(value: Boolean) {
        updateSettings { it.copy(discordRpcShowArtworkDetails = value) }
    }

    override fun updateDiscordRpcShowButtons(value: Boolean) {
        updateSettings { it.copy(discordRpcShowButtons = value) }
    }

    override fun updateDiscordRpcShowLogs(value: Boolean) {
        updateSettings { it.copy(discordRpcShowLogs = value) }
    }

    override fun updateDummyAppName(value: String) {
        if (value.isNotBlank() && value.length <= 30) {
            updateSettings { it.copy(dummyAppName = value) }
        }
    }

    override fun updateDummyIconVariant(value: String) {
        updateSettings { it.copy(dummyIconVariant = value) }
    }

    override suspend fun verifyCurrentUnlockCode(code: String): Boolean = settingsStore.verifyUnlockCode(code)

    fun applyDummyIconSettings() {
        val settings = _uiState.value.settings
        applyDummyAppIcon(settings.privacyModeEnabled, settings.appIconVariant)
    }

    override suspend fun changeUnlockCode(
        currentCode: String,
        newCode: String,
    ): Boolean {
        if (settingsStore.isValidUnlockCode(newCode) && settingsStore.verifyUnlockCode(currentCode)) {
            settingsStore.saveUnlockCodeHash(newCode)
            return true
        }
        return false
    }

    fun applyDummyAppIcon(
        enabled: Boolean,
        appIconVariant: String = _uiState.value.settings.appIconVariant,
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            appIconSwitcher.apply(enabled, appIconVariant)
        }
    }

    fun updateAppIconVariant(value: String) {
        updateSettings { it.copy(appIconVariant = value) }
    }

    override fun updateNavigationOrder(value: List<String>) {
        val allowed = setOf("home", "search", "shorts", "bookmarks", "ranking", "more")
        val normalized = value.filter { it in allowed }.distinct()
        updateSettings { it.copy(navigationOrder = normalized.ifEmpty { it.navigationOrder }) }
    }

    override fun updateHiddenNavigationTabs(value: List<String>) {
        val allowed = setOf("home", "search", "shorts", "bookmarks", "ranking", "more")
        updateSettings { it.copy(hiddenNavigationTabs = value.filter { id -> id in allowed }.distinct()) }
    }

    override fun updateNavigationStyle(value: String) {
        updateSettings { it.copy(navigationStyle = value.takeIf { style -> style in setOf("standard", "floating", "auto") } ?: "standard") }
    }

    fun updateArtworkThemeEnabled(value: Boolean) {
        updateSettings { it.copy(artworkThemeEnabled = value) }
    }

    override fun updateShowCardTitle(value: Boolean) {
        updateSettings { it.copy(showCardTitle = value) }
    }

    override fun updateShowCardArtist(value: Boolean) {
        updateSettings { it.copy(showCardArtist = value) }
    }

    override fun updateShowCardTags(value: Boolean) {
        updateSettings { it.copy(showCardTags = value) }
    }

    override fun updateShowCardBookmarkCount(value: Boolean) {
        updateSettings { it.copy(showCardBookmarkCount = value) }
    }

    override fun updateShowCardBookmarkButton(value: Boolean) {
        updateSettings { it.copy(showCardBookmarkButton = value) }
    }

    override fun updateDetailSectionOrder(value: List<String>) {
        val allowed = setOf("artist", "tags", "description", "related")
        val normalized = value.filter { it in allowed }.distinct()
        updateSettings { it.copy(detailSectionOrder = normalized.ifEmpty { it.detailSectionOrder }) }
    }

    override fun updateSkipConfirmOnDetailSave(value: Boolean) {
        updateSettings { it.copy(skipConfirmOnDetailSave = value) }
    }

    override fun updateShortsFeedEnabled(value: Boolean) {
        updateSettings { it.copy(shortsFeedEnabled = value) }
    }

    override fun updateHideHomeNovelButton(value: Boolean) {
        updateSettings { it.copy(hideHomeNovelButton = value) }
    }

    override fun updateShowAiBadge(value: Boolean) {
        updateSettings { it.copy(showAiBadge = value) }
    }

    override fun updateShowR18Badge(value: Boolean) {
        updateSettings { it.copy(showR18Badge = value) }
    }

    override fun updateShowRelatedR18(value: Boolean) {
        updateSettings { it.copy(showRelatedR18 = value) }
    }

    override fun updateDoubleTapToBookmark(value: Boolean) {
        updateSettings { it.copy(doubleTapToBookmark = value) }
    }

    override fun updateHideAiWorks(value: Boolean) {
        updateSettings { it.copy(hideAiWorks = value) }
        refreshActiveSearch()
    }

    override fun updateFeatureFlag(
        flag: FeatureFlag,
        enabled: Boolean,
    ) {
        updateSettings {
            it.copy(featureFlags = it.featureFlags + (flag.key to enabled))
        }
    }

    override fun resetFeatureFlags() {
        updateSettings {
            it.copy(featureFlags = emptyMap())
        }
    }

    fun illustDetailPage(illustId: Long): Int = illustDetailPagerPages[illustId] ?: 0

    fun updateIllustDetailPage(
        illustId: Long,
        page: Int,
    ) {
        illustDetailPagerPages[illustId] = page.coerceAtLeast(0)
    }

    fun isIllustDetailRelatedSectionReady(illustId: Long): Boolean = illustId in illustDetailRelatedSectionsReady

    fun markIllustDetailRelatedSectionReady(illustId: Long) {
        illustDetailRelatedSectionsReady.add(illustId)
    }

    fun updateSaveViewHistory(value: Boolean) {
        updateSettings { it.copy(saveViewHistory = value) }
    }

    fun updateSaveSearchHistory(value: Boolean) {
        updateSettings { it.copy(saveSearchHistory = value) }
    }

    suspend fun unlockApp(pin: String): Boolean =
        if (settingsStore.verifyPin(pin)) {
            resumeAfterUnlock()
            true
        } else {
            false
        }

    suspend fun verifyPin(pin: String): Boolean = settingsStore.verifyPin(pin)

    fun confirmUnlock() {
        resumeAfterUnlock()
    }

    fun unlockWithBiometric() {
        resumeAfterUnlock()
    }

    private fun resumeAfterUnlock() {
        _uiState.update { it.copy(appLocked = false) }
        resumePendingNativeIntentIfReady()
        viewModelScope.launch(Dispatchers.Default) {
            val settings = _uiState.value.settings
            if (settings.refreshToken.isNotBlank()) {
                refreshCurrentAccountProfile(settings)
                if (settings.startupScreen == "home" && _uiState.value.homeItems.isEmpty()) {
                    refreshHome()
                }
            }
        }
    }

    fun lockApp() {
        val settings = _uiState.value.settings
        if (settings.appLockEnabled && settingsStore.hasPinSet()) {
            _uiState.update { it.copy(appLocked = true) }
        }
    }

    fun shouldLockOnReturn(): Boolean {
        val settings = _uiState.value.settings
        return settings.appLockEnabled && settings.appLockTiming == "return" && settingsStore.hasPinSet()
    }

    suspend fun setupPin(pin: String) {
        settingsStore.savePinHash(pin)
        updateSettings { it.copy(appLockEnabled = true) }
    }

    suspend fun changePin(newPin: String) {
        settingsStore.savePinHash(newPin)
    }

    fun disableAppLock() {
        settingsStore.clearPinHash()
        updateSettings { it.copy(appLockEnabled = false, biometricEnabled = false) }
    }

    // ─── Privacy Mode 制御 ─────────────────────────────────────────────────────

    override fun hasUnlockCodeSet(): Boolean = settingsStore.hasUnlockCodeSet()

    override fun isValidUnlockCode(code: String): Boolean = settingsStore.isValidUnlockCode(code)

    /**
     * 指定した解除コードを設定してプライバシーモードを有効化する。
     * @return 解除コードが有効な形式であれば true
     */
    override suspend fun enablePrivacyModeWithCode(code: String): Boolean {
        if (!settingsStore.isValidUnlockCode(code)) return false
        settingsStore.saveUnlockCodeHash(code)
        enablePrivacyMode()
        return true
    }

    /**
     * プライバシーモードを有効化する。
     * 解除コードが未設定なら初期コード "168" を保存する。
     */
    override suspend fun enablePrivacyMode() {
        if (!settingsStore.hasUnlockCodeSet()) {
            // Seeding the default code hashes with PBKDF2; never do that on the UI thread.
            settingsStore.saveUnlockCodeHash("168")
        }
        updateSettings { it.copy(privacyModeEnabled = true) }
        _uiState.update { it.copy(privacyLocked = true) }
        refreshPrivacySensitiveWidgets()
    }

    /**
     * プライバシーモードを無効化する。ロック状態をリセットし、電卓画面を非表示にする。
     */
    override fun disablePrivacyMode() {
        updateSettings { it.copy(privacyModeEnabled = false) }
        _calculatorState.update { it.copy(buffer = "") }
        _uiState.update { it.copy(privacyLocked = false, calculatorBuffer = "", isTransitioningToIllustia = false) }
        refreshPrivacySensitiveWidgets()
    }

    private fun refreshPrivacySensitiveWidgets() {
        viewModelScope.launch(Dispatchers.Default) {
            appServices.refreshPrivacySensitiveWidgets()
            refreshRankingWidget()
        }
    }

    /**
     * 解除コードを検証し、成功なら遷移アニメーションを開始する。
     * @return 照合成功なら true
     */
    override suspend fun verifyAndUnlockPrivacy(code: String): Boolean =
        if (settingsStore.verifyUnlockCode(code)) {
            _uiState.update { it.copy(isTransitioningToIllustia = true) }
            true
        } else {
            false
        }

    /**
     * 遷移アニメーション完了を通知する（CalculatorScreen から呼ぶ）。
     * privacyLocked を false にして Illustia 本体を表示する。
     */
    override fun confirmPrivacyUnlock() {
        privacyUnlockJob?.cancel()
        privacyUnlockJob =
            viewModelScope.launch {
                _calculatorState.update { it.copy(buffer = "") }
                _uiState.update { it.copy(privacyLocked = false, isTransitioningToIllustia = false, calculatorBuffer = "") }
                resumePendingNativeIntentIfReady()
                val settings = _uiState.value.settings
                if (settings.refreshToken.isNotBlank() && _uiState.value.homeItems.isEmpty()) {
                    withContext(Dispatchers.Default) {
                        refreshCurrentAccountProfile(settings)
                        if (settings.startupScreen == "home") {
                            refreshHome()
                        }
                    }
                }
            }
    }

    /**
     * 即時ロックを実行する（画面 OFF・端末ロック・バックグラウンド移行時）。
     */
    fun lockPrivacyMode() {
        if (_uiState.value.settings.privacyModeEnabled) {
            privacyUnlockJob?.cancel()
            _calculatorState.update { it.copy(buffer = "") }
            _uiState.update { it.copy(privacyLocked = true, calculatorBuffer = "", isTransitioningToIllustia = false) }
        }
    }

    // ─── 電卓バッファ操作 ───────────────────────────────────────────────────────

    override fun appendToCalculatorBuffer(char: Char) {
        _calculatorState.update { state ->
            if (state.buffer.length < 50) {
                state.copy(buffer = state.buffer + char)
            } else {
                state
            }
        }
    }

    override fun clearCalculatorBuffer() {
        _calculatorState.update { it.copy(buffer = "") }
    }

    override fun deleteLastCalculatorBuffer() {
        _calculatorState.update { state ->
            if (state.buffer.isNotEmpty()) {
                state.copy(buffer = state.buffer.dropLast(1))
            } else {
                state
            }
        }
    }

    override fun evaluateCalculatorExpression() {
        val buffer = _calculatorState.value.buffer
        if (buffer.isBlank()) return

        viewModelScope.launch {
            // パターンB: 解除コード照合
            if (verifyAndUnlockPrivacy(buffer)) {
                // 解除成功: 履歴に記録しない、バッファは confirmPrivacyUnlock でクリア
                _calculatorState.update { it.copy(buffer = "") }
                return@launch
            }

            // 通常の計算
            val result = CalculatorEngine.evaluate(buffer)
            val resultStr = if (result != null) CalculatorEngine.formatResult(result) else null

            _calculatorState.update { state ->
                val newHistory =
                    if (resultStr != null) {
                        val entry = CalculatorHistoryEntry(expression = buffer, result = resultStr)
                        (listOf(entry) + state.history).take(20)
                    } else {
                        state.history
                    }
                state.copy(
                    buffer = resultStr ?: "エラー",
                    history = newHistory,
                )
            }
        }
    }

    // ─── AutoLock タイマー ──────────────────────────────────────────────────────

    fun startAutoLockTimer() {
        if (!_uiState.value.settings.privacyModeEnabled) return
        if (_uiState.value.privacyLocked) return
        val delayMs: Long =
            when (_uiState.value.settings.privacyModeAutoLockTiming) {
                "immediate" -> 0L
                "30s" -> 30_000L
                "1m" -> 60_000L
                "5m" -> 5 * 60_000L
                "10m" -> 10 * 60_000L
                "disabled" -> return
                else -> 0L
            }
        autoLockJob?.cancel()
        autoLockJob =
            viewModelScope.launch {
                if (delayMs > 0L) delay(delayMs)
                lockPrivacyMode()
            }
    }

    fun cancelAutoLockTimer() {
        autoLockJob?.cancel()
        autoLockJob = null
    }

    fun updateBiometricEnabled(value: Boolean) {
        updateSettings { it.copy(biometricEnabled = value) }
    }

    fun updateAppLockTiming(value: String) {
        updateSettings { it.copy(appLockTiming = value) }
    }

    // ── Lock failure tracking & progressive lockout ──────────────────────────
    // クールダウンは epoch（壁時計）基準で保存する。elapsedRealtime 基準だと
    // 端末再起動で 0 に戻り、ロックアウトが消えて PIN 総当たりが可能になる。
    fun recordLockFailure() {
        val count = _uiState.value.settings.appLockFailCount + 1
        val cooldownUntil = LockoutPolicy.cooldownUntil(count, currentTimeMillis())
        updateSettings {
            it.copy(appLockFailCount = count, appLockCooldownUntil = cooldownUntil)
        }
        _uiState.update { it.copy(showLockRecoveryDialog = LockoutPolicy.shouldShowRecovery(count)) }
    }

    fun resetLockFailCount() {
        updateSettings { it.copy(appLockFailCount = 0, appLockCooldownUntil = 0L) }
    }

    fun dismissLockRecovery() {
        _uiState.update { it.copy(showLockRecoveryDialog = false) }
    }

    fun openRecoveryWebLogin() {
        appLockRecoveryLogin = true
        _uiState.update {
            it.copy(
                showLockRecoveryDialog = false,
                webLoginRequest = createPixivWebLoginRequest(),
            )
        }
    }

    fun resetAppFromLock() {
        viewModelScope.launch {
            appLockRecoveryLogin = false
            disableAppLock()
            resetLockFailCount()
            _uiState.update {
                it.copy(
                    appLocked = false,
                    privacyLocked = false,
                    showLockRecoveryDialog = false,
                    webLoginRequest = null,
                )
            }
            repository.logout()
            val nextSettings = repository.readSettings()
            _uiState.update {
                IllustiaUiState(
                    settings = nextSettings,
                    settingsLoaded = true,
                    message = str(StringKey.MsgLoggedOut),
                )
            }
            refreshRankingWidget()
        }
    }

    fun cooldownRemainingSeconds(): Long {
        val until = _uiState.value.settings.appLockCooldownUntil
        if (until == 0L) return 0L
        return LockoutPolicy.remainingSeconds(until, currentTimeMillis())
    }

    override fun updateFollowOnLike(value: Boolean) {
        updateSettings { it.copy(followOnLike = value) }
    }

    override fun updatePrivateBookmarkDefault(value: Boolean) {
        updateSettings { it.copy(privateBookmarkDefault = value) }
    }

    override fun updateAutoDownloadOnBookmark(value: Boolean) {
        updateSettings { it.copy(autoDownloadOnBookmark = value) }
    }

    override fun updateAutoBookmarkOnDownload(value: Boolean) {
        updateSettings { it.copy(autoBookmarkOnDownload = value) }
    }

    fun updateDuplicateSaveMode(value: String) {
        updateSettings { it.copy(duplicateSaveMode = value) }
    }

    fun updateDownloadFolderByArtist(value: Boolean) {
        updateSettings { it.copy(downloadFolderByArtist = value) }
    }

    fun updateDownloadFolderByWork(value: Boolean) {
        updateSettings { it.copy(downloadFolderByWork = value) }
    }

    override fun updateAutoTagOnBookmark(value: Boolean) {
        updateSettings { it.copy(autoTagOnBookmark = value) }
    }

    fun updateUgoiraSaveFormat(value: String) {
        updateSettings { it.copy(ugoiraSaveFormat = value) }
    }

    fun updateSimultaneousDownloads(value: Int) {
        updateSettings { it.copy(simultaneousDownloads = value.coerceIn(1, 4)) }
    }

    fun updateFeedPreviewQuality(value: String) {
        updateSettings { it.copy(feedPreviewQuality = value) }
    }

    fun updateIllustDetailQuality(value: String) {
        updateSettings { it.copy(illustDetailQuality = value) }
    }

    fun updateMangaDetailQuality(value: String) {
        updateSettings { it.copy(mangaDetailQuality = value) }
    }

    fun updateFullscreenQuality(value: String) {
        updateSettings { it.copy(fullscreenQuality = value) }
    }

    fun updateMangaReaderMode(value: String) {
        updateSettings { it.copy(mangaReaderMode = value) }
    }

    override fun updateNovelFontSize(value: Float) {
        updateSettings { it.copy(novelFontSize = value.coerceIn(MIN_NOVEL_FONT_SIZE, MAX_NOVEL_FONT_SIZE)) }
    }

    override fun updateNovelLineSpacing(value: String) {
        updateSettings { it.copy(novelLineSpacing = value) }
    }

    override fun updateNovelTheme(value: String) {
        updateSettings { it.copy(novelTheme = value) }
    }

    override fun updateNovelLayoutMode(value: String) {
        updateSettings { it.copy(novelLayoutMode = value) }
    }

    override fun updateNovelFontFamily(value: String) {
        updateSettings { it.copy(novelFontFamily = value) }
    }

    override fun updateNovelTtsSpeechRate(value: Float) {
        updateSettings { it.copy(novelTtsSpeechRate = value.coerceIn(MIN_TTS_SPEECH_RATE, MAX_TTS_SPEECH_RATE)) }
    }

    override fun updateNovelTtsPitch(value: Float) {
        updateSettings { it.copy(novelTtsPitch = value.coerceIn(MIN_TTS_PITCH, MAX_TTS_PITCH)) }
    }

    override fun updateNovelTtsVoiceName(value: String) {
        updateSettings { it.copy(novelTtsVoiceName = value) }
    }

    override fun updateNovelTtsSkipSymbols(value: Boolean) {
        updateSettings { it.copy(novelTtsSkipSymbols = value) }
    }

    fun updateNovelTtsCustomDictionary(value: Map<String, String>) {
        updateSettings { it.copy(novelTtsCustomDictionary = value) }
    }

    override fun addNovelTtsDictionaryEntry(
        word: String,
        reading: String,
    ) {
        val trimmedWord = word.trim()
        val trimmedReading = reading.trim()
        if (trimmedWord.isBlank()) return
        updateSettings { current ->
            current.copy(novelTtsCustomDictionary = current.novelTtsCustomDictionary + (trimmedWord to trimmedReading))
        }
    }

    override fun removeNovelTtsDictionaryEntry(word: String) {
        updateSettings { current ->
            current.copy(novelTtsCustomDictionary = current.novelTtsCustomDictionary - word)
        }
    }

    fun updateSmartCacheEnabled(value: Boolean) {
        updateSettings { it.copy(smartCacheEnabled = value) }
    }

    fun updateSmartCacheWifiOnly(value: Boolean) {
        updateSettings { it.copy(smartCacheWifiOnly = value) }
    }

    fun updateSmartCacheItemCount(value: Int) {
        updateSettings { it.copy(smartCacheItemCount = value.coerceIn(4, 30)) }
    }

    fun updateImageCacheSizeMb(value: Int) {
        val normalizedValue = value.coerceIn(0, 1000)
        updateSettings { it.copy(imageCacheSizeMb = normalizedValue) }
    }

    fun updateWallpaperPlaylistEnabled(value: Boolean) {
        updateSettings { it.copy(wallpaperPlaylistEnabled = value) }
        appServices.setWallpaperPlaylistEnabled(value)
    }

    fun updateLiveWallpaperSource(value: String) {
        updateSettings { it.copy(liveWallpaperSource = value) }
    }

    fun updateLiveWallpaperSourceFolder(value: String) {
        updateSettings { it.copy(liveWallpaperSourceFolder = value.trim().take(2_048)) }
    }

    fun updateLiveWallpaperChangeMode(value: String) {
        updateSettings { it.copy(liveWallpaperChangeMode = value) }
    }

    fun updateLiveWallpaperIntervalMinutes(value: Int) {
        updateSettings { it.copy(liveWallpaperIntervalMinutes = value.coerceIn(15, 1440)) }
    }

    fun updateLiveWallpaperOrder(value: String) {
        updateSettings { it.copy(liveWallpaperOrder = value) }
    }

    fun updateLiveWallpaperScaleMode(value: String) {
        updateSettings { it.copy(liveWallpaperScaleMode = value) }
    }

    fun updateLiveWallpaperBackground(value: String) {
        updateSettings { it.copy(liveWallpaperBackground = value) }
    }

    fun updateLiveWallpaperCrossfade(value: Boolean) {
        updateSettings { it.copy(liveWallpaperCrossfade = value) }
    }

    fun updateLiveWallpaperExcludeSensitive(value: Boolean) {
        updateSettings { it.copy(liveWallpaperExcludeSensitive = value) }
    }

    override fun updateStartupScreen(value: String) {
        updateSettings { it.copy(startupScreen = value) }
    }

    override fun updateVerticalColumnCount(value: Int) {
        updateSettings { it.copy(verticalColumnCount = value.coerceIn(1, 4)) }
    }

    fun updateGridPinchToZoom(enabled: Boolean) {
        updateSettings { it.copy(gridPinchToZoom = enabled) }
    }

    override fun updateQuickPeekSharedElementTransition(enabled: Boolean) {
        updateSettings { it.copy(quickPeekSharedElementTransition = enabled) }
    }

    fun updateEmbedMetadata(enabled: Boolean) {
        updateSettings { it.copy(embedMetadata = enabled) }
    }

    fun updateUgoiraAutoPlay(enabled: Boolean) {
        updateSettings { it.copy(ugoiraAutoPlay = enabled) }
    }

    fun updateCommandPaletteEnabled(enabled: Boolean) {
        updateSettings { it.copy(commandPaletteEnabled = enabled) }
    }

    fun updateHorizontalColumnCount(value: Int) {
        updateSettings { it.copy(horizontalColumnCount = value.coerceIn(3, 6)) }
    }

    fun updateRelatedIllustColumnCount(value: Int) {
        val count = if (value == 0) 0 else value.coerceIn(2, 5)
        updateSettings { it.copy(relatedIllustColumnCount = count) }
    }

    override fun updatePixivImageProxyBaseUrl(value: String) {
        updateSettings { it.copy(pixivImageProxyBaseUrl = value) }
    }

    override fun updatePixivNetworkMode(value: String) {
        updateSettings { it.copy(pixivNetworkMode = value) }
    }

    override fun updateInternalProxyEnabled(value: Boolean) {
        updateSettings { it.copy(internalProxyEnabled = value) }
    }

    override fun updateInternalProxyType(value: String) {
        updateSettings { it.copy(internalProxyType = value) }
    }

    override fun updateInternalProxyHost(value: String) {
        updateSettings { it.copy(internalProxyHost = value) }
    }

    override fun updateInternalProxyPort(value: Int) {
        updateSettings { it.copy(internalProxyPort = value) }
    }

    override fun updateInternalProxyBypassHosts(value: String) {
        updateSettings { it.copy(internalProxyBypassHosts = value) }
    }

    override fun updateDohProvider(value: String) {
        updateSettings { it.copy(dohProvider = value) }
    }

    override fun updateDohCustomUrl(value: String) {
        updateSettings { it.copy(dohCustomUrl = value) }
    }

    fun updateDynamicAmbientViewerEnabled(value: Boolean) {
        updateSettings { it.copy(dynamicAmbientViewerEnabled = value) }
    }

    fun updateImageViewerSwipeToDismissEnabled(value: Boolean) {
        updateSettings { it.copy(imageViewerSwipeToDismissEnabled = value) }
    }

    override fun updateQuickPeekEnabled(value: Boolean) {
        updateSettings { it.copy(quickPeekEnabled = value) }
    }

    fun updateRestrict(value: Restrict) {
        updateSettings { it.copy(bookmarkRestrict = value) }
    }

    override fun updateFollowRestrict(value: Restrict) {
        updateSettings { it.copy(followRestrict = value) }
    }

    fun updateBookmarkSelectedTab(index: Int) {
        _uiState.update { it.copy(bookmarkSelectedTab = index) }
    }

    fun updateBookmarkSort(value: BookmarkSort) {
        _uiState.update { it.copy(bookmarkSort = value) }
    }

    fun updateHomeSelectedTab(index: Int) {
        _uiState.update { it.copy(homeSelectedTab = index) }
    }

    fun updateSearchSelectedTab(index: Int) {
        _uiState.update { it.copy(searchSelectedTab = index) }
    }

    override fun updateSearchSort(value: SearchSort) {
        updateSettings { it.copy(searchSort = value) }
        refreshActiveSearch()
    }

    override fun updateSearchTarget(value: SearchTarget) {
        updateSettings { it.copy(searchTarget = value) }
        refreshActiveSearch()
    }

    override fun updateSearchWorkType(value: SearchWorkType) {
        updateSettings { it.copy(searchWorkType = value) }
        refreshActiveSearch()
    }

    override fun updateSearchDuration(value: SearchDuration) {
        updateSettings { it.copy(searchDuration = value) }
        refreshActiveSearch()
    }

    override fun updateSearchBookmarkFilter(value: SearchBookmarkFilter) {
        updateSettings { it.copy(searchBookmarkFilter = value) }
        refreshActiveSearch()
    }

    override fun updateSearchAgeRestriction(value: SearchAgeRestriction) {
        updateSettings { it.copy(searchAgeRestriction = value) }
        refreshActiveSearch()
    }

    fun updateSearchUsersEnabled(value: Boolean) {
        updateSettings { it.copy(searchUsersEnabled = value) }
        refreshActiveSearch()
    }

    override fun resetSearchOptions() {
        updateSettings {
            it.copy(
                searchSort = SearchSort.DateDesc,
                searchTarget = SearchTarget.PartialTags,
                searchWorkType = SearchWorkType.Artworks,
                searchDuration = SearchDuration.All,
                searchBookmarkFilter = SearchBookmarkFilter.None,
                searchAgeRestriction = SearchAgeRestriction.All,
                hideAiWorks = false,
            )
        }
        refreshActiveSearch()
    }

    /**
     * Keystroke-level calls must reach the global state immediately: the search text field renders
     * [searchDraft] as its value, so deferring the write made typed characters disappear and the
     * field appear read-only.
     */
    fun updateSearchDraft(value: String) {
        updateSearchDraftNow(value)
    }

    fun updateSearchDraftNow(value: String) {
        applySearchDraft(value)
    }

    private fun applySearchDraft(value: String) {
        _uiState.update { state ->
            if (state.searchDraft == value) state else state.copy(searchDraft = value)
        }
    }

    private fun refreshActiveSearch() {
        val word = _uiState.value.activeSearchWord
        if (word.isNotBlank()) {
            submitSearch(word)
        }
    }
}
