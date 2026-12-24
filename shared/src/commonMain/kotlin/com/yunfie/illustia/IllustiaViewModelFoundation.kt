package com.yunfie.illustia

import com.yunfie.illustia.UserProfileCache
import com.yunfie.illustia.data.IllustiaRepositoryApi
import com.yunfie.illustia.data.PixivApiException
import com.yunfie.illustia.data.isPixivRateLimited
import com.yunfie.illustia.data.proxyPixivImageUrl
import com.yunfie.illustia.feed.observe
import com.yunfie.illustia.models.HomeFeedKind
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.SearchBookmarkFilter
import com.yunfie.illustia.models.SearchDuration
import com.yunfie.illustia.models.SearchSort
import com.yunfie.illustia.models.SearchTarget
import com.yunfie.illustia.models.StoredAccount
import com.yunfie.illustia.models.UserPreview
import com.yunfie.illustia.models.UserProfile
import com.yunfie.illustia.nativebridge.NativeIntentEvent
import com.yunfie.illustia.platform.AppIconSwitcher
import com.yunfie.illustia.platform.AppInfo
import com.yunfie.illustia.platform.AppLogger
import com.yunfie.illustia.platform.AppPaths
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.platform.AppUpdateEvent
import com.yunfie.illustia.platform.AtomicCounter
import com.yunfie.illustia.platform.BackgroundWork
import com.yunfie.illustia.platform.Connectivity
import com.yunfie.illustia.platform.DeviceProfile
import com.yunfie.illustia.platform.DocumentIo
import com.yunfie.illustia.platform.DownloadService
import com.yunfie.illustia.platform.FileSystem
import com.yunfie.illustia.platform.GallerySaver
import com.yunfie.illustia.platform.ImageCache
import com.yunfie.illustia.platform.IoFailure
import com.yunfie.illustia.platform.MainThreadChecker
import com.yunfie.illustia.platform.MediaEncoder
import com.yunfie.illustia.platform.MonotonicClock
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.StringProvider
import com.yunfie.illustia.platform.Telemetry
import com.yunfie.illustia.platform.TelemetryControl
import com.yunfie.illustia.platform.TimeoutFailure
import com.yunfie.illustia.platform.ViewModelDepsApi
import com.yunfie.illustia.platform.randomUrlSafeString
import com.yunfie.illustia.platform.sha256Base64Url
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.SettingsFacade
import com.yunfie.illustia.ui.app.DetailEntrySnapshot
import com.yunfie.illustia.ui.app.SearchEntrySnapshot
import com.yunfie.illustia.ui.screens.account.AccountActions
import com.yunfie.illustia.ui.screens.account.LoginActions
import com.yunfie.illustia.ui.screens.bookmark.BookmarkSettingsActions
import com.yunfie.illustia.ui.screens.bookmark.BookmarkTabsActions
import com.yunfie.illustia.ui.screens.calculator.CalculatorActions
import com.yunfie.illustia.ui.screens.discord.DiscordActions
import com.yunfie.illustia.ui.screens.favorites.FavoriteTagsActions
import com.yunfie.illustia.ui.screens.history.ViewHistoryActions
import com.yunfie.illustia.ui.screens.library.LibraryActions
import com.yunfie.illustia.ui.screens.mute.MuteActions
import com.yunfie.illustia.ui.screens.network.InternalProxyActions
import com.yunfie.illustia.ui.screens.network.NetworkActions
import com.yunfie.illustia.ui.screens.novel.NovelListActions
import com.yunfie.illustia.ui.screens.novel.reader.NovelReaderActions
import com.yunfie.illustia.ui.screens.offline.OfflineLibraryActions
import com.yunfie.illustia.ui.screens.privacy.PrivacyModeActions
import com.yunfie.illustia.ui.screens.profile.ProfileEditActions
import com.yunfie.illustia.ui.screens.ranking.RankingActions
import com.yunfie.illustia.ui.screens.relatedusers.RelatedUsersActions
import com.yunfie.illustia.ui.screens.search.SearchBrowseActions
import com.yunfie.illustia.ui.screens.search.SearchOptionsActions
import com.yunfie.illustia.ui.screens.settings.CardCustomizationActions
import com.yunfie.illustia.ui.screens.settings.SettingsActions
import com.yunfie.illustia.ui.scroll.ScrollPositionProbe
import com.yunfie.illustia.updater.AppReleaseInfo
import com.yunfie.illustia.updater.AppUpdateService
import com.yunfie.illustia.updater.UpdateCheckState
import com.yunfie.illustia.updater.UpdateInstallMethod
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

private const val MIN_SMART_CACHE_PREFETCH = 4
private const val MAX_SMART_CACHE_PREFETCH = 16
private const val FEED_SEEN_STATE_UPDATE_DELAY_MS = 1500L
private const val SMART_CACHE_WARM_DELAY_MS = 2000L
private const val HTTP_BAD_REQUEST = 400
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404
private val HTTP_SERVER_ERROR_RANGE = 500..599
private const val HEX_DIGITS = "0123456789ABCDEF"

private data class SettingsPersistenceRequest(
    val settings: AppSettings,
    val baseSettings: AppSettings? = null,
    val notifyLiveWallpaper: Boolean,
)

private fun AppSettings.hasLiveWallpaperChangesComparedTo(other: AppSettings): Boolean =
    liveWallpaperSource != other.liveWallpaperSource ||
        liveWallpaperSourceFolder != other.liveWallpaperSourceFolder ||
        liveWallpaperChangeMode != other.liveWallpaperChangeMode ||
        liveWallpaperIntervalMinutes != other.liveWallpaperIntervalMinutes ||
        liveWallpaperOrder != other.liveWallpaperOrder ||
        liveWallpaperScaleMode != other.liveWallpaperScaleMode ||
        liveWallpaperBackground != other.liveWallpaperBackground ||
        liveWallpaperCrossfade != other.liveWallpaperCrossfade ||
        liveWallpaperExcludeSensitive != other.liveWallpaperExcludeSensitive

