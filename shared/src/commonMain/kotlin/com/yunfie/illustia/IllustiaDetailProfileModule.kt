package com.yunfie.illustia

import com.yunfie.illustia.CachedUserProfile
import com.yunfie.illustia.UserProfileCache
import com.yunfie.illustia.data.proxyPixivImageUrl
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.UserPreview
import com.yunfie.illustia.models.UserProfile
import com.yunfie.illustia.models.pixiv.AccountEditResult
import com.yunfie.illustia.models.pixiv.Comment
import com.yunfie.illustia.models.pixiv.UgoiraPlayback
import com.yunfie.illustia.models.pixiv.UserProfileEdit
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.ViewModelDepsApi
import com.yunfie.illustia.settings.FeatureFlag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HTTP_STATUS_NOT_FOUND = 404

/** Illustration detail, image viewer, user profile, follow, and mute interactions. */
@Suppress("LargeClass")
abstract class IllustiaDetailProfileModule(
    deps: ViewModelDepsApi,
) : IllustiaAuthFeedModule(deps) {
    override fun openIllust(illust: Illust) {
        captureProfileReturnDetail()
        recordViewHistory(illust)
        val cached = detailSnapshots[illust.id]
        _uiState.update {
            it.copy(
                selectedIllust = cached?.illust ?: illust,
                selectedIllustError = null,
                selectedIllustErrorId = null,
                selectedIllustUser = cached?.user,
                selectedIllustFirstComment = cached?.firstComment,
                relatedIllusts = cached?.relatedIllusts ?: emptyList(),
                relatedIllustsLoaded = cached?.relatedIllustsLoaded == true,
            )
        }
        requestDetailNavigation(illust.id)
        launchDetailExtras(illust)
    }

    private fun recordViewHistory(illust: Illust) {
        viewModelScope.launch(Dispatchers.Default) {
            val currentSettings = _uiState.value.settings
            if (currentSettings.saveViewHistory) {
                if (currentSettings.viewHistory.firstOrNull()?.id == illust.id) return@launch
                val isBookmarked = illust.isBookmarked || _uiState.value.bookmarkItems.any { it.id == illust.id }
                val recordedIllust = if (illust.isBookmarked != isBookmarked) illust.copy(isBookmarked = isBookmarked) else illust
                val history =
                    (listOf(recordedIllust) + currentSettings.viewHistory)
                        .distinctBy { it.id }
                        .take(48)
                updateSettings { it.copy(viewHistory = history) }
            }
        }
    }

    @Suppress("LongMethod")
    private fun launchDetailExtras(illust: Illust) {
        if (detailExtrasPaused) {
            // 停止中の openIllust を取りこぼさない。シートを閉じた時点でこの作品を取得し直す。
            pendingDetailExtrasIllust = illust
            return
        }
        pendingDetailExtrasIllust = null
        detailExtrasJob?.cancel()
        detailExtrasJob =
            viewModelScope.launch(Dispatchers.Default) {
                try {
                    telemetry.traceAsync("illust.detail.load", "illust.detail") {
                        // 履歴やプロフィールのカードは詳細情報が欠けている場合があるため、
                        // artistId の有無にかかわらず詳細を取得する。404 もここで検出でき、
                        // 取得に失敗したときは catch 側で selectedIllustError を設定する。
                        val fullIllust = repository.illustDetail(illust.id)
                        kotlinx.coroutines.coroutineScope {
                            val relatedDeferred = async { repository.relatedIllusts(illust.id) }
                            val userDeferred =
                                fullIllust.artistId.takeIf { it > 0L }?.let { artistId ->
                                    async { repository.userDetail(artistId) }
                                }
                            val related = relatedDeferred.await()
                            val user = userDeferred?.await()
                            _uiState.update {
                                val currentIllust = it.selectedIllust
                                if (currentIllust?.id != illust.id) {
                                    it
                                } else {
                                    val mergedIllust = fullIllust.copy(isBookmarked = currentIllust.isBookmarked)
                                    it.copy(
                                        selectedIllust = mergedIllust,
                                        relatedIllusts = related.items.visibleRelatedWithSettings(it.settings),
                                        relatedIllustsLoaded = true,
                                        selectedIllustUser = user,
                                        selectedIllustFirstComment = null,
                                    )
                                }
                            }
                            if (fullIllust.artistId > 0L) {
                                val updatedHistory =
                                    _uiState.value.settings.viewHistory.map {
                                        if (it.id == illust.id) fullIllust.copy(isBookmarked = it.isBookmarked) else it
                                    }
                                updateSettings { it.copy(viewHistory = updatedHistory) }
                            }
                        }
                    }
                } catch (expectedFailure: Exception) {
                    val error = expectedFailure
                    if (isCancellation(error)) throw error
                    if (handleAuthExpired(error)) return@launch
                    telemetry.recordException(error, tag = "illust_detail", extras = mapOf("illustId" to illust.id))
                    val errorMessage = illustOpenErrorMessage(error)
                    _uiState.update {
                        if (it.selectedIllust?.id == illust.id) {
                            // 取得に失敗してもスピナーを回し続けない。空のまま「完了」にする。
                            // 履歴やプロフィールから開いた場合もカード情報を表示したままにせず、
                            // 404 などの失敗を詳細画面側のエラーとして出す。
                            it.copy(
                                selectedIllustError = errorMessage,
                                selectedIllustErrorId = illust.id,
                                message = errorMessage,
                                relatedIllustsLoaded = true,
                            )
                        } else {
                            it
                        }
                    }
                }
            }
    }

    override fun openIllust(illustId: Long) {
        if (illustId <= 0L) return
        val retryAfterError = _uiState.value.selectedIllustErrorId == illustId
        // オフラインなどで再試行を繰り返すと、開始時に毎回エラーを消していたため
        // エラー → スケルトン → エラー と点滅していた。再試行中は前回のエラーを
        // 出したままにし、取得成功時だけ消す。初回表示（エラー無し）は従来どおり。
        if (!retryAfterError) {
            _uiState.update { it.copy(selectedIllustError = null, selectedIllustErrorId = null) }
        }
        requestDetailNavigation(illustId)
        // 一度エラーになった作品はローカルキャッシュを信頼せず必ず取り直す。
        val localIllust = if (retryAfterError) null else findIllustById(illustId)
        if (localIllust != null && localIllust.artistId > 0L) {
            openIllust(localIllust)
            return
        }
        detailExtrasJob?.cancel()
        detailExtrasJob =
            viewModelScope.launch(Dispatchers.Default) {
                try {
                    telemetry.traceAsync("illust.detail.load", "illust.detail") {
                        val illust = repository.illustDetail(illustId)
                        withContext(Dispatchers.Main) {
                            openIllust(illust)
                        }
                    }
                } catch (expectedFailure: Exception) {
                    val error = expectedFailure
                    if (isCancellation(error)) throw error
                    if (handleAuthExpired(error)) return@launch
                    telemetry.recordException(error, tag = "illust_detail", extras = mapOf("illustId" to illustId))
                    withContext(Dispatchers.Main) {
                        _uiState.update {
                            it.copy(
                                selectedIllustError = illustOpenErrorMessage(error),
                                selectedIllustErrorId = illustId,
                                message = illustOpenErrorMessage(error),
                            )
                        }
                    }
                }
            }
    }

    private fun illustOpenErrorMessage(error: Throwable): String =
        if (error.findPixivApiException()?.statusCode == HTTP_STATUS_NOT_FOUND) {
            str(StringKey.ErrorIllustNotFound)
        } else {
            cleanErrorMessage(error, str(StringKey.ErrorLoadDetailFailed))
        }

    override suspend fun getIllustPreviewUrl(illustId: Long): String? =
        withContext(Dispatchers.Default) {
            findIllustById(illustId)?.mediumImageUrl
                ?: runCatching { repository.illustDetail(illustId).mediumImageUrl }.getOrNull()
        }

    /**
     * 手動リフレッシュ。戻り値の Job が完了するまでが実際の取得時間なので、
     * UI 側は固定 delay ではなくこれを見てインジケータを閉じる。
     */
    fun refreshIllustDetail(illustId: Long): Job {
        detailExtrasJob?.cancel()
        _uiState.update { it.copy(isSelectedIllustRefreshing = true) }
        val job =
            viewModelScope.launch(Dispatchers.Default) {
                try {
                    val fullIllust = repository.illustDetail(illustId)
                    kotlinx.coroutines.coroutineScope {
                        val relatedDeferred = async { repository.relatedIllusts(illustId) }
                        val userDeferred =
                            fullIllust.artistId.takeIf { it > 0L }?.let { artistId ->
                                async { repository.userDetail(artistId) }
                            }
                        val related = relatedDeferred.await()
                        val user = userDeferred?.await()
                        _uiState.update {
                            if (it.selectedIllust?.id != illustId) {
                                it
                            } else {
                                it.copy(
                                    selectedIllust = fullIllust,
                                    relatedIllusts = related.items.visibleRelatedWithSettings(it.settings),
                                    relatedIllustsLoaded = true,
                                    selectedIllustUser = user,
                                    selectedIllustFirstComment = null,
                                )
                            }
                        }
                    }
                } catch (expectedFailure: Exception) {
                    val error = expectedFailure
                    if (isCancellation(error)) return@launch
                    if (handleAuthExpired(error)) return@launch
                    _uiState.update {
                        if (it.selectedIllust?.id == illustId) {
                            it.copy(
                                message = cleanErrorMessage(error, str(StringKey.ErrorLoadDetailFailed)),
                                relatedIllustsLoaded = true,
                            )
                        } else {
                            it
                        }
                    }
                } finally {
                    withContext(NonCancellable) {
                        _uiState.update { it.copy(isSelectedIllustRefreshing = false) }
                    }
                }
            }
        detailExtrasJob = job
        return job
    }

    fun lazyLoadPartialIllust(illustId: Long) {
        val currentSettings = _uiState.value.settings
        val target = currentSettings.viewHistory.find { it.id == illustId } ?: return
        if (target.artistId != 0L) return

        viewModelScope.launch {
            try {
                val fullIllust = repository.illustDetail(illustId)
                updateSettings { current ->
                    val updatedHistory =
                        current.viewHistory.map {
                            if (it.id == illustId) fullIllust.copy(isBookmarked = it.isBookmarked) else it
                        }
                    current.copy(viewHistory = updatedHistory)
                }
            } catch (expectedFailure: Exception) {
                if (isCancellation(expectedFailure)) throw expectedFailure
                logger.warn("IllustiaViewModel", "Failed to lazily refresh illustration detail", expectedFailure)
            }
        }
    }

    /**
     * コメントシートが作品詳細の上に開く間、関連作品・ユーザー詳細の取得と、その結果による
     * UI 状態の更新を止める。重なったアニメーション中に状態更新が走らないようにするだけで、
     * 表示内容は変わらない（シートを閉じると通常の詳細取得に戻る）。
     *
     * 解除時は打ち切った取得を必ずやり直す。以前はジョブが cancel されたまま再開されず、
     * コメントを閉じても関連作品や作者名が空のまま残っていた。
     */
    fun setDetailExtrasSuppressed(suppressed: Boolean) {
        detailExtrasPaused = suppressed
        if (suppressed) {
            detailExtrasJob?.cancel()
            return
        }
        val pending = pendingDetailExtrasIllust
        pendingDetailExtrasIllust = null
        val current = pending ?: _uiState.value.selectedIllust
        if (current != null) launchDetailExtras(current)
    }

    /**
     * コメントシートを開く直前に呼ぶ。詳細の追加取得を止め、コメントの取得とパースを
     * 先に走らせておくことで、シートのスライドインと状態更新が重ならないようにする。
     * コメントの描画は従来どおり [CommentScreen] が行う。
     */
    fun openComments(target: Pair<Long, com.yunfie.illustia.data.pixiv.CommentArtworkType>) {
        setDetailExtrasSuppressed(true)
        viewModelScope.launch(Dispatchers.Default) {
            runCatching {
                when (target.second) {
                    com.yunfie.illustia.data.pixiv.CommentArtworkType.ILLUST -> repository.illustComments(target.first)
                    com.yunfie.illustia.data.pixiv.CommentArtworkType.NOVEL -> repository.novelComments(target.first)
                }
            }
        }
    }

    fun closeIllust() {
        detailExtrasJob?.cancel()
        _uiState.update { it.copy(selectedIllust = null, selectedIllustUser = null, selectedIllustFirstComment = null) }
    }

    fun closeIllustAfterTransition(
        illustId: Long,
        delayMillis: Long,
    ) {
        detailExtrasJob?.cancel()
        detailExtrasJob =
            viewModelScope.launch {
                delay(delayMillis)
                _uiState.update {
                    if (it.selectedIllust?.id == illustId) {
                        it.copy(selectedIllust = null, selectedIllustUser = null, selectedIllustFirstComment = null)
                    } else {
                        it
                    }
                }
            }
    }

    fun restoreIllustDetail(
        illust: Illust,
        user: UserProfile?,
        firstComment: Comment?,
        relatedIllusts: List<Illust>,
        relatedIllustsLoaded: Boolean = false,
    ) {
        detailExtrasJob?.cancel()
        _uiState.update {
            it.copy(
                selectedIllust = illust,
                selectedIllustUser = user,
                selectedIllustFirstComment = firstComment,
                relatedIllusts = relatedIllusts,
                relatedIllustsLoaded = relatedIllustsLoaded,
            )
        }
    }

    fun openImageViewer(
        illust: Illust,
        startPage: Int = 0,
    ) {
        val page = startPage.coerceAtLeast(0)
        _uiState.update { it.copy(imageViewerIllust = illust, imageViewerStartPage = page, imageViewerCurrentPage = page) }
        requestImageViewerNavigation()
    }

    fun updateImageViewerPage(page: Int) {
        _uiState.update { it.copy(imageViewerCurrentPage = page.coerceAtLeast(0)) }
    }

    suspend fun loadUgoiraPlayback(illustId: Long): UgoiraPlayback =
        withContext(Dispatchers.Default) {
            val metadata = repository.ugoiraMetadata(illustId)
            val zipUrl =
                metadata.ugoiraMetadata.zipUrls.medium.ifBlank {
                    throw IllegalStateException("Ugoira zip URL is missing.")
                }
            val requestUrl = proxyPixivImageUrl(zipUrl, _uiState.value.settings.pixivImageProxyBaseUrl)
            val cacheRoot = "${appPaths.cacheDir()}/ugoira/$illustId"
            repository.prepareUgoira(
                url = requestUrl,
                cacheDir = cacheRoot,
                frames = metadata.ugoiraMetadata.frames,
            )
        }

    fun closeImageViewer() {
        _uiState.update { it.copy(imageViewerIllust = null, imageViewerStartPage = 0, imageViewerCurrentPage = 0) }
    }

    override fun onIllustLongPressById(illustId: Long) {
        onIllustLongPress(illustId)
    }

    fun onIllustLongPress(illust: Illust) {
        _uiState.update {
            it.copy(longPressedIllust = illust, longPressedUser = null, longPressedTag = null)
        }
    }

    fun onIllustLongPress(
        illustId: Long,
        fallback: Illust? = null,
    ) {
        val illust = findIllustById(illustId) ?: fallback ?: return
        onIllustLongPress(illust)
    }

    fun closeIllustOptions() {
        _uiState.update { it.copy(longPressedIllust = null) }
    }

    // Only reachable while the Miuix QuickPeek flag is on; the cards gate the long-press on it.
    fun onUserLongPress(user: UserPreview) {
        if (!FeatureFlag.MiuixQuickPeek.resolve(_uiState.value.settings)) return
        _uiState.update {
            it.copy(longPressedUser = user, longPressedIllust = null, longPressedTag = null)
        }
    }

    fun closeUserOptions() {
        _uiState.update { it.copy(longPressedUser = null) }
    }

    fun toggleFollowPreview(user: UserPreview) {
        if (!requireLogin()) return
        runLoading {
            if (user.isFollowed) {
                repository.unfollowUser(user.id)
            } else {
                repository.followUser(user.id, _uiState.value.settings.followRestrict)
            }
            val followed = !user.isFollowed
            _uiState.update { state ->
                state.copy(
                    longPressedUser = state.longPressedUser?.takeIf { it.id == user.id }?.copy(isFollowed = followed),
                    userSearchItems =
                        state.userSearchItems.map {
                            if (it.id == user.id) it.copy(isFollowed = followed) else it
                        },
                    followingUsers =
                        state.followingUsers.map {
                            if (it.id == user.id) it.copy(isFollowed = followed) else it
                        },
                )
            }
        }
    }

    override fun openTagOptions(
        rawTag: String,
        imageUrl: String?,
    ) {
        val tag = rawTag.trim().removePrefix("#").trim()
        if (tag.isBlank()) return
        _uiState.update {
            it.copy(
                longPressedIllust = null,
                longPressedTag =
                    TagPreview(
                        tag = tag,
                        imageUrl = imageUrl?.takeIf(String::isNotBlank),
                    ),
            )
        }
    }

    fun closeTagOptions() {
        _uiState.update { it.copy(longPressedTag = null) }
    }

    fun openUser(user: UserPreview) {
        openUserPage(user.id)
    }

    fun openUser(userId: Long) {
        openUserPage(userId)
    }

    fun closeUser() {
        closeUserPage()
    }

    fun openUserPage(user: UserPreview) {
        openUserPage(user.id)
    }

    fun openCurrentUserProfile() {
        val settings = _uiState.value.settings
        if (settings.refreshToken.isBlank()) {
            openAccountSwitcher()
            return
        }

        val cachedUserId = _uiState.value.currentAccount?.id ?: settings.bookmarkUserId
        if (cachedUserId != null && cachedUserId > 0L) {
            openUserPage(cachedUserId)
        }

        viewModelScope.launch {
            try {
                val myProfile =
                    withContext(Dispatchers.Default) {
                        repository.currentUserProfile()
                    }
                _uiState.update { current ->
                    val existing = current.currentAccount
                    val updatedAccount =
                        if (existing != null) {
                            existing.copy(
                                id = myProfile.userId,
                                name = myProfile.name,
                                account = myProfile.pixivId,
                                profileImageUrl = myProfile.profileImageUrl ?: existing.profileImageUrl,
                            )
                        } else {
                            UserProfile(
                                id = myProfile.userId,
                                name = myProfile.name,
                                account = myProfile.pixivId,
                                profileImageUrl = myProfile.profileImageUrl,
                                backgroundImageUrl = null,
                                comment = "",
                                isFollowed = false,
                            )
                        }
                    current.copy(currentAccount = updatedAccount)
                }
                saveCurrentAccount()

                if (cachedUserId != myProfile.userId) {
                    openUserPage(myProfile.userId)
                }
            } catch (expectedFailure: Exception) {
                if (isCancellation(expectedFailure)) throw expectedFailure
                if (handleAuthExpired(expectedFailure)) return@launch
                if (cachedUserId == null || cachedUserId <= 0L) {
                    val message = loadFailureMessage(_uiState.value, expectedFailure, str(StringKey.ErrorLoadArtistFailed))
                    _uiState.update { it.copy(message = message) }
                }
            }
        }
    }

    override suspend fun updateUserProfile(profile: UserProfileEdit): AccountEditResult =
        withContext(Dispatchers.Default) {
            val result = repository.setUserProfile(profile)
            if (result.isSucceeded) {
                _uiState.update { current ->
                    val existing = current.currentAccount
                    val updatedAccount =
                        existing?.copy(
                            name = profile.userName,
                            comment = profile.comment,
                        )
                    val selectedUser = current.selectedUser
                    val updatedSelectedUser =
                        if (selectedUser != null &&
                            (selectedUser.id == existing?.id || current.settings.accounts.any { it.userId == selectedUser.id })
                        ) {
                            selectedUser.copy(
                                name = profile.userName,
                                comment = profile.comment,
                            )
                        } else {
                            selectedUser
                        }
                    current.copy(
                        currentAccount = updatedAccount,
                        selectedUser = updatedSelectedUser,
                    )
                }
                saveCurrentAccount()
            }
            result
        }

    override fun openUserPage(userId: Long) = loadUserPage(userId, forceRefresh = false)

    fun refreshUserPage(userId: Long) = loadUserPage(userId, forceRefresh = true)

    private fun loadUserPage(
        userId: Long,
        forceRefresh: Boolean,
    ) {
        if (userId <= 0L) {
            _uiState.update { it.copy(message = str(StringKey.ErrorLoadArtistFailed)) }
            return
        }
        closeUserPageJob?.cancel()
        closeUserPageJob = null
        val session = userProfileRequests.open(userId, _uiState.value.settings.refreshToken)
        userPageSnapshot = snapshotUserPageState()
        captureProfileReturnDetail()
        val cached = if (forceRefresh) null else userProfileCache.get(userId, _uiState.value.settings)
        _userNavigationRequests.tryEmit(userId)
        _uiState.update { state ->
            val empty =
                state.clearClosedUserPage().copy(
                    selectedUserId = userId,
                    showUserPage = true,
                    message = null,
                )
            cached?.restore(empty) ?: empty
        }
        if (cached != null) {
            userPageSnapshot = null
            return
        }
        session.scope.launch {
            try {
                val profile = withContext(Dispatchers.Default) { repository.userDetail(userId, forceRefresh = forceRefresh) }
                if (!isCurrentProfileRequest(session)) return@launch
                _uiState.update {
                    it.copy(
                        selectedUser = profile,
                        selectedUserError = null,
                        loadState = LoadState.Loaded,
                    )
                }
                userPageSnapshot = null
                userProfileCache.put(_uiState.value)
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (!isCurrentProfileRequest(session)) return@launch
                if (handleAuthExpired(error)) return@launch
                userProfileRequests.close()
                val message = profileFailureMessage(error, str(StringKey.ErrorLoadArtistFailed))
                _uiState.update {
                    it.copy(
                        selectedUserError = message,
                        isSelectedUserIllustsPaginating = false,
                        isSelectedUserBookmarksPaginating = false,
                    )
                }
            }
        }
        loadProfileWorks(session)
    }

    internal fun loadProfileWorks(
        session: UserProfileRequests.Session,
        nextUrl: String? = null,
    ) {
        if (!isCurrentProfileRequest(session) || _uiState.value.isSelectedUserIllustsPaginating) return
        _uiState.update {
            it.copy(
                isSelectedUserIllustsPaginating = true,
                selectedUserIllustsError = null,
            )
        }
        session.scope.launch {
            try {
                val page =
                    withContext(Dispatchers.Default) {
                        if (nextUrl == null) repository.userIllusts(session.userId) else repository.nextPage(nextUrl)
                    }
                if (!isCurrentProfileRequest(session)) return@launch
                val items = withContext(Dispatchers.Default) { page.items.visibleKeepingMuted(_uiState.value.settings) }
                if (!isCurrentProfileRequest(session)) return@launch
                _uiState.update { state ->
                    state.copy(
                        selectedUserIllusts = if (nextUrl == null) items else state.selectedUserIllusts.appendIllusts(items),
                        selectedUserNextUrl = page.nextUrl,
                        selectedUserIllustsLoaded = true,
                        selectedUserIllustsError = null,
                        isSelectedUserIllustsPaginating = false,
                    )
                }
                userProfileCache.put(_uiState.value)
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                if (!isCurrentProfileRequest(session)) return@launch
                _uiState.update { it.copy(isSelectedUserIllustsPaginating = false) }
                if (handleAuthExpired(error)) return@launch
                telemetry.recordException(error, tag = "user_illusts_load")
                val errorMsg = profileFailureMessage(error, str(StringKey.ErrorLoadArtistFailed))
                _uiState.update { state ->
                    if (nextUrl == null && state.selectedUserIllusts.isEmpty()) {
                        state.copy(selectedUserIllustsError = errorMsg)
                    } else {
                        state.copy(message = cleanErrorMessage(error))
                    }
                }
            }
        }
    }

    fun setActiveUserProfile(userId: Long?) {
        if (userId == null) {
            userProfileRequests.close()
            _uiState.update { it.copy(isSelectedUserIllustsPaginating = false, isSelectedUserBookmarksPaginating = false) }
            return
        }
        val current = userProfileRequests.current()
        if (current != null && current.userId == userId && isCurrentProfileRequest(current)) return
        val state = _uiState.value
        if (state.selectedUserId == userId && !state.userPageDismissed) {
            if (state.selectedUser == null) {
                if (state.selectedUserError == null) {
                    openUserPage(userId)
                }
            } else {
                val session = userProfileRequests.open(userId, state.settings.refreshToken)
                if (!state.selectedUserIllustsLoaded && state.selectedUserIllustsError == null) loadProfileWorks(session)
            }
        }
    }

    fun hideUserPage() {
        closeUserPageJob?.cancel()
        userProfileRequests.close()
        _uiState.update { it.copy(isSelectedUserIllustsPaginating = false, isSelectedUserBookmarksPaginating = false) }
        _uiState.update {
            it.copy(userPageDismissed = true)
        }
    }

    fun closeUserPage() {
        closeUserPageJob?.cancel()
        userProfileRequests.close()
        _uiState.update { it.copy(isSelectedUserIllustsPaginating = false, isSelectedUserBookmarksPaginating = false) }
        _uiState.update {
            it.copy(
                showUserPage = false,
                userPageDismissed = true,
            )
        }
        closeUserPageJob =
            viewModelScope.launch {
                delay(350)
                _uiState.update {
                    it.clearClosedUserPage()
                }
                closeUserPageJob = null
            }
    }

    fun restoreProfileReturnDetail(): Boolean {
        val snapshot = profileReturnDetail ?: return false
        profileReturnDetail = null
        detailExtrasJob?.cancel()
        _uiState.update {
            it.copy(
                selectedIllust = snapshot.illust,
                selectedIllustUser = snapshot.user,
                selectedIllustFirstComment = snapshot.firstComment,
                relatedIllusts = snapshot.relatedIllusts,
                relatedIllustsLoaded = snapshot.relatedIllustsLoaded,
            )
        }
        return true
    }

    fun toggleFollow(user: UserProfile) {
        runLoading {
            if (user.isFollowed) {
                repository.unfollowUser(user.id)
            } else {
                repository.followUser(user.id, _uiState.value.settings.followRestrict)
            }
            val updated = repository.userDetail(user.id)
            userProfileCache.updateUser(updated)
            _uiState.update { state ->
                state.copy(
                    selectedUser = if (state.selectedUser?.id == user.id) updated else state.selectedUser,
                    selectedIllustUser = if (state.selectedIllustUser?.id == user.id) updated else state.selectedIllustUser,
                    userSearchItems =
                        state.userSearchItems.map {
                            if (it.id == user.id) it.copy(isFollowed = updated.isFollowed) else it
                        },
                )
            }
        }
    }

    fun muteIllust(id: Long) {
        updateSettings { it.copy(mutedIllusts = (it.mutedIllusts + id).distinct()) }
        removeMutedFromVisibleLists()
    }

    fun muteUser(id: Long) {
        updateSettings { it.copy(mutedUsers = (it.mutedUsers + id).distinct()) }
        removeMutedFromVisibleLists()
    }

    override fun muteTag(tag: String) {
        updateSettings { it.copy(mutedTags = (it.mutedTags + tag).distinct()) }
        removeMutedFromVisibleLists()
    }

    override fun muteTagPattern(pattern: String) {
        val normalized = pattern.trim()
        if (normalized.isEmpty()) return
        updateSettings { it.copy(mutedTagPatterns = (it.mutedTagPatterns + normalized).distinct()) }
        removeMutedFromVisibleLists()
    }

    override fun muteTagCombo(tags: List<String>) {
        val normalized = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (normalized.size < 2) return
        val encoded = encodeMutedTagCombo(normalized)
        updateSettings { it.copy(mutedTagCombos = (it.mutedTagCombos + encoded).distinct()) }
        removeMutedFromVisibleLists()
    }

    override fun unmuteIllust(id: Long) {
        updateSettings { it.copy(mutedIllusts = it.mutedIllusts.filterNot { mutedId -> mutedId == id }) }
    }

    override fun unmuteUser(id: Long) {
        updateSettings { it.copy(mutedUsers = it.mutedUsers.filterNot { mutedId -> mutedId == id }) }
    }

    override fun unmuteTag(tag: String) {
        updateSettings { it.copy(mutedTags = it.mutedTags.filterNot { mutedTag -> mutedTag == tag }) }
    }

    override fun unmuteTagPattern(pattern: String) {
        updateSettings { it.copy(mutedTagPatterns = it.mutedTagPatterns.filterNot { mutedPattern -> mutedPattern == pattern }) }
    }

    override fun unmuteTagCombo(encoded: String) {
        updateSettings { it.copy(mutedTagCombos = it.mutedTagCombos.filterNot { combo -> combo == encoded }) }
    }

    override fun setShowMutedInSearch(show: Boolean) {
        updateSettings { it.copy(showMutedInSearch = show) }
        removeMutedFromVisibleLists()
    }

    fun reportIllust(
        illustId: Long,
        problemType: String?,
        message: String?,
        onComplete: ((Boolean) -> Unit)? = null,
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                repository.reportIllust(illustId, problemType, message)
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(message = str(StringKey.MsgReportSubmitted)) }
                    onComplete?.invoke(true)
                }
            } catch (expectedFailure: Exception) {
                if (isCancellation(expectedFailure)) throw expectedFailure
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(message = cleanErrorMessage(expectedFailure, str(StringKey.MsgReportFailed))) }
                    onComplete?.invoke(false)
                }
            }
        }
    }

    fun reportUser(
        userId: Long,
        problemType: String?,
        message: String?,
        onComplete: ((Boolean) -> Unit)? = null,
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                repository.reportUser(userId, problemType, message)
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(message = str(StringKey.MsgReportSubmitted)) }
                    onComplete?.invoke(true)
                }
            } catch (expectedFailure: Exception) {
                if (isCancellation(expectedFailure)) throw expectedFailure
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(message = cleanErrorMessage(expectedFailure, str(StringKey.MsgReportFailed))) }
                    onComplete?.invoke(false)
                }
            }
        }
    }
}
