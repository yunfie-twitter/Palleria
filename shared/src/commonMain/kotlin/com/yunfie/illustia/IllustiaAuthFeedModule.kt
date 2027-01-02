package com.yunfie.illustia

import com.yunfie.illustia.data.pixivLoginCodeOrNull
import com.yunfie.illustia.models.HomeFeedKind
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.Restrict
import com.yunfie.illustia.models.SearchWorkType
import com.yunfie.illustia.nativebridge.NativeIntentEvent
import com.yunfie.illustia.nativebridge.NativeIntentRouter
import com.yunfie.illustia.nativebridge.SearchQueryOptions
import com.yunfie.illustia.platform.IncomingLink
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.TransportFailure
import com.yunfie.illustia.platform.ViewModelDepsApi
import com.yunfie.illustia.platform.currentTimeMillis
import com.yunfie.illustia.security.AppLockRecoveryPolicy
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.ui.app.SearchEntrySnapshot
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TARGET_INITIAL_SEARCH_COUNT = 30
private const val MAX_SEARCH_PAGES_ACCUMULATION = 20
private const val STARTUP_HOME_BACKGROUND_REFRESH_DELAY_MS = 1200L
private const val RELATED_SEED_COUNT = 3

/** Authentication, native intents, search, feeds, timelines, and managed-data transfer. */
@Suppress("LargeClass", "TooManyFunctions")
abstract class IllustiaAuthFeedModule(
    deps: ViewModelDepsApi,
) : IllustiaSettingsSecurityModule(deps) {
    private val pendingNovelBookmarkIdsLock = SynchronizedObject()
    private val pendingNovelBookmarkIds = mutableSetOf<Long>()

    abstract override fun openIllust(illustId: Long)

    abstract fun openUserPage(userId: Long)

    override fun login() {
        val refreshToken = _uiState.value.settings.refreshToken
        runLoading {
            val session = repository.login(refreshToken)
            applyLoggedInSession(session.accessToken.isNotBlank())
            loadHomeInternal(_uiState.value.homeKind)
        }
    }

    override fun openWebLogin() {
        appLockRecoveryLogin = false
        _uiState.update {
            it.copy(
                webLoginRequest = createPixivWebLoginRequest(),
                showReloginRequiredDialog = false,
                message = null,
            )
        }
    }

    fun closeWebLogin() {
        appLockRecoveryLogin = false
        _uiState.update { it.copy(webLoginRequest = null) }
    }

    fun dismissReloginRequiredDialog() {
        _uiState.update { it.copy(showReloginRequiredDialog = false) }
    }

    fun failWebLogin(message: String) {
        appLockRecoveryLogin = false
        _uiState.update {
            it.copy(
                webLoginRequest = null,
                loadState = LoadState.Error(message),
            )
        }
    }

    fun completeWebLogin(code: String) {
        val request = _uiState.value.webLoginRequest ?: return
        val wasRecovery = appLockRecoveryLogin && _uiState.value.appLocked
        appLockRecoveryLogin = false
        runLoading {
            val session =
                if (wasRecovery) {
                    val candidate = repository.exchangeAuthorizationCode(code, request.codeVerifier)
                    val state = _uiState.value
                    val settings = state.settings
                    val startupHash = repository.readStartupAccountHash()
                    val isMatchingUser =
                        AppLockRecoveryPolicy.isAuthorizedRecoverySession(
                            session = candidate,
                            currentAccountId = state.currentAccount?.id,
                            resolvedAccountId = settings.resolveLoggedInAccount()?.id,
                            bookmarkUserId = settings.bookmarkUserId,
                            accounts = settings.accounts,
                            startupAccountHash = startupHash,
                        )
                    if (!isMatchingUser) {
                        _uiState.update {
                            it.copy(
                                webLoginRequest = null,
                                message = str(StringKey.AppLockRecoveryAccountMismatch),
                            )
                        }
                        return@runLoading
                    }
                    repository.adoptAuthorizedSession(candidate)
                    candidate
                } else {
                    repository.loginWithAuthorizationCode(code, request.codeVerifier)
                }
            applyLoggedInSession(session.accessToken.isNotBlank(), str(StringKey.MsgWebLoginComplete))
            loadHomeInternal(_uiState.value.homeKind)
            if (wasRecovery) {
                disableAppLock()
                resetLockFailCount()
            }
        }
    }

    override fun logout() {
        viewModelScope.launch {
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

    fun selectHomeKind(kind: HomeFeedKind) {
        _uiState.update { it.copy(homeKind = kind, pendingHomeItems = emptyList(), pendingHomeNextUrl = null) }
        refreshHome()
    }

    fun applyPendingHomeItems() {
        viewModelScope.launch(Dispatchers.Default) {
            var mergedItems: List<Illust> = emptyList()
            _uiState.update { state ->
                if (state.pendingHomeItems.isEmpty()) return@update state
                mergedItems =
                    state.pendingHomeItems
                        .visibleWithSettings(state.settings)
                        .appendIllusts(state.homeItems)
                state.copy(
                    homeItems = mergedItems,
                    homeNextUrl = state.pendingHomeNextUrl ?: state.homeNextUrl,
                    pendingHomeItems = emptyList(),
                    pendingHomeNextUrl = null,
                )
            }
            rememberFeedItems(mergedItems)
        }
    }

    override fun selectRankingMode(mode: String) {
        _uiState.update {
            it.copy(
                rankingMode = mode,
                rankingItems = it.rankingModeItems[mode] ?: it.rankingItems,
                rankingNextUrl = it.rankingModeNextUrls[mode],
            )
        }
        loadRankingModeIfNeeded(mode)
    }

    private suspend fun tryApplyHomeSnapshot(kind: HomeFeedKind): Boolean {
        val snapshot = repository.readHomeSnapshot(kind)
        if (snapshot == null || snapshot.items.isEmpty()) return false
        val generation = repository.accountGeneration
        val currentSettings = _uiState.value.settings
        val initialItems =
            snapshot.items.visibleWithSettings(currentSettings).preferUnseenFeedItems(currentSettings)
        _uiState.update {
            if (repository.accountGeneration != generation || it.homeKind != kind) return@update it
            if (it.appLocked || it.privacyLocked) return@update it
            it.copy(
                homeItems = initialItems,
                homeNextUrl = null,
                loadState = LoadState.Loaded,
            )
        }
        return true
    }

    override fun prefetchHomeFeedOnStartup(kind: HomeFeedKind) {
        viewModelScope.launch(Dispatchers.Default) {
            if (_uiState.value.homeItems.isNotEmpty() || _uiState.value.loadState == LoadState.Loading) return@launch
            try {
                val hasCachedItems = tryApplyHomeSnapshot(kind)
                if (hasCachedItems) {
                    delay(STARTUP_HOME_BACKGROUND_REFRESH_DELAY_MS)
                } else {
                    _uiState.update {
                        if (it.homeItems.isEmpty()) it.copy(loadState = LoadState.Loading) else it
                    }
                }
                _uiState.update { it.copy(isHomeRefreshing = hasCachedItems) }
                loadHomeInternal(
                    kind,
                    forceRefresh = !hasCachedItems,
                    deferIncomingIfScrolled = hasCachedItems,
                )
                _uiState.update { it.copy(isHomeRefreshing = false, loadState = LoadState.Loaded) }
            } catch (expectedFailure: Exception) {
                if (isCancellation(expectedFailure)) throw expectedFailure
                _uiState.update {
                    it.copy(
                        isHomeRefreshing = false,
                        loadState = if (it.homeItems.isEmpty()) LoadState.Idle else LoadState.Loaded,
                    )
                }
            }
        }
    }

    override fun refreshHome(forceRefresh: Boolean) {
        viewModelScope.launch(Dispatchers.Default) {
            val kind = _uiState.value.homeKind
            val shouldTryCache = !forceRefresh && _uiState.value.homeItems.isEmpty()
            val hasCached = if (shouldTryCache) tryApplyHomeSnapshot(kind) else false
            _uiState.update {
                when {
                    hasCached -> it
                    it.homeItems.isEmpty() -> it.copy(loadState = LoadState.Loading, isHomeRefreshing = false)
                    else -> it.copy(isHomeRefreshing = forceRefresh)
                }
            }
            // Skip the loading frame when the request cannot succeed: otherwise the user sees the
            // skeleton animate in and then vanish before the error appears.
            if (isOffline()) {
                _uiState.update {
                    it.copy(
                        isHomeRefreshing = false,
                        loadState = LoadState.Error(loadFailureMessage(it, TransportFailure("offline"))),
                    )
                }
                return@launch
            }
            try {
                telemetry.traceAsync("feed.home.refresh", "feed.home") {
                    loadHomeInternal(kind, forceRefresh = forceRefresh)
                }
                _uiState.update { it.copy(isHomeRefreshing = false, loadState = LoadState.Loaded, isOfflineCached = false) }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_home_refresh")
                _uiState.update {
                    val staleCacheEnabled = FeatureFlag.OfflineStaleCache.resolve(it.settings)
                    val canUseStale = staleCacheEnabled && it.homeItems.isNotEmpty()
                    it.copy(
                        isHomeRefreshing = false,
                        isOfflineCached = canUseStale,
                        loadState = if (canUseStale) LoadState.Loaded else LoadState.Error(loadFailureMessage(it, error)),
                    )
                }
            }
        }
    }

    override fun refreshNovels(forceRefresh: Boolean) {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    isNovelRefreshing = forceRefresh,
                    loadState = if (it.novelItems.isEmpty()) LoadState.Loading else it.loadState,
                )
            }
            try {
                val page =
                    telemetry.traceAsync("feed.novels.refresh", "feed.novels") {
                        repository.loadNovels(forceRefresh = forceRefresh)
                    }
                _uiState.update {
                    it.copy(
                        novelItems = page.items.visibleNovelsWithSettings(it.settings),
                        novelNextUrl = page.nextUrl,
                        isNovelRefreshing = false,
                        loadState = LoadState.Loaded,
                    )
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_novels_refresh")
                _uiState.update {
                    it.copy(
                        isNovelRefreshing = false,
                        loadState = LoadState.Error(loadFailureMessage(it, error)),
                    )
                }
            }
        }
    }

    override fun loadMoreNovels() {
        val nextUrl = _uiState.value.novelNextUrl ?: return
        if (_uiState.value.isNovelPaginating) return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isNovelPaginating = true) }
            try {
                val page = repository.nextNovelPage(nextUrl)
                _uiState.update {
                    it.copy(
                        novelItems = it.novelItems + page.items.visibleNovelsWithSettings(it.settings),
                        novelNextUrl = page.nextUrl,
                        isNovelPaginating = false,
                    )
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_novels_load_more")
                _uiState.update {
                    it.copy(
                        isNovelPaginating = false,
                        centeredError = cleanErrorMessage(error),
                    )
                }
            }
        }
    }

    override fun toggleNovelBookmark(novel: NovelPreview) {
        val shouldBookmark = !novel.isBookmarked
        synchronized(pendingNovelBookmarkIdsLock) {
            if (!pendingNovelBookmarkIds.add(novel.id)) return
        }
        val settings = _uiState.value.settings
        val bookmarkRestrict =
            if (settings.privateBookmarkDefault) {
                Restrict.Private
            } else {
                settings.bookmarkRestrict
            }
        _uiState.update { it.withNovelBookmark(novel.id, shouldBookmark) }

        viewModelScope.launch(Dispatchers.Default) {
            try {
                if (shouldBookmark) {
                    repository.addNovelBookmark(novel.id, bookmarkRestrict)
                } else {
                    repository.removeNovelBookmark(novel.id)
                }
                _uiState.update {
                    it.copy(
                        message =
                            str(
                                if (shouldBookmark) StringKey.MsgBookmarkAdded else StringKey.MsgBookmarkRemoved,
                            ),
                    )
                }
            } catch (expectedFailure: Exception) {
                if (isCancellation(expectedFailure)) throw expectedFailure
                _uiState.update {
                    it
                        .withNovelBookmark(novel.id, !shouldBookmark)
                        .copy(message = str(StringKey.ErrorBookmarkFailed))
                }
                if (handleAuthExpired(expectedFailure)) return@launch
                telemetry.recordException(expectedFailure, tag = "novel_bookmark_toggle")
            } finally {
                synchronized(pendingNovelBookmarkIdsLock) {
                    pendingNovelBookmarkIds.remove(novel.id)
                }
            }
        }
    }

    override fun openNovel(novel: NovelPreview) = loadNovel(novel, forceRefresh = false)

    fun refreshNovel() {
        _uiState.value.selectedNovel?.let { loadNovel(it, forceRefresh = true) }
    }

    private fun loadNovel(
        novel: NovelPreview,
        forceRefresh: Boolean,
    ) {
        _uiState.update { it.copy(selectedNovel = novel, selectedNovelText = null) }
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val text = repository.loadNovelText(novel.id, forceRefresh = forceRefresh)
                _uiState.update {
                    if (it.selectedNovel?.id != novel.id) it else it.copy(selectedNovelText = text)
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                _uiState.update {
                    if (it.selectedNovel?.id == novel.id) {
                        it.copy(
                            centeredError = cleanErrorMessage(error, str(StringKey.ErrorNovelLoadFailed)),
                        )
                    } else {
                        it
                    }
                }
            }
        }
    }

    override fun openNovelById(
        novelId: Long,
        title: String,
    ) {
        val existing = _uiState.value.novelItems.firstOrNull { it.id == novelId }
        val novel =
            existing ?: NovelPreview(
                id = novelId,
                title = title,
                caption = "",
                userId = 0L,
                userName = "",
                userAccount = "",
                coverUrl = "",
                pageCount = 1,
                textLength = 0,
                isBookmarked = false,
                totalBookmarks = 0,
                totalView = 0,
            )
        openNovel(novel)
    }

    override fun updateNovelProgress(
        novelId: Long,
        page: Int,
        totalPages: Int,
        status: com.yunfie.illustia.models.NovelReadingStatus?,
    ) {
        updateSettings { current ->
            val existing = current.novelProgress[novelId]
            val resolvedStatus =
                status ?: when {
                    page >= totalPages - 1 && totalPages > 1 -> com.yunfie.illustia.models.NovelReadingStatus.Completed
                    existing != null && existing.status != com.yunfie.illustia.models.NovelReadingStatus.Unread -> existing.status
                    else -> com.yunfie.illustia.models.NovelReadingStatus.Reading
                }
            val record =
                com.yunfie.illustia.models.NovelReadingProgress(
                    novelId = novelId,
                    lastReadPage = page,
                    totalPages = totalPages,
                    updatedAt = currentTimeMillis(),
                    status = resolvedStatus,
                )
            current.copy(novelProgress = current.novelProgress + (novelId to record))
        }
    }

    override fun setNovelReadingStatus(
        novelId: Long,
        status: com.yunfie.illustia.models.NovelReadingStatus,
    ) {
        updateSettings { current ->
            val existing = current.novelProgress[novelId]
            val record =
                existing?.copy(status = status, updatedAt = currentTimeMillis())
                    ?: com.yunfie.illustia.models.NovelReadingProgress(
                        novelId = novelId,
                        lastReadPage = 0,
                        totalPages = 1,
                        updatedAt = currentTimeMillis(),
                        status = status,
                    )
            current.copy(novelProgress = current.novelProgress + (novelId to record))
        }
    }

    fun closeNovel() {
        _uiState.update { it.copy(selectedNovel = null, selectedNovelText = null) }
    }

    override fun loadRankingModeIfNeeded(mode: String) {
        val state = _uiState.value
        if (!state.rankingModeItems[mode].isNullOrEmpty()) return
        if (state.rankingModeLoadStates[mode] is LoadState.Loading) return
        refreshRanking(mode, false)
    }

    override fun refreshRanking(
        mode: String,
        forceRefresh: Boolean,
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    isRankingRefreshing = it.isRankingRefreshing + (mode to forceRefresh),
                    rankingModeLoadStates =
                        it.rankingModeLoadStates +
                            (
                                mode to
                                    if (it.rankingModeItems[mode].isNullOrEmpty()) {
                                        LoadState.Loading
                                    } else {
                                        LoadState.Idle
                                    }
                            ),
                )
            }
            try {
                val page =
                    telemetry.traceAsync("feed.ranking.refresh", "feed.ranking") {
                        repository.loadRanking(mode, forceRefresh = forceRefresh)
                    }
                val settings = _uiState.value.settings
                val items =
                    withContext(Dispatchers.Default) {
                        page.items.visibleWithMutedTagsVisible(settings)
                    }
                _uiState.update { current ->
                    val updatedItems = current.rankingModeItems + (mode to items)
                    val updatedNextUrls = current.rankingModeNextUrls + (mode to page.nextUrl)
                    val updatedLoadStates = current.rankingModeLoadStates + (mode to LoadState.Idle)
                    current.copy(
                        isRankingRefreshing = current.isRankingRefreshing + (mode to false),
                        rankingModeItems = updatedItems,
                        rankingModeNextUrls = updatedNextUrls,
                        rankingModeLoadStates = updatedLoadStates,
                        rankingItems = if (current.rankingMode == mode) items else current.rankingItems,
                        rankingNextUrl = if (current.rankingMode == mode) page.nextUrl else current.rankingNextUrl,
                    )
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_ranking_refresh")
                _uiState.update { current ->
                    current.copy(
                        isRankingRefreshing = current.isRankingRefreshing + (mode to false),
                        rankingModeLoadStates = current.rankingModeLoadStates + (mode to LoadState.Error(cleanErrorMessage(error))),
                    )
                }
            }
        }
    }

    override fun loadMoreRanking(mode: String) {
        val nextUrl = _uiState.value.rankingModeNextUrls[mode] ?: _uiState.value.rankingNextUrl ?: return
        if (_uiState.value.isRankingPaginating[mode] == true) return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    isRankingPaginating = it.isRankingPaginating + (mode to true),
                )
            }
            try {
                val page =
                    telemetry.traceAsync("feed.ranking.load_more", "feed.ranking") {
                        repository.nextPage(nextUrl)
                    }
                val settings = _uiState.value.settings
                _uiState.update { current ->
                    val currentList = current.rankingModeItems[mode] ?: current.rankingItems
                    val nextList = currentList.appendIllusts(page.items.visibleWithMutedTagsVisible(settings))
                    val updatedItems = current.rankingModeItems + (mode to nextList)
                    val updatedNextUrls = current.rankingModeNextUrls + (mode to page.nextUrl)
                    current.copy(
                        isRankingPaginating = current.isRankingPaginating + (mode to false),
                        rankingModeItems = updatedItems,
                        rankingModeNextUrls = updatedNextUrls,
                        rankingItems = if (current.rankingMode == mode) nextList else current.rankingItems,
                        rankingNextUrl = if (current.rankingMode == mode) page.nextUrl else current.rankingNextUrl,
                    )
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_ranking_load_more")
                _uiState.update { current ->
                    current.copy(
                        isRankingPaginating = current.isRankingPaginating + (mode to false),
                        centeredError = cleanErrorMessage(error),
                    )
                }
            }
        }
    }

    fun loadMoreHome() {
        val nextUrl = _uiState.value.homeNextUrl ?: return
        if (_uiState.value.isHomePaginating) return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isHomePaginating = true) }
            try {
                val page =
                    telemetry.traceAsync("feed.home.load_more", "feed.home") {
                        repository.nextPage(nextUrl)
                    }
                val currentSettings = _uiState.value.settings
                val additions = page.items.visibleWithSettings(currentSettings).preferUnseenFeedItems(currentSettings)
                val shownIds = additions.map { it.id }
                val merged = LinkedHashSet<Long>(shownIds.size + currentSettings.seenFeedIllusts.size)
                merged.addAll(shownIds)
                merged.addAll(currentSettings.seenFeedIllusts)
                val updatedSettings = currentSettings.copy(seenFeedIllusts = merged.take(MAX_SEEN_FEED_ILLUSTS))

                _uiState.update {
                    it.copy(
                        homeItems = it.homeItems.appendIllusts(additions),
                        homeNextUrl = page.nextUrl,
                        isHomePaginating = false,
                        settings = updatedSettings,
                    )
                }
                queueSettingsPersistence(updatedSettings, currentSettings)
                warmSmartCache(additions)
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_home_load_more")
                _uiState.update {
                    it.copy(
                        isHomePaginating = false,
                        centeredError = cleanErrorMessage(error),
                    )
                }
            }
        }
    }

    private fun handleSearchIntent(normalized: String): Boolean {
        val event = NativeIntentRouter.parseText(normalized) ?: return false
        return when (event) {
            is NativeIntentEvent.Artwork -> {
                _uiState.update { it.copy(searchDraft = "") }
                openIllust(event.id)
                true
            }

            is NativeIntentEvent.User -> {
                _uiState.update { it.copy(searchDraft = "") }
                openUserPage(event.id)
                true
            }

            is NativeIntentEvent.Tag -> {
                _uiState.update { it.copy(searchDraft = event.tag) }
                submitSearch(event.tag)
                true
            }

            is NativeIntentEvent.Search -> {
                _uiState.update { it.copy(searchDraft = event.word) }
                applySearchOverrides(event.options)
                submitSearch(event.word)
                true
            }

            else -> {
                false
            }
        }
    }

    private fun updateSearchStateBeforeQuery(
        normalized: String,
        forceRefresh: Boolean,
    ) {
        val previousWord = _uiState.value.activeSearchWord
        if (previousWord.isNotBlank() && previousWord != normalized) {
            searchHistory[previousWord] = _uiState.value.toSearchSnapshot()
        }
        if (!forceRefresh) {
            _uiState.update {
                it.copy(
                    searchDraft = normalized,
                    activeSearchWord = normalized,
                    searchItems = emptyList(),
                    searchNextUrl = null,
                    searchNovelItems = emptyList(),
                    searchNovelNextUrl = null,
                    userSearchItems = emptyList(),
                    userSearchNextUrl = null,
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    searchDraft = normalized,
                    activeSearchWord = normalized,
                )
            }
        }
    }

    override fun submitSearch(
        word: String,
        forceRefresh: Boolean,
    ) {
        val normalized = word.trim()
        if (normalized.isBlank()) {
            clearSearchResults()
            return
        }
        if (handleSearchIntent(normalized)) return

        // 同一語を既に検索中／検索済みなら何もしない。これが無いと、結果ルートの復元
        // effect が submitSearch を呼び、失敗時ロールバックで activeSearchWord が戻る
        // → また条件成立 → 無限リトライ、というループになる。
        val currentState = _uiState.value
        if (!forceRefresh &&
            normalized == currentState.activeSearchWord &&
            (
                currentState.loadState == LoadState.Loading ||
                    currentState.searchItems.isNotEmpty() ||
                    currentState.searchNovelItems.isNotEmpty() ||
                    currentState.userSearchItems.isNotEmpty()
            )
        ) {
            return
        }

        val settings = _uiState.value.settings
        if (settings.saveSearchHistory) {
            val history =
                (listOf(normalized) + settings.searchHistory)
                    .distinct()
                    .take(6)
            updateSettings { it.copy(searchHistory = history) }
        }
        searchSnapshot = snapshotSearchState()
        updateSearchStateBeforeQuery(normalized, forceRefresh)
        searchJob?.cancel()
        val job = executeSearchJob(normalized, forceRefresh)
        searchJob = job
        job.invokeOnCompletion {
            if (searchJob === job) {
                searchJob = null
            }
        }
    }

    /** プレミアム会員か（未取得なら /v1/user/me/state から一度だけ取得して保持する）。 */
    private suspend fun resolvePremium(): Boolean {
        _uiState.value.isPremium?.let { return it }
        val premium = runCatching { repository.currentUserProfile().isPremium }.getOrDefault(false)
        _uiState.update { it.copy(isPremium = premium) }
        return premium
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun executeSearchJob(
        normalized: String,
        forceRefresh: Boolean,
    ): Job =
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(loadState = LoadState.Loading, isSearchRefreshing = forceRefresh, message = null) }
            try {
                telemetry.traceAsync("search.query", "search") {
                    kotlinx.coroutines.coroutineScope {
                        val currentSettings = _uiState.value.settings
                        val workType = currentSettings.searchWorkType
                        val pageDeferred =
                            if (!workType.isNovel) {
                                async {
                                    val queryWord = currentSettings.searchAgeRestriction.applyToQuery(normalized)
                                    if (currentSettings.searchSort.apiValue == "popular_desc" && !resolvePremium()) {
                                        // 非プレミアムは人気順が使えないため preview を返す。
                                        repository.popularPreview(queryWord)
                                    } else {
                                        repository.search(
                                            word = queryWord,
                                            sort = currentSettings.searchSort,
                                            target = currentSettings.searchTarget,
                                            duration = currentSettings.searchDuration,
                                            bookmarkFilter = currentSettings.searchBookmarkFilter,
                                            includeR18 = currentSettings.allowR18,
                                            type = workType.apiType,
                                            forceRefresh = forceRefresh,
                                        )
                                    }
                                }
                            } else {
                                null
                            }
                        val novelPageDeferred =
                            if (workType.isNovel) {
                                async {
                                    repository.searchNovels(
                                        word = currentSettings.searchAgeRestriction.applyToQuery(normalized),
                                        sort = currentSettings.searchSort,
                                        target = currentSettings.searchTarget,
                                        duration = currentSettings.searchDuration,
                                        bookmarkFilter = currentSettings.searchBookmarkFilter,
                                        includeR18 = currentSettings.allowR18,
                                        forceRefresh = forceRefresh,
                                    )
                                }
                            } else {
                                null
                            }
                        val usersDeferred =
                            if (currentSettings.searchUsersEnabled) {
                                async { repository.searchUsers(normalized, forceRefresh = forceRefresh) }
                            } else {
                                null
                            }

                        val page = pageDeferred?.await()
                        val novelPage = novelPageDeferred?.await()
                        val users = usersDeferred?.await()

                        val initialFiltered =
                            page
                                ?.items
                                ?.filter { illust -> workType.acceptsIllustType(illust.type) }
                                ?.visibleInSearch(currentSettings)
                                .orEmpty()

                        var searchNextUrl = page?.nextUrl
                        val collectedItems = initialFiltered.toMutableList()

                        if (workType != SearchWorkType.Artworks && !workType.isNovel &&
                            collectedItems.size < TARGET_INITIAL_SEARCH_COUNT
                        ) {
                            var loopCount = 0
                            while (
                                collectedItems.size < TARGET_INITIAL_SEARCH_COUNT &&
                                searchNextUrl != null &&
                                loopCount < MAX_SEARCH_PAGES_ACCUMULATION
                            ) {
                                loopCount++
                                // Additional pages are optional: keep partial results on failure,
                                // but propagate cancellation even when a repository wraps it.
                                @Suppress("TooGenericExceptionCaught")
                                try {
                                    val nextPage = repository.nextPage(searchNextUrl)
                                    val nextFiltered =
                                        nextPage.items
                                            .filter { illust -> workType.acceptsIllustType(illust.type) }
                                            .visibleInSearch(currentSettings)
                                    collectedItems.addAll(nextFiltered)
                                    searchNextUrl = nextPage.nextUrl
                                } catch (error: Exception) {
                                    if (isCancellation(error)) throw error
                                    break
                                }
                            }
                        }

                        _uiState.update {
                            it.copy(
                                searchItems = collectedItems,
                                searchNextUrl = searchNextUrl,
                                searchNovelItems = novelPage?.items?.visibleNovelsWithSettings(it.settings).orEmpty(),
                                searchNovelNextUrl = novelPage?.nextUrl,
                                userSearchItems =
                                    users
                                        ?.items
                                        ?.filterNot { user -> user.id in it.mutedUsersSet }
                                        .orEmpty(),
                                userSearchNextUrl = users?.nextUrl,
                                loadState = LoadState.Loaded,
                                isSearchRefreshing = false,
                            )
                        }
                    }
                }
                searchSnapshot = null
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "search_query")
                val snapshot = searchSnapshot
                if (snapshot != null) {
                    _uiState.update {
                        it.copy(
                            searchDraft = snapshot.searchDraft,
                            activeSearchWord = snapshot.activeSearchWord,
                            searchItems = snapshot.searchItems,
                            searchNextUrl = snapshot.searchNextUrl,
                            searchNovelItems = snapshot.searchNovelItems,
                            searchNovelNextUrl = snapshot.searchNovelNextUrl,
                            userSearchItems = snapshot.userSearchItems,
                            userSearchNextUrl = snapshot.userSearchNextUrl,
                            loadState = LoadState.Error(loadFailureMessage(it, error)),
                            isSearchRefreshing = false,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            loadState = LoadState.Error(loadFailureMessage(it, error)),
                            isSearchRefreshing = false,
                        )
                    }
                }
            }
        }

    fun clearSearchResults() {
        val previousWord = _uiState.value.activeSearchWord
        if (previousWord.isNotBlank() && _uiState.value.searchItems.isNotEmpty()) {
            searchHistory[previousWord] = _uiState.value.toSearchSnapshot()
        }
        searchJob?.cancel()
        searchSnapshot = null
        _uiState.update {
            it.copy(
                searchDraft = "",
                activeSearchWord = "",
                searchItems = emptyList(),
                searchNextUrl = null,
                searchNovelItems = emptyList(),
                searchNovelNextUrl = null,
                userSearchItems = emptyList(),
                userSearchNextUrl = null,
                isSearchRefreshing = false,
                isSearchPaginating = false,
                isUserSearchPaginating = false,
                loadState = LoadState.Idle,
                searchSelectedTab = 0,
            )
        }
    }

    fun restoreSearchResults(snapshot: SearchEntrySnapshot) {
        searchJob?.cancel()
        searchSnapshot = null
        _uiState.update {
            it.copy(
                searchDraft = snapshot.query,
                activeSearchWord = snapshot.query,
                searchItems = snapshot.searchItems,
                searchNextUrl = snapshot.searchNextUrl,
                searchNovelItems = snapshot.searchNovelItems,
                searchNovelNextUrl = snapshot.searchNovelNextUrl,
                userSearchItems = snapshot.userSearchItems,
                userSearchNextUrl = snapshot.userSearchNextUrl,
                loadState = LoadState.Loaded,
                searchSelectedTab = snapshot.selectedTab,
            )
        }
    }

    /** 検索語の保存済み結果を返す（無ければ null）。 */
    fun searchHistorySnapshot(word: String): SearchSnapshot? = searchHistory[word]

    fun restoreSearchResults(snapshot: SearchSnapshot) {
        searchJob?.cancel()
        searchSnapshot = null
        _uiState.update {
            it.copy(
                searchDraft = snapshot.activeSearchWord,
                activeSearchWord = snapshot.activeSearchWord,
                searchItems = snapshot.searchItems,
                searchNextUrl = snapshot.searchNextUrl,
                searchNovelItems = snapshot.searchNovelItems,
                searchNovelNextUrl = snapshot.searchNovelNextUrl,
                userSearchItems = snapshot.userSearchItems,
                userSearchNextUrl = snapshot.userSearchNextUrl,
                loadState = LoadState.Loaded,
                searchSelectedTab = snapshot.searchSelectedTab,
            )
        }
    }

    /** 作品ページのタグから検索する（各プラットフォーム共通）。 */
    fun searchFromTag(word: String) {
        submitSearch(word)
    }

    /** 検索トップに戻ったとき、入力欄と確定語だけを消す（結果一覧は履歴として保持）。 */
    fun clearSearchDraftOnLanding() {
        val current = _uiState.value
        if (current.searchDraft.isBlank() && current.activeSearchWord.isBlank()) return
        _uiState.update { it.copy(searchDraft = "", activeSearchWord = "") }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(message = message) }
    }

    fun showCenteredError(message: String) {
        _uiState.update { it.copy(centeredError = message) }
    }

    fun clearCenteredError() {
        _uiState.update { it.copy(centeredError = null) }
    }

    fun handleIncomingIntent(link: IncomingLink?) {
        if (link == null) return
        if (link.launchedFromHistory) return
        link.dataString?.let(::pixivLoginCodeOrNull)?.let { code ->
            // Always allow validated Pixiv OAuth callbacks (needed for recovery web login).
            completeWebLogin(code)
            return
        }
        val parsedEvent = NativeIntentRouter.parse(link)
        // Keep the request pending while either lock screen is active. It is dispatched only
        // after authentication, so external intents cannot bypass app or privacy locks.
        if (_uiState.value.appLocked || _uiState.value.privacyLocked) {
            if (parsedEvent != null) pendingNativeIntentEvent = parsedEvent
            return
        }
        parsedEvent?.let(::dispatchNativeIntentEvent)
    }

    private fun isIntentReadyToDispatch(
        event: NativeIntentEvent,
        state: IllustiaUiState,
    ): Boolean {
        val requiresAuth =
            event is NativeIntentEvent.Text ||
                event is NativeIntentEvent.Tag ||
                event is NativeIntentEvent.Search
        val unauthenticated = requiresAuth && state.settings.refreshToken.isBlank()
        val locked = state.appLocked || state.privacyLocked
        return state.settingsLoaded && !locked && !unauthenticated
    }

    private fun applySearchOverrides(options: SearchQueryOptions) {
        if (options.isEmpty) return
        updateSettings { settings ->
            settings.copy(
                searchSort = options.sort ?: settings.searchSort,
                searchTarget = options.target ?: settings.searchTarget,
                searchWorkType = options.workType ?: settings.searchWorkType,
                searchDuration = options.duration ?: settings.searchDuration,
                searchBookmarkFilter = options.bookmarkFilter ?: settings.searchBookmarkFilter,
                searchAgeRestriction = options.ageRestriction ?: settings.searchAgeRestriction,
                allowR18 = options.allowR18 ?: settings.allowR18,
                hideAiWorks = options.hideAiWorks ?: settings.hideAiWorks,
            )
        }
    }

    private fun dispatchNativeIntentEvent(event: NativeIntentEvent) {
        val state = _uiState.value
        if (!isIntentReadyToDispatch(event, state)) {
            pendingNativeIntentEvent = event
            return
        }
        pendingNativeIntentEvent = null
        when (event) {
            is NativeIntentEvent.Artwork -> {
                if (event.playRickroll) {
                    _uiState.update { it.copy(pendingExternalUrl = NativeIntentRouter.RICKROLL_URL) }
                } else {
                    openIllust(event.id)
                }
            }

            is NativeIntentEvent.User -> {
                openUserPage(event.id)
            }

            is NativeIntentEvent.Tag -> {
                submitSearch(event.tag)
            }

            is NativeIntentEvent.Search -> {
                applySearchOverrides(event.options)
                submitSearch(event.word)
            }

            is NativeIntentEvent.Text -> {
                submitSearch(event.value)
            }

            is NativeIntentEvent.Image -> {
                _uiState.update {
                    it.copy(message = str(StringKey.MsgSharedImageReceived))
                }
            }
        }
    }

    protected override fun resumePendingNativeIntentIfReady() {
        val event = pendingNativeIntentEvent ?: return
        dispatchNativeIntentEvent(event)
    }

    fun handleClipboardText(value: String) {
        if (_uiState.value.appLocked || _uiState.value.privacyLocked) return
        when (val event = NativeIntentRouter.parseText(value)) {
            is NativeIntentEvent.Artwork -> {
                openIllust(event.id)
            }

            is NativeIntentEvent.User -> {
                openUserPage(event.id)
            }

            is NativeIntentEvent.Tag -> {
                submitSearch(event.tag)
            }

            is NativeIntentEvent.Search -> {
                applySearchOverrides(event.options)
                submitSearch(event.word)
            }

            else -> {
                Unit
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun clearPendingExternalUrl() {
        _uiState.update { it.copy(pendingExternalUrl = null) }
    }

    fun clearSearchHistory() {
        updateSettings { it.copy(searchHistory = emptyList()) }
    }

    fun removeSearchHistoryItem(query: String) {
        updateSettings {
            it.copy(
                searchHistory =
                    it.searchHistory.filterNot { item ->
                        item ==
                            query
                    },
            )
        }
    }

    fun clearFavoriteTags() {
        updateSettings { it.copy(favoriteTags = emptyList()) }
        _uiState.update { it.copy(message = str(StringKey.MsgWatchlistTagsDeleted)) }
    }

    fun clearMuteData() {
        updateSettings {
            it.copy(
                mutedIllusts = emptyList(),
                mutedUsers = emptyList(),
                mutedTags = emptyList(),
            )
        }
        _uiState.update { it.copy(message = str(StringKey.MsgMuteDataDeleted)) }
    }

    override fun toggleFavoriteTag(rawTag: String) {
        val tag = rawTag.trim().removePrefix("#")
        if (tag.isBlank()) return
        val current = _uiState.value.settings.favoriteTags
        val next = if (tag in current) current.filterNot { it == tag } else (listOf(tag) + current).distinct().take(24)
        updateSettings { it.copy(favoriteTags = next) }
        _uiState.update {
            it.copy(
                message =
                    if (tag in
                        current
                    ) {
                        str(StringKey.MsgWatchlistTagRemoved, tag)
                    } else {
                        str(StringKey.MsgWatchlistTagAdded, tag)
                    },
            )
        }
    }

    override fun refreshTimeline(forceRefresh: Boolean) {
        val requestedRestrict = _uiState.value.settings.followRestrict
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    isTimelineRefreshing = forceRefresh,
                    loadState = if (it.timelineItems.isEmpty()) LoadState.Loading else it.loadState,
                    timelineLoadState = if (it.timelineItems.isEmpty()) LoadState.Loading else it.timelineLoadState,
                )
            }
            try {
                val page =
                    telemetry.traceAsync("feed.timeline.refresh", "feed.timeline") {
                        repository.followingIllusts(requestedRestrict, forceRefresh = forceRefresh)
                    }
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) {
                        it.copy(isTimelineRefreshing = false)
                    } else {
                        it.copy(
                            timelineItems = page.items.visibleWithSettings(it.settings),
                            timelineNextUrl = page.nextUrl,
                            isTimelineRefreshing = false,
                            loadState = LoadState.Loaded,
                            timelineLoadState = LoadState.Loaded,
                            isOfflineCached = false,
                        )
                    }
                }
                val currentSettings = _uiState.value.settings
                if (FeatureFlag.DeltaEtagSync.resolve(currentSettings)) {
                    val token = currentSettings.refreshToken
                    if (token.isNotBlank()) {
                        appServices.recordFollowDeltaSnapshot(
                            token = token,
                            freshItems = page.items,
                            proxyBaseUrl = currentSettings.pixivImageProxyBaseUrl,
                        )
                    }
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_timeline_refresh")
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) return@update it.copy(isTimelineRefreshing = false)
                    val staleCacheEnabled = FeatureFlag.OfflineStaleCache.resolve(it.settings)
                    val canUseStale = staleCacheEnabled && it.timelineItems.isNotEmpty()
                    it.copy(
                        isTimelineRefreshing = false,
                        isOfflineCached = canUseStale,
                        loadState = if (canUseStale) LoadState.Loaded else LoadState.Error(loadFailureMessage(it, error)),
                        timelineLoadState = if (canUseStale) LoadState.Loaded else LoadState.Error(loadFailureMessage(it, error)),
                    )
                }
            }
        }
    }

    override fun loadMoreTimeline() {
        val state = _uiState.value
        val nextUrl = state.timelineNextUrl ?: return
        if (state.isTimelinePaginating) return
        val requestedRestrict = state.settings.followRestrict
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isTimelinePaginating = true) }
            try {
                val page =
                    telemetry.traceAsync("feed.timeline.load_more", "feed.timeline") {
                        repository.nextPage(nextUrl)
                    }
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) {
                        it.copy(isTimelinePaginating = false)
                    } else {
                        it.copy(
                            timelineItems = it.timelineItems.appendIllusts(page.items.visibleWithSettings(it.settings)),
                            timelineNextUrl = page.nextUrl,
                            isTimelinePaginating = false,
                        )
                    }
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_timeline_load_more")
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) return@update it.copy(isTimelinePaginating = false)
                    it.copy(
                        isTimelinePaginating = false,
                        centeredError = cleanErrorMessage(error),
                    )
                }
            }
        }
    }

    /** ショートフィードの並び替えに使う興味・既読の文脈を作る。 */
    private fun shortsFeedContext(state: IllustiaUiState): ShortsFeedContext {
        val settings = state.settings
        val likedArtists =
            settings.viewHistory
                .filter { it.isBookmarked }
                .mapTo(HashSet()) { it.artistId }
        val now =
            com.yunfie.illustia.platform
                .currentTimeMillis()
        return ShortsFeedContext(
            favoriteTags = settings.favoriteTags.mapTo(HashSet()) { it.lowercase() },
            likedArtistIds = likedArtists,
            seenIds = (settings.seenFeedIllusts + state.shortsFeedItems.map { it.id }).toHashSet(),
            historyIds = settings.viewHistory.mapTo(HashSet()) { it.id },
            nowEpochDay = (now / 86_400_000L),
            tasteSignals = feedTasteSignals(),
        )
    }

    fun refreshShortsFeed(forceRefresh: Boolean = false) {
        runLoading {
            val settings = _uiState.value.settings
            val homePage = repository.loadHome(HomeFeedKind.Recommended, forceRefresh = forceRefresh)
            val followingPage = repository.followingIllusts(settings.followRestrict, forceRefresh = forceRefresh)
            // 人気作も候補に加え、トップ作品を種にした関連作品で興味を掘り下げる。
            // 失敗しても主要2フィードは残るので握りつぶす。
            val rankingPage =
                runCatching { repository.loadRanking("day", forceRefresh = forceRefresh) }.getOrNull()
            val related =
                homePage.items
                    .take(RELATED_SEED_COUNT)
                    .flatMap { illust -> runCatching { repository.relatedIllusts(illust.id).items }.getOrNull().orEmpty() }
            _uiState.update { state ->
                val seeds =
                    interleaveIllusts(
                        homePage.items.visibleWithSettings(state.settings),
                        followingPage.items.visibleWithSettings(state.settings),
                    )
                val pool =
                    buildList {
                        addAll(seeds)
                        addAll(rankingPage?.items.orEmpty().visibleWithSettings(state.settings))
                        addAll(related.visibleWithSettings(state.settings))
                    }
                state.copy(
                    shortsFeedItems = buildShortsFeed(pool, shortsFeedContext(state)),
                    shortsFeedHomeNextUrl = homePage.nextUrl,
                    shortsFeedFollowingNextUrl = followingPage.nextUrl,
                )
            }
            warmSmartCache(_uiState.value.shortsFeedItems)
        }
    }

    fun updateShortsFeedCurrentIllust(
        illustId: Long,
        dwellMs: Long = 0L,
        swipeSpeed: Double = 0.0,
        bookmarked: Boolean = false,
    ) {
        val illust = _uiState.value.shortsFeedItems.firstOrNull { it.id == illustId }
        _uiState.update { it.copy(shortsFeedCurrentIllustId = illustId) }
        if (illust != null) {
            observeFeedSignal(illust, dwellMs, swipeSpeed, bookmarked)
        }
    }

    fun loadMoreShortsFeed() {
        val state = _uiState.value
        val homeNextUrl = state.shortsFeedHomeNextUrl
        val followingNextUrl = state.shortsFeedFollowingNextUrl
        if (homeNextUrl == null && followingNextUrl == null) return
        runLoading {
            val homePage = homeNextUrl?.let { repository.nextPage(it) }
            val followingPage = followingNextUrl?.let { repository.nextPage(it) }
            _uiState.update { current ->
                val additions =
                    interleaveIllusts(
                        homePage?.items.orEmpty().visibleWithSettings(current.settings),
                        followingPage?.items.orEmpty().visibleWithSettings(current.settings),
                    )
                val ranked = rankShortsFeedAdditions(additions, current.shortsFeedItems, shortsFeedContext(current))
                current.copy(
                    shortsFeedItems = current.shortsFeedItems.appendIllusts(ranked),
                    shortsFeedHomeNextUrl = homePage?.nextUrl,
                    shortsFeedFollowingNextUrl = followingPage?.nextUrl,
                )
            }
            warmSmartCache(_uiState.value.shortsFeedItems.takeLast(_uiState.value.settings.smartCacheItemCount))
        }
    }

    /** ショートフィードでいいねした作品を、セッションと長期プロファイルに強い好みとして記録する。 */
    fun recordShortsFeedBookmark(illust: Illust) {
        feedSession.recordBookmark(illust)
        observeFeedSignal(illust, dwellMs = 0L, swipeSpeed = 0.0, bookmarked = true)
    }

    /** いいね（ブックマーク）した作品の関連作品を、現在位置の直後からフィードに混ぜる。 */
    fun mixRelatedIntoShortsFeed(illust: Illust) {
        viewModelScope.launch(Dispatchers.Default) {
            val related =
                runCatching { repository.relatedIllusts(illust.id).items }
                    .getOrNull()
                    .orEmpty()
            if (related.isEmpty()) return@launch
            _uiState.update { state ->
                val visible = related.visibleWithSettings(state.settings)
                if (visible.isEmpty()) return@update state
                val items = state.shortsFeedItems
                val currentIndex = items.indexOfFirst { it.id == illust.id }
                val insertAt = if (currentIndex >= 0) currentIndex + 1 else items.size
                val existingIds = items.mapTo(HashSet()) { it.id }
                val fresh = visible.filter { existingIds.add(it.id) }
                if (fresh.isEmpty()) return@update state
                // 既にいいねした作家なので、直前の並びとの衝突だけ避けて並べる。
                val tail = items.subList(insertAt.coerceIn(0, items.size), items.size)
                val toInsert = rankShortsFeedAdditions(fresh.take(6), tail.reversed(), shortsFeedContext(state))
                val merged = items.toMutableList().apply { addAll(insertAt.coerceIn(0, size), toInsert) }
                state.copy(shortsFeedItems = merged)
            }
        }
    }

    override fun loadWatchlistTag(
        tag: String,
        forceRefresh: Boolean,
    ) {
        val normalized = tag.trim().removePrefix("#")
        if (normalized.isBlank()) return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    isWatchlistRefreshing = forceRefresh,
                    loadState = if (it.watchlistItems.isEmpty() || it.activeWatchlistTag != normalized) LoadState.Loading else it.loadState,
                )
            }
            try {
                val page =
                    telemetry.traceAsync("feed.watchlist.refresh", "feed.watchlist") {
                        repository.search(
                            word = normalized,
                            sort = _uiState.value.settings.searchSort,
                            target = _uiState.value.settings.searchTarget,
                            duration = _uiState.value.settings.searchDuration,
                            bookmarkFilter = _uiState.value.settings.searchBookmarkFilter,
                            includeR18 = _uiState.value.settings.allowR18,
                        )
                    }
                _uiState.update {
                    it.copy(
                        activeWatchlistTag = normalized,
                        watchlistItems = page.items.visibleWithSettings(it.settings),
                        watchlistNextUrl = page.nextUrl,
                        isWatchlistRefreshing = false,
                        loadState = LoadState.Loaded,
                    )
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_watchlist_refresh")
                _uiState.update {
                    it.copy(
                        isWatchlistRefreshing = false,
                        loadState = LoadState.Error(loadFailureMessage(it, error)),
                    )
                }
            }
        }
    }

    override fun loadMoreWatchlist() {
        val nextUrl = _uiState.value.watchlistNextUrl ?: return
        if (_uiState.value.isWatchlistPaginating) return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isWatchlistPaginating = true) }
            try {
                val page =
                    telemetry.traceAsync("feed.watchlist.load_more", "feed.watchlist") {
                        repository.nextPage(nextUrl)
                    }
                _uiState.update {
                    it.copy(
                        watchlistItems = it.watchlistItems.appendIllusts(page.items.visibleWithSettings(it.settings)),
                        watchlistNextUrl = page.nextUrl,
                        isWatchlistPaginating = false,
                    )
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_watchlist_load_more")
                _uiState.update {
                    it.copy(
                        isWatchlistPaginating = false,
                        centeredError = cleanErrorMessage(error),
                    )
                }
            }
        }
    }

    override fun refreshFollowingUsers(forceRefresh: Boolean) {
        val requestedRestrict = _uiState.value.settings.followRestrict
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    isFollowingRefreshing = forceRefresh,
                    loadState = if (it.followingUsers.isEmpty()) LoadState.Loading else it.loadState,
                    followingUsersLoadState = if (it.followingUsers.isEmpty()) LoadState.Loading else it.followingUsersLoadState,
                )
            }
            try {
                val page = repository.followingUsers(requestedRestrict, forceRefresh = forceRefresh)
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) {
                        it.copy(isFollowingRefreshing = false)
                    } else {
                        it.copy(
                            followingUsers = page.items,
                            followingUsersNextUrl = page.nextUrl,
                            isFollowingRefreshing = false,
                            loadState = LoadState.Loaded,
                            followingUsersLoadState = LoadState.Loaded,
                        )
                    }
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_following_users_refresh")
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) return@update it.copy(isFollowingRefreshing = false)
                    it.copy(
                        isFollowingRefreshing = false,
                        loadState = LoadState.Error(loadFailureMessage(it, error)),
                        followingUsersLoadState = LoadState.Error(loadFailureMessage(it, error)),
                    )
                }
            }
        }
    }

    override fun loadMoreFollowingUsers() {
        val state = _uiState.value
        val nextUrl = state.followingUsersNextUrl ?: return
        if (state.isFollowingPaginating) return
        val requestedRestrict = state.settings.followRestrict
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isFollowingPaginating = true) }
            try {
                val page = repository.nextUserSearchPage(nextUrl)
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) {
                        it.copy(isFollowingPaginating = false)
                    } else {
                        it.copy(
                            followingUsers = it.followingUsers + page.items,
                            followingUsersNextUrl = page.nextUrl,
                            isFollowingPaginating = false,
                        )
                    }
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "feed_following_users_load_more")
                _uiState.update {
                    if (it.settings.followRestrict != requestedRestrict) return@update it.copy(isFollowingPaginating = false)
                    it.copy(
                        isFollowingPaginating = false,
                        centeredError = cleanErrorMessage(error),
                    )
                }
            }
        }
    }

    override fun clearViewHistory() {
        updateSettings { it.copy(viewHistory = emptyList()) }
    }

    override fun removeViewHistory(ids: Collection<Long>) {
        val targetIds = ids.toSet()
        if (targetIds.isEmpty()) return
        updateSettings { settings ->
            settings.copy(
                viewHistory = settings.viewHistory.filterNot { illust -> illust.id in targetIds },
            )
        }
    }

    fun exportManagedData(uri: String) {
        val settings = _uiState.value.settings
        viewModelScope.launch(Dispatchers.Default) {
            runCatching {
                documentIo.export(uri, settings)
            }.onSuccess {
                _uiState.update { it.copy(message = str(StringKey.MsgDataExported)) }
            }.onFailure { expectedFailure ->
                if (isCancellation(expectedFailure)) throw expectedFailure
                _uiState.update { it.copy(centeredError = str(StringKey.ErrorDataExportFailed)) }
            }
        }
    }

    fun importManagedData(uri: String) {
        viewModelScope.launch(Dispatchers.Default) {
            runCatching {
                val current = _uiState.value.settings
                val imported = documentIo.import(uri, current)
                repository.saveSettings(imported, current)
                imported
            }.onSuccess { imported ->
                _uiState.update { it.withSettings(imported).copy(message = str(StringKey.MsgDataImported)) }
            }.onFailure { expectedFailure ->
                if (isCancellation(expectedFailure)) throw expectedFailure
                _uiState.update { it.copy(centeredError = str(StringKey.ErrorDataImportFailed)) }
            }
        }
    }
}

private fun IllustiaUiState.withNovelBookmark(
    novelId: Long,
    isBookmarked: Boolean,
): IllustiaUiState {
    fun NovelPreview.updated(): NovelPreview =
        if (id != novelId || this.isBookmarked == isBookmarked) {
            this
        } else {
            copy(
                isBookmarked = isBookmarked,
                totalBookmarks = (totalBookmarks + if (isBookmarked) 1 else -1).coerceAtLeast(0),
            )
        }

    return copy(
        novelItems = novelItems.map { it.updated() },
        searchNovelItems = searchNovelItems.map { it.updated() },
        selectedNovel = selectedNovel?.updated(),
    )
}