internal fun AppSettings.withHydratedRoomCollections(full: AppSettings): AppSettings =
    copy(
        refreshToken =
            if (full.isLoggedIn) {
                full.refreshToken
            } else {
                refreshToken
            },
        discordToken = if (full.discordToken.isNotBlank()) full.discordToken else discordToken,
        searchHistory = full.searchHistory,
        favoriteTags = full.favoriteTags,
        viewHistory = full.viewHistory,
        accounts = if (full.accounts.isNotEmpty()) full.accounts else accounts,
        mutedIllusts = if (full.mutedIllusts.isNotEmpty()) full.mutedIllusts else mutedIllusts,
        mutedUsers = if (full.mutedUsers.isNotEmpty()) full.mutedUsers else mutedUsers,
        mutedTags = if (full.mutedTags.isNotEmpty()) full.mutedTags else mutedTags,
        mutedTagPatterns = if (full.mutedTagPatterns.isNotEmpty()) full.mutedTagPatterns else mutedTagPatterns,
        mutedTagCombos = if (full.mutedTagCombos.isNotEmpty()) full.mutedTagCombos else mutedTagCombos,
        seenFeedIllusts = if (full.seenFeedIllusts.isNotEmpty()) full.seenFeedIllusts else seenFeedIllusts,
    )

/** Shared state, lifecycle, persistence, and cross-feature helpers for ViewModel modules. */
@Suppress("LargeClass", "TooManyFunctions")
abstract class IllustiaViewModelFoundation(
    protected val deps: ViewModelDepsApi,
    protected val strings: StringProvider = deps.strings,
) : PlatformViewModel(),
    CalculatorActions,
    SettingsActions,
    LibraryActions,
    AccountActions,
    NetworkActions,
    ProfileEditActions,
    BookmarkSettingsActions,
    MuteActions,
    InternalProxyActions,
    CardCustomizationActions,
    PrivacyModeActions,
    LoginActions,
    SearchOptionsActions,
    RankingActions,
    ViewHistoryActions,
    FavoriteTagsActions,
    SearchBrowseActions,
    RelatedUsersActions,
    OfflineLibraryActions,
    BookmarkTabsActions,
    NovelListActions,
    NovelReaderActions,
    DiscordActions {
    /**
     * ViewModel の生存期間に紐づくコルーチンスコープ。生成側（ファクトリ）が渡す。
     * 各モジュールの 70 箇所ある `viewModelScope.launch { }` はこのプロパティを指す。
     */
    protected val viewModelScope: CoroutineScope = deps.scope

    protected val logger: AppLogger get() = deps.logger
    protected val clock: MonotonicClock get() = deps.clock
    protected val mainThread: MainThreadChecker get() = deps.mainThread
    protected val connectivity: Connectivity get() = deps.connectivity
    protected val appPaths: AppPaths get() = deps.appPaths
    protected val appInfo: AppInfo get() = deps.appInfo
    protected val backgroundWork: BackgroundWork get() = deps.backgroundWork
    protected val imageCache: ImageCache get() = deps.imageCache
    protected val documentIo: DocumentIo get() = deps.documentIo
    protected val fileSystem: FileSystem get() = deps.fileSystem
    protected val deviceProfile: DeviceProfile get() = deps.deviceProfile
    protected val telemetry: Telemetry get() = deps.telemetry
    protected val appServices: AppServices get() = deps.appServices
    protected val appIconSwitcher: AppIconSwitcher get() = deps.appIconSwitcher
    protected val downloadService: DownloadService get() = deps.downloadService
    protected val mediaEncoder: MediaEncoder get() = deps.mediaEncoder
    protected val telemetryControl: TelemetryControl get() = deps.telemetryControl
    protected val settingsStore: SettingsFacade get() = deps.settings

    protected val repository: IllustiaRepositoryApi get() = deps.repository

    /**
     * UI 層（画面が内部でストアを組み立てる箇所）向けのリポジトリ公開口。
     * ViewModel の本体は [IllustiaRepositoryApi] しか見ないため、具体型が要る UI だけが使う。
     */
    val repositoryForUi: IllustiaRepositoryApi get() = deps.repository

    protected val imageStore: GallerySaver get() = deps.imageStore
    protected val downloadMutex = Mutex()

    // Wakeup for queued downloads: releasing a slot sends one permit and a parked
    // acquireDownloadSlot() receives it, so waiters suspend instead of spinning on yield().
    // BUFFERED (not CONFLATED) so simultaneous releases wake distinct waiters.
    protected val downloadSlotReleased = Channel<Unit>(Channel.BUFFERED)
    protected var searchJob: Job? = null
    protected var detailExtrasJob: Job? = null

    /** コメントシート等が作品詳細の上に重なっている間は詳細の追加取得を行わない。 */
    protected var detailExtrasPaused: Boolean = false

    /** pause 中に開かれた作品。再開時にこの作品から取得をやり直す。 */
    protected var pendingDetailExtrasIllust: Illust? = null
    protected var loadingJob: Job? = null
    internal val userProfileRequests = UserProfileRequests(viewModelScope)
    internal val userProfileCache = UserProfileCache()

    internal fun isCurrentProfileRequest(session: UserProfileRequests.Session): Boolean =
        userProfileRequests.isCurrent(session) &&
            _uiState.value.selectedUserId == session.userId &&
            _uiState.value.settings.refreshToken == session.accountKey &&
            !_uiState.value.userPageDismissed

    protected var closeUserPageJob: Job? = null
    protected var privacyUnlockJob: Job? = null
    protected var autoLockJob: Job? = null
    protected var appLockRecoveryLogin = false
    protected var recommendedTagsJob: Job? = null
    protected var recommendedTagsExpiryJob: Job? = null
    protected var savedLibraryJob: Job? = null
    internal var profileReturnDetail: DetailSnapshot? = null
    internal var searchSnapshot: SearchSnapshot? = null

    /** 検索語ごとの結果アーカイブ（プロセス内）。戻ったときに結果を復元するために使う。 */
    internal val searchHistory: MutableMap<String, SearchSnapshot> = mutableMapOf()
    internal var userPageSnapshot: UserPageSnapshot? = null
    protected var pendingNativeIntentEvent: NativeIntentEvent? = null
    private val settingsUpdateLock = SynchronizedObject()
    private val settingsPersistenceRequests = Channel<SettingsPersistenceRequest>(Channel.UNLIMITED)

    /** ショートフィード推薦の長期プロファイル（専用ストアに永続化）。 */
    protected val feedProfileStore: com.yunfie.illustia.feed.FeedProfileStore by lazy {
        com.yunfie.illustia.feed
            .FeedProfileStore(fileSystem, "${appPaths.cacheDir()}/feed-profile") {
                com.yunfie.illustia.platform
                    .currentTimeMillis()
            }
    }

    @Volatile
    protected var feedProfile: com.yunfie.illustia.feed.FeedProfile? = null

    /** ショートフィードのセッション文脈（プロセス内のみ）。 */
    protected val feedSession =
        com.yunfie.illustia.feed
            .FeedSessionState()

    protected companion object {
        val RECOMMENDED_TAG_CACHE_TTL_MILLIS = 30L * 60L * 1000L
        const val STARTUP_VERSION_WORK_DELAY_MS = 500L
        const val MAX_SEEN_FEED_ILLUSTS = 2_000
        const val MAX_CACHED_GRID_STATES = 16
    }

    /**
     * ホームフィードのスクロール位置。UI が設置する。
     * ViewModel は「先頭から離れているか」だけを見たいので、Compose の状態型ではなく
     * この小さな関数インターフェースを介して参照する。
     */
    var homeScrollProbe: ScrollPositionProbe = ScrollPositionProbe.Never
    val detailSnapshots = androidx.compose.runtime.mutableStateMapOf<Long, DetailEntrySnapshot>()
    val searchSnapshots = androidx.compose.runtime.mutableStateMapOf<String, SearchEntrySnapshot>()
    val selectedWatchlistSeriesIds = androidx.compose.runtime.mutableStateListOf<Long>()

    abstract fun loadInitialHomeIfNeeded()

    fun clearDetailSnapshots() {
        userProfileRequests.close()
        userProfileCache.clear()
        detailSnapshots.clear()
        searchSnapshots.clear()
        clearScrollStates()
    }

    fun clearScrollStates() {
        illustDetailPagerPages.clear()
        illustDetailRelatedSectionsReady.clear()
    }

    protected val illustDetailPagerPages: MutableMap<Long, Int> = mutableMapOf()
    protected val illustDetailRelatedSectionsReady: MutableSet<Long> = mutableSetOf()
    internal val appStateStore = AppStateStore()
    internal val _uiState: AppStateStore = appStateStore
    val uiState: StateFlow<IllustiaUiState> = appStateStore.state

    override val rankingIllustiaState: StateFlow<IllustiaUiState> get() = uiState

    override val relatedUsersIllustiaState: StateFlow<IllustiaUiState> get() = uiState

    val searchState: StateFlow<SearchUiState> =
        uiState
            .map { it.searchUiState }
            .distinctUntilChanged()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = uiState.value.searchUiState,
            )

    val rankingState: StateFlow<RankingUiState> =
        uiState
            .map { it.rankingUiState }
            .distinctUntilChanged()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = uiState.value.rankingUiState,
            )

    @Suppress("VariableNaming")
    internal val _calculatorState = MutableStateFlow(CalculatorUiState())
    override val calculatorState: StateFlow<CalculatorUiState> = _calculatorState.asStateFlow()
    protected val deferredStartupDataStarted = AtomicCounter(0)

    protected fun str(key: StringKey): String = strings.get(key)

    protected fun str(
        key: StringKey,
        vararg args: Any,
    ): String = strings.get(key, *args)

    protected val _navigationRequests = MutableSharedFlow<IllustiaNavigationRequest>(extraBufferCapacity = 16)
    val navigationRequests: SharedFlow<IllustiaNavigationRequest> = _navigationRequests

    @Suppress("VariableNaming")
    protected val _detailNavigationRequests = Channel<Long>(Channel.BUFFERED)
    val detailNavigationRequests = _detailNavigationRequests.receiveAsFlow()

    /**
     * Synchronous navigation hook installed by the UI. Taps go through this so the route is
     * pushed in the same callback instead of after a state round-trip and a recomposition,
     * which made the detail page appear late. Off the main thread it falls back to the channel.
     */
    var detailNavigator: ((Long) -> Unit)? = null

    protected fun requestDetailNavigation(illustId: Long) {
        val navigator = detailNavigator
        if (navigator != null && mainThread.isMainThread()) {
            navigator(illustId)
        } else {
            _detailNavigationRequests.trySend(illustId)
        }
    }

    /**
     * Synchronous navigation hook installed by the UI for the fullscreen viewer. Pushing from a
     * state-round-trip [kotlinx.coroutines.flow.Flow] made NavDisplay compose the viewer after the
     * back stack had already settled, so its slide transition was skipped. Pushing in the tap
     * callback keeps the entry within the same animation frame, matching the detail page.
     */
    var imageViewerNavigator: (() -> Unit)? = null

    @Suppress("VariableNaming")
    protected val _imageViewerNavigationRequests = Channel<Unit>(Channel.BUFFERED)
    val imageViewerNavigationRequests = _imageViewerNavigationRequests.receiveAsFlow()

    protected fun requestImageViewerNavigation() {
        val navigator = imageViewerNavigator
        if (navigator != null && mainThread.isMainThread()) {
            navigator()
        } else {
            _imageViewerNavigationRequests.trySend(Unit)
        }
    }

    fun currentSelectedIllust(): Illust? = _uiState.value.selectedIllust

    @Suppress("VariableNaming")
    protected val _userNavigationRequests = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    val userNavigationRequests: SharedFlow<Long> = _userNavigationRequests
    val appUpdaterRepository: AppUpdateService get() = deps.appUpdateService

    @Suppress("VariableNaming")
    protected val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    @Suppress("VariableNaming")
    protected val _activeDownloads = MutableStateFlow(0)
    val activeDownloadsState: StateFlow<Int> = _activeDownloads.asStateFlow()
    val settingsState: StateFlow<AppSettings> =
        _uiState
            .map { it.settings }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _uiState.value.settings)
    val appLockedState: StateFlow<Boolean> =
        _uiState
            .map { it.appLocked }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _uiState.value.appLocked)
    val messageState: StateFlow<String?> =
        _uiState
            .map { it.message }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _uiState.value.message)
    val centeredErrorState: StateFlow<String?> =
        _uiState
            .map { it.centeredError }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _uiState.value.centeredError)

    init {
        viewModelScope.launch(Dispatchers.Default) {
            persistSettingsUpdates()
        }
        viewModelScope.launch(Dispatchers.Default) {
            val startupSettings = repository.readStartupSettings()
            val normalizedStartupSettings =
                if (startupSettings.useDynamicColor && !deviceProfile.supportsDynamicColor) {
                    startupSettings.copy(useDynamicColor = false)
                } else {
                    startupSettings
                }
            val shouldLock = normalizedStartupSettings.appLockEnabled && settingsStore.hasPinSet()
            _uiState.update {
                it.withSettings(normalizedStartupSettings).copy(
                    settingsLoaded = true,
                    appLocked = shouldLock,
                    privacyLocked = normalizedStartupSettings.privacyModeEnabled,
                    showLockRecoveryDialog = normalizedStartupSettings.appLockFailCount >= 12,
                )
            }
            if (!shouldLock && !normalizedStartupSettings.privacyModeEnabled && normalizedStartupSettings.refreshToken.isNotBlank()) {
                prefetchHomeFeedOnStartup(_uiState.value.homeKind)
            }
            resumePendingNativeIntentIfReady()
            // Nonessential package/version work must not gate the first frame or feed request.
            viewModelScope.launch(Dispatchers.Default) {
                kotlinx.coroutines.delay(STARTUP_VERSION_WORK_DELAY_MS)
                val currentVersionCode =
                    appInfo.versionCode() ?: 133
                val lastSeenVersionCode = normalizedStartupSettings.lastSeenAppVersionCode
                val isUpdated = lastSeenVersionCode in 1 until currentVersionCode
                if (isUpdated) {
                    appUpdaterRepository.cleanUpdateApks()
                }
                val postUpdateMsg =
                    if (isUpdated) {
                        val currentVersionName = appUpdaterRepository.getCurrentVersionName()
                        str(StringKey.PostUpdateNotice, currentVersionName)
                    } else {
                        null
                    }

                if (postUpdateMsg != null) _uiState.update { it.copy(message = it.message ?: postUpdateMsg) }
                if (lastSeenVersionCode != currentVersionCode) {
                    updateSettings { it.copy(lastSeenAppVersionCode = currentVersionCode) }
                }
            }
        }
    }

    private fun canApplyDownloadProgress(state: UpdateCheckState): Boolean =
        state !is UpdateCheckState.ReadyToInstall && state !is UpdateCheckState.Installing

    protected fun observeAppUpdateDownloadWorkerProgress() {
        viewModelScope.launch {
            backgroundWork.appUpdateProgress().collect { event ->
                when (event) {
                    is AppUpdateEvent.Progress -> {
                        if (canApplyDownloadProgress(_updateCheckState.value)) {
                            _updateCheckState.value =
                                UpdateCheckState.Downloading(
                                    progress = event.progress,
                                    downloadedBytes = event.downloadedBytes,
                                    totalBytes = event.totalBytes,
                                )
                        }
                    }

                    is AppUpdateEvent.Completed -> {
                        _updateCheckState.value =
                            UpdateCheckState.ReadyToInstall(
                                apkPath = event.apkPath,
                                release = event.release,
                            )
                    }

                    is AppUpdateEvent.Failed -> {
                        if (canApplyDownloadProgress(_updateCheckState.value)) {
                            _updateCheckState.value = UpdateCheckState.Error(event.error, event.release)
                            _uiState.update { it.copy(message = str(StringKey.UpdateDownloadFailed)) }
                        }
                    }

                    null -> {
                        if (_updateCheckState.value is UpdateCheckState.Downloading) {
                            _updateCheckState.value = UpdateCheckState.Idle
                        }
                    }
                }
            }
        }
    }

    /** Hooks implemented by feature modules that participate in startup/session flows. */
    protected abstract fun prefetchHomeFeedOnStartup(kind: HomeFeedKind)

    protected abstract fun resumePendingNativeIntentIfReady()

    abstract fun logout()

    abstract fun saveCurrentAccount()

    abstract fun openAccountSwitcher()

    protected suspend fun loadHomeInternal(
        kind: HomeFeedKind,
        forceRefresh: Boolean = false,
        deferIncomingIfScrolled: Boolean = false,
    ) {
        telemetry.traceAsync("feed.home.load", "feed.home") {
            val generation = repository.accountGeneration
            val page = repository.loadHome(kind, forceRefresh = forceRefresh)
            val currentSettings = _uiState.value.settings
            val settings =
                if (!currentSettings.isLoggedIn) {
                    repository.readFeedSettings()
                } else {
                    currentSettings
                }
            val items =
                withContext(Dispatchers.Default) {
                    page.items.visibleWithSettings(settings).preferUnseenFeedItems(settings)
                }
            _uiState.update {
                if (repository.accountGeneration != generation || it.homeKind != kind) return@update it
                if (it.appLocked || it.privacyLocked) return@update it
                val visibleItems = items.visibleWithSettings(it.settings)
                val shouldDeferIncoming =
                    deferIncomingIfScrolled &&
                        it.homeItems.isNotEmpty() &&
                        homeScrollProbe.isScrolledAwayFromStart()
                if (shouldDeferIncoming) {
                    val pendingItems = newHomeItemsToStage(visibleItems, it.homeItems, it.pendingHomeItems)
                    if (pendingItems.isEmpty()) {
                        return@update it.copy(homeNextUrl = page.nextUrl)
                    }
                    return@update it.copy(
                        sessionReady = true,
                        pendingHomeItems = pendingItems,
                        pendingHomeNextUrl = page.nextUrl,
                    )
                }
                val nextHomeItems = if (it.homeItems == visibleItems) it.homeItems else visibleItems
                it.copy(
                    sessionReady = true,
                    homeItems = nextHomeItems,
                    homeNextUrl = page.nextUrl,
                    pendingHomeItems = emptyList(),
                    pendingHomeNextUrl = null,
                )
            }
            if (repository.accountGeneration == generation) rememberFeedItems(items)
        }
    }

    protected suspend fun List<Illust>.preferUnseenFeedItems(settings: AppSettings): List<Illust> {
        val seen = settings.seenFeedIllusts.toHashSet()
        return if (seen.isEmpty()) this else sortedBy { it.id in seen }
    }

    /** 長期プロファイルを読み込む（未ロードならディスクから、無ければ空から作る）。 */
    protected fun ensureFeedProfile(): com.yunfie.illustia.feed.FeedProfile =
        synchronized(settingsUpdateLock) {
            feedProfile?.let { return it }
            val now =
                com.yunfie.illustia.platform
                    .currentTimeMillis()
            val loaded =
                feedProfileStore.read() ?: com.yunfie.illustia.feed.FeedProfile
                    .empty(now)
            feedProfile = loaded
            loaded
        }

    /**
     * 1 作品ぶんの嗜好観測を長期プロファイルへ畳み込み、永続化を予約する。
     * [dwellMs] と [swipeSpeed] はセッション状態にも反映する。
     */
    protected fun observeFeedSignal(
        illust: Illust?,
        dwellMs: Long,
        swipeSpeed: Double,
        bookmarked: Boolean,
    ) {
        val now =
            com.yunfie.illustia.platform
                .currentTimeMillis()
        val skipped = illust != null && !bookmarked && dwellMs < com.yunfie.illustia.feed.FeedSessionState.SKIP_DWELL_MS
        feedSession.recordView(illust, dwellMs, swipeSpeed, bookmarked)
        if (illust != null) {
            synchronized(settingsUpdateLock) {
                val current = ensureFeedProfile()
                feedProfile = current.observe(illust, now, dwellMs, bookmarked = bookmarked, skipped = skipped)
            }
            viewModelScope.launch(Dispatchers.Default) {
                runCatching { feedProfileStore.write(ensureFeedProfile()) }
            }
        }
    }

    /** ランカー向けに、現在の長期プロファイル＋セッション文脈を束ねる。 */
    protected fun feedTasteSignals(): com.yunfie.illustia.feed.FeedTasteSignals {
        val now =
            com.yunfie.illustia.platform
                .currentTimeMillis()
        return com.yunfie.illustia.feed.FeedTasteSignals(
            profile = ensureFeedProfile(),
            session = feedSession,
            timeBucket =
                com.yunfie.illustia.feed
                    .timeBucketIndex(now),
        )
    }

    protected fun queueSettingsPersistence(
        next: AppSettings,
        previous: AppSettings,
    ) {
        if (next != previous) {
            settingsPersistenceRequests.trySend(
                SettingsPersistenceRequest(
                    settings = next,
                    baseSettings = previous,
                    notifyLiveWallpaper = false,
                ),
            )
        }
    }

    protected fun rememberFeedItems(items: List<Illust>) {
        if (items.isEmpty()) return
        warmSmartCache(items)
        val shownIds = items.map { it.id }
        synchronized(settingsUpdateLock) {
            val previous = _uiState.value.settings
            val merged = LinkedHashSet<Long>(shownIds.size + previous.seenFeedIllusts.size)
            merged.addAll(shownIds)
            merged.addAll(previous.seenFeedIllusts)
            val maxLimit =
                if (deviceProfile.isLowRamDevice) {
                    600
                } else {
                    MAX_SEEN_FEED_ILLUSTS
                }
            val nextSeen = merged.take(maxLimit)
            if (nextSeen != previous.seenFeedIllusts) {
                val next = previous.copy(seenFeedIllusts = nextSeen)
                queueSettingsPersistence(next, previous)
                viewModelScope.launch(Dispatchers.Default) {
                    delay(FEED_SEEN_STATE_UPDATE_DELAY_MS)
                    _uiState.update { state ->
                        if (state.settings.seenFeedIllusts != nextSeen) {
                            state.copy(settings = state.settings.copy(seenFeedIllusts = nextSeen))
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    protected fun warmSmartCache(items: List<Illust>) {
        val settings = _uiState.value.settings
        if (!settings.smartCacheEnabled) return
        if (settings.smartCacheWifiOnly) {
            if (!connectivity.isWifiConnected()) return
        }
        val proxyBaseUrl = settings.pixivImageProxyBaseUrl
        viewModelScope.launch(Dispatchers.Default) {
            delay(SMART_CACHE_WARM_DELAY_MS)
            items
                .asSequence()
                .take(settings.smartCacheItemCount.coerceIn(MIN_SMART_CACHE_PREFETCH, MAX_SMART_CACHE_PREFETCH))
                .map { illust ->
                    illust.mediumImagePages.firstOrNull() ?: illust.mediumImageUrl.ifBlank { illust.imageUrl }
                }.filter(String::isNotBlank)
                .distinct()
                .forEach { url ->
                    imageCache.prefetch(proxyPixivImageUrl(url, proxyBaseUrl))
                }
        }
    }

    protected fun AppSettings.resolveLoggedInAccount(): UserProfile? {
        val stored =
            accounts
                .getOrNull(activeAccountIndex)
                ?.takeIf { it.refreshToken == refreshToken }
                ?: accounts.firstOrNull { it.refreshToken == refreshToken }
        return stored?.toUserProfile()
    }

    protected fun StoredAccount.toUserProfile(): UserProfile =
        UserProfile(
            id = userId,
            name = name,
            account = account,
            profileImageUrl = profileImageUrl,
            backgroundImageUrl = null,
            comment = "",
            isFollowed = false,
        )

    protected suspend fun applyLoggedInSession(
        sessionReady: Boolean,
        message: String? = null,
    ) {
        val nextSettings = repository.readSettings()
        _uiState.update {
            it.copy(
                settings = nextSettings,
                sessionReady = sessionReady,
                webLoginRequest = null,
                currentAccount = it.currentAccount ?: nextSettings.resolveLoggedInAccount(),
                message = message,
            )
        }
        resumePendingNativeIntentIfReady()
        viewModelScope.launch(Dispatchers.Default) {
            refreshCurrentAccountProfile(nextSettings)
        }
        refreshRankingWidget()
    }

    protected suspend fun refreshRankingWidget() {
        runCatching {
            appServices.refreshRankingWidget()
        }
    }

    protected suspend fun refreshCurrentAccountProfile(settings: AppSettings) {
        if (settings.refreshToken.isBlank()) {
            _uiState.update { current ->
                current.copy(currentAccount = current.currentAccount ?: settings.resolveLoggedInAccount())
            }
            return
        }
        val userId =
            settings.bookmarkUserId
                ?: runCatching { repository.currentUserProfile().userId }.getOrNull()
        if (userId == null) {
            _uiState.update { current ->
                current.copy(currentAccount = current.currentAccount ?: settings.resolveLoggedInAccount())
            }
            return
        }
        // bookmarkUserId が未確定（iOS で persistAuth 前にログインした旧データ等）なら、
        // ここで確定させてブックマーク・タグ・アバターを解放する。
        if (settings.bookmarkUserId == null) {
            updateSettings { it.copy(bookmarkUserId = userId) }
        }
        runCatching { repository.userDetail(userId) }
            .onSuccess { profile ->
                val activeSettings = _uiState.value.settings
                if (activeSettings.refreshToken != settings.refreshToken || activeSettings.bookmarkUserId != userId) {
                    return@onSuccess
                }
                _uiState.update { it.copy(currentAccount = profile) }
                saveCurrentAccount()
            }.onFailure { expectedFailure ->
                if (isCancellation(expectedFailure)) throw expectedFailure
                _uiState.update { current ->
                    current.copy(currentAccount = current.currentAccount ?: settings.resolveLoggedInAccount())
                }
            }
    }

    protected fun updateSettings(block: (AppSettings) -> AppSettings) {
        synchronized(settingsUpdateLock) {
            val previous = _uiState.value.settings
            val next = block(previous)
            if (next == previous) return
            val filtersUnchanged = previous.filtersMatch(next)
            _uiState.update { state ->
                if (filtersUnchanged) state.copy(settings = next) else state.withSettings(next)
            }
            settingsPersistenceRequests.trySend(
                SettingsPersistenceRequest(
                    settings = next,
                    baseSettings = previous,
                    notifyLiveWallpaper = previous.hasLiveWallpaperChangesComparedTo(next),
                ),
            )
        }
    }

    protected suspend fun persistSettingsUpdates() {
        val debounceMs = deviceProfile.dataStoreDebounceMs
        // onCleared() が settingsPersistenceRequests を close() すると、待機中の receive() は
        // ClosedReceiveChannelException("Channel was closed") を投げる。これはスコープ破棄時の
        // 正常終了シグナルなので、ループを抜けて静かに終わらせる（未捕捉のままクラッシュさせない）。
        while (true) {
            val first =
                try {
                    settingsPersistenceRequests.receive()
                } catch (_: ClosedReceiveChannelException) {
                    return
                }
            var request = first
            val baseSettings = request.baseSettings
            var notifyLiveWallpaper = request.notifyLiveWallpaper

            while (true) {
                val next =
                    try {
                        kotlinx.coroutines.withTimeoutOrNull<SettingsPersistenceRequest>(debounceMs) {
                            settingsPersistenceRequests.receive()
                        }
                    } catch (_: ClosedReceiveChannelException) {
                        null
                    } ?: break
                notifyLiveWallpaper = notifyLiveWallpaper || next.notifyLiveWallpaper
                request = next
            }

            try {
                repository.saveSettings(request.settings, baseSettings)
                appServices.reconcileAccounts(request.settings.accounts)
                if (notifyLiveWallpaper) {
                    appServices.notifyLiveWallpaperSettingsChanged()
                }
            } catch (expectedFailure: Exception) {
                val error = expectedFailure
                if (isCancellation(error)) throw error
                _uiState.update { it.copy(message = cleanErrorMessage(error)) }
            }
        }
    }

    protected fun runLoading(block: suspend () -> Unit): Job {
        loadingJob?.cancel()
        val job =
            viewModelScope.launch(Dispatchers.Default) {
                _uiState.update { it.copy(loadState = LoadState.Loading, message = null) }
                try {
                    block()
                    _uiState.update { it.copy(loadState = LoadState.Loaded) }
                } catch (expectedFailure: Exception) {
                    val error = expectedFailure
                    if (isCancellation(error)) {
                        throw error
                    }
                    if (handleAuthExpired(error)) return@launch
                    telemetry.recordException(error, tag = "viewmodel_run_loading")
                    _uiState.update {
                        it.copy(loadState = LoadState.Error(loadFailureMessage(it, error)))
                    }
                }
            }
        loadingJob = job
        job.invokeOnCompletion {
            if (loadingJob === job) loadingJob = null
            if (searchJob === job) searchJob = null
        }
        return job
    }

    protected fun findIllustById(illustId: Long): Illust? {
        val state = _uiState.value
        return state.selectedIllust?.takeIf { it.id == illustId }
            ?: state.homeItems.firstOrNull { it.id == illustId }
            ?: state.timelineItems.firstOrNull { it.id == illustId }
            ?: state.rankingItems.firstOrNull { it.id == illustId }
            ?: state.bookmarkItems.firstOrNull { it.id == illustId }
            ?: state.watchlistItems.firstOrNull { it.id == illustId }
            ?: state.searchItems.firstOrNull { it.id == illustId }
            ?: state.relatedIllusts.firstOrNull { it.id == illustId }
            ?: state.selectedUserIllusts.firstOrNull { it.id == illustId }
            ?: state.selectedUserBookmarks.firstOrNull { it.id == illustId }
    }

    override fun onCleared() {
        settingsPersistenceRequests.close()
        downloadSlotReleased.close()
        _detailNavigationRequests.close()
        _imageViewerNavigationRequests.close()
        searchJob?.cancel()
        detailExtrasJob?.cancel()
        loadingJob?.cancel()
        privacyUnlockJob?.cancel()
        autoLockJob?.cancel()
        closeUserPageJob?.cancel()
        savedLibraryJob?.cancel()
        userProfileRequests.close()
        recommendedTagsJob?.cancel()
        recommendedTagsExpiryJob?.cancel()
    }

    protected fun isCancellation(e: Throwable): Boolean = e.isCancellationFailure()

    protected fun cleanErrorMessage(
        e: Throwable,
        fallback: String = str(StringKey.ErrorGeneric),
    ): String {
        val message = e.message
        return when {
            message.isNullOrBlank() || message.contains("CancellationException") -> fallback

            e.isPixivRateLimited() -> str(StringKey.ErrorRateLimited)

            e.isTimeoutFailure() -> str(StringKey.ErrorTimeout)

            // Never surface raw API payloads such as "Pixiv API error 500: {...}". They are
            // meaningless to users, so map the status to a message that explains what happened.
            e.containsPixivApiFailure() -> apiFailureMessage(e, fallback)

            // Internal exception messages are JSON/log noise, not something to show a user.
            e.message?.isInternalNoiseMessage() == true -> fallback

            else -> message
        }
    }

    // Maps an HTTP status to something a user can act on, while still hiding the raw payload.
    private fun apiFailureMessage(
        e: Throwable,
        fallback: String,
    ): String =
        when (e.findPixivApiException()?.statusCode) {
            HTTP_BAD_REQUEST -> str(StringKey.ErrorBadRequest)
            HTTP_FORBIDDEN -> str(StringKey.ErrorForbidden)
            HTTP_NOT_FOUND -> str(StringKey.ErrorNotFound)
            in HTTP_SERVER_ERROR_RANGE -> str(StringKey.ErrorServerError)
            else -> fallback
        }

    private fun Throwable.isTimeoutFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is TimeoutFailure) return true
            current = current.cause
        }
        return false
    }

    // Catches raw exception strings and developer-facing text that must never reach the UI.
    private fun String.isInternalNoiseMessage(): Boolean =
        startsWith("com.yunfie.") ||
            startsWith("java.") ||
            startsWith("android.") ||
            contains("Exception") ||
            startsWith("{") ||
            startsWith("[")

    protected fun Throwable.containsPixivApiFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is PixivApiException) return true
            current = current.cause
        }
        return false
    }

    protected fun isOffline(): Boolean = connectivity.isOffline()

    protected fun loadFailureMessage(
        state: IllustiaUiState,
        error: Throwable,
        fallback: String = str(StringKey.ErrorGeneric),
    ): String {
        if (!error.isNetworkFailure()) {
            return cleanErrorMessage(error, fallback)
        }
        return if (state.hasCachedContent()) {
            str(StringKey.OfflineCacheDisplayed)
        } else {
            str(StringKey.OfflineNoCache)
        }
    }

    protected fun profileFailureMessage(
        error: Throwable,
        fallback: String = str(StringKey.ErrorLoadArtistFailed),
    ): String {
        if (error.isNetworkFailure()) {
            return fallback
        }
        return cleanErrorMessage(error, fallback)
    }

    protected fun Throwable.isNetworkFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is PixivApiException) return false
            if (current is IoFailure) return true
            current = current.cause
        }
        return false
    }

    protected fun IllustiaUiState.hasCachedContent(): Boolean =
        homeItems.isNotEmpty() ||
            novelItems.isNotEmpty() ||
            searchItems.isNotEmpty() ||
            searchNovelItems.isNotEmpty() ||
            userSearchItems.isNotEmpty() ||
            timelineItems.isNotEmpty() ||
            watchlistItems.isNotEmpty() ||
            rankingItems.isNotEmpty() ||
            bookmarkItems.isNotEmpty() ||
            selectedIllust != null ||
            selectedNovel != null ||
            selectedNovelText != null ||
            selectedUser != null ||
            selectedUserIllusts.isNotEmpty() ||
            selectedUserBookmarks.isNotEmpty() ||
            selectedRelatedUsers.isNotEmpty() ||
            relatedIllusts.isNotEmpty() ||
            followingUsers.isNotEmpty()

    internal fun snapshotSearchState(): SearchSnapshot = _uiState.value.toSearchSnapshot()

    internal fun snapshotUserPageState(): UserPageSnapshot = _uiState.value.toUserPageSnapshot()

    protected fun restoreUserPageSnapshot() {
        val snapshot = userPageSnapshot ?: return
        _uiState.update { it.restore(snapshot) }
    }

    protected suspend fun loadRecommendedTagImage(tag: String): String? {
        val settings = _uiState.value.settings
        return runCatching {
            repository
                .popularPreview(tag)
                .items
                .visibleWithSettings(settings)
                .randomOrNull()
                ?.squareImageUrl
                ?.takeIf { it.isNotBlank() }
                ?: repository
                    .search(
                        word = tag,
                        sort = SearchSort.PopularDesc,
                        target = SearchTarget.PartialTags,
                        duration = SearchDuration.All,
                        bookmarkFilter = SearchBookmarkFilter.None,
                        includeR18 = settings.allowR18,
                    ).items
                    .visibleWithSettings(settings)
                    .randomOrNull()
                    ?.squareImageUrl
                    ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    protected suspend fun handleAuthExpired(error: Throwable): Boolean {
        val apiError = error.findPixivApiException()
        if (apiError?.isAuthExpired() != true) return false
        repository.logout()
        val nextSettings = repository.readSettings()
        _uiState.update {
            it.copy(
                settings = nextSettings,
                sessionReady = false,
                showReloginRequiredDialog = true,
                loadState = LoadState.Idle,
                timelineLoadState = LoadState.Idle,
                followingUsersLoadState = LoadState.Idle,
                message = null,
            )
        }
        return true
    }

    protected fun Throwable.findPixivApiException(): PixivApiException? {
        var current: Throwable? = this
        while (current != null) {
            if (current is PixivApiException) return current
            current = current.cause
        }
        return null
    }

    protected fun PixivApiException.isAuthExpired(): Boolean {
        if (statusCode == 401) return true
        if (statusCode != 400) return false
        val message = apiMessage.lowercase()
        return message.contains("oauth") ||
            message.contains("token") ||
            message.contains("invalid_grant") ||
            message.contains("invalid refresh")
    }

    protected fun updateIllustEverywhere(updated: Illust) {
        viewModelScope.launch(Dispatchers.Default) {
            userProfileCache.updateIllust(updated)
            _uiState.update { it.withUpdatedIllust(updated) }
        }
    }

    protected fun captureProfileReturnDetail() {
        val current = _uiState.value.selectedIllust
        if (current == null) {
            if (!_uiState.value.showUserPage) {
                profileReturnDetail = null
            }
            return
        }
        if (_uiState.value.showUserPage && profileReturnDetail?.illust?.id == current.id) return
        profileReturnDetail =
            DetailSnapshot(
                illust = current,
                user = _uiState.value.selectedIllustUser,
                firstComment = _uiState.value.selectedIllustFirstComment,
                relatedIllusts = _uiState.value.relatedIllusts,
                relatedIllustsLoaded = _uiState.value.relatedIllustsLoaded,
            )
    }

    protected fun List<UserPreview>.appendUserPreviews(next: List<UserPreview>): List<UserPreview> {
        if (next.isEmpty()) return this
        val existing = asSequence().map { it.id }.toHashSet()
        return this + next.filter { existing.add(it.id) }
    }

    protected fun removeMutedFromVisibleLists() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(
                    homeItems = it.homeItems.visibleWith(it),
                    // 検索は設定に応じて除外 or マスク表示のため残す。
                    searchItems = it.searchItems.visibleInSearch(it.settings),
                    timelineItems = it.timelineItems.visibleWith(it),
                    watchlistItems = it.watchlistItems.visibleWith(it),
                    rankingItems = it.rankingItems.visibleWithMutedTagsVisible(it.settings),
                    // ブックマークはミュート作品を残し、カード側でマスク表示にする。
                    bookmarkItems = it.bookmarkItems,
                    relatedIllusts = it.relatedIllusts.visibleWith(it),
                    // プロフィール（作品・ブックマーク）もミュート作品を残しマスク表示にする。
                    selectedUserIllusts = it.selectedUserIllusts,
                    selectedUserBookmarks = it.selectedUserBookmarks,
                )
            }
        }
    }

    protected fun createPixivWebLoginRequest(): PixivWebLoginRequest {
        val verifier = randomUrlSafeString(32)
        val challenge = verifier.sha256Base64Url()
        val authorizationUrl =
            buildString {
                append("https://app-api.pixiv.net/web/v1/login")
                append("?code_challenge=")
                append(percentEncode(challenge))
                append("&code_challenge_method=S256")
                append("&client=pixiv-android")
            }
        return PixivWebLoginRequest(
            authorizationUrl = authorizationUrl,
            codeVerifier = verifier,
        )
    }

    private fun percentEncode(value: String): String =
        buildString {
            for (ch in value) {
                if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                    append(ch)
                } else {
                    for (byte in ch.toString().encodeToByteArray()) {
                        val unsigned = byte.toInt() and 0xFF
                        append('%')
                        append(HEX_DIGITS[unsigned shr 4])
                        append(HEX_DIGITS[unsigned and 0x0F])
                    }
                }
            }
        }

    fun checkForUpdates(silent: Boolean = false) {
        if (_updateCheckState.value is UpdateCheckState.Checking || _updateCheckState.value is UpdateCheckState.Downloading) return
        viewModelScope.launch(Dispatchers.Default) {
            _updateCheckState.value = UpdateCheckState.Checking
            val includePrerelease = _uiState.value.settings.includePrereleaseUpdates
            appUpdaterRepository
                .fetchLatestRelease(includePrerelease = includePrerelease)
                .onSuccess { release ->
                    if (release != null && appUpdaterRepository.isNewerVersion(release.versionName)) {
                        _updateCheckState.value = UpdateCheckState.UpdateAvailable(release)
                    } else {
                        _updateCheckState.value = UpdateCheckState.UpToDate(appUpdaterRepository.getCurrentVersionName())
                    }
                }.onFailure { error ->
                    _updateCheckState.value = UpdateCheckState.Error(error.message ?: "Failed to check for updates")
                    if (!silent) {
                        _uiState.update { it.copy(message = str(StringKey.UpdateCheckFailed)) }
                    }
                }
        }
    }

    fun downloadUpdate(release: AppReleaseInfo) {
        if (_updateCheckState.value is UpdateCheckState.Downloading) return
        _updateCheckState.value = UpdateCheckState.Downloading(0f, 0L, release.apkSize)
        backgroundWork.startAppUpdateDownload(release)
        _uiState.update { it.copy(message = str(StringKey.UpdateNotificationDownloadedDesc)) } // Using a placeholder for started download
    }

    fun installUpdate(apkPath: String) {
        viewModelScope.launch(Dispatchers.Default) {
            _updateCheckState.value = UpdateCheckState.Installing
            val method = UpdateInstallMethod.fromValue(_uiState.value.settings.updateInstallMethod)
            if (method == UpdateInstallMethod.SHIZUKU) {
                backgroundWork.cancelAppUpdateWork()
            }
            appUpdaterRepository
                .installApk(apkPath, method)
                .onSuccess {
                    if (method == UpdateInstallMethod.SHIZUKU) {
                        appUpdaterRepository.cleanUpdateApks()
                    }
                    _updateCheckState.value = UpdateCheckState.Idle
                }.onFailure { error ->
                    _updateCheckState.value = UpdateCheckState.Error(error.message ?: "Installation failed")
                    _uiState.update { it.copy(message = str(StringKey.UpdateInstallFailed, error.message.orEmpty())) }
                }
        }
    }

    fun updateUpdateInstallMethod(method: UpdateInstallMethod) {
        updateSettings { it.copy(updateInstallMethod = method.value) }
        if (method == UpdateInstallMethod.SHIZUKU) {
            appUpdaterRepository.requestShizukuPermission()
        }
    }

    fun updateClipboardAutoDetect(enabled: Boolean) {
        updateSettings { it.copy(autoDetectClipboard = enabled) }
    }

    fun updateAutoCheckUpdateOnStartup(enabled: Boolean) {
        updateSettings { it.copy(autoCheckUpdateOnStartup = enabled) }
    }

    fun updateIncludePrereleaseUpdates(enabled: Boolean) {
        updateSettings { it.copy(includePrereleaseUpdates = enabled) }
    }

    fun cancelDownloadUpdate() {
        appUpdaterRepository.cancelDownload()
        backgroundWork.cancelAppUpdateWork()
        _updateCheckState.value = UpdateCheckState.Idle
    }

    fun updateCheckUpdatesInBackground(enabled: Boolean) {
        updateSettings { it.copy(checkUpdatesInBackground = enabled) }
        if (enabled && (_uiState.value.settings.notifyNewVersion || _uiState.value.settings.autoDownloadUpdates)) {
            backgroundWork.schedulePeriodicUpdateCheck()
        } else {
            backgroundWork.cancelPeriodicUpdateCheck()
        }
    }

    fun updateNotifyNewVersion(enabled: Boolean) {
        updateSettings { it.copy(notifyNewVersion = enabled) }
        if (_uiState.value.settings.checkUpdatesInBackground && (enabled || _uiState.value.settings.autoDownloadUpdates)) {
            backgroundWork.schedulePeriodicUpdateCheck()
        } else {
            backgroundWork.cancelPeriodicUpdateCheck()
        }
    }

    fun updateAutoDownloadUpdates(enabled: Boolean) {
        updateSettings { it.copy(autoDownloadUpdates = enabled) }
        if (_uiState.value.settings.checkUpdatesInBackground && (enabled || _uiState.value.settings.notifyNewVersion)) {
            backgroundWork.schedulePeriodicUpdateCheck()
        } else {
            backgroundWork.cancelPeriodicUpdateCheck()
        }
    }

    fun updateAutoDownloadWifiOnly(enabled: Boolean) {
        updateSettings { it.copy(autoDownloadWifiOnly = enabled) }
    }
}
