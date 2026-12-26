@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yunfie.illustia

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.ComposeUIViewController
import androidx.navigation3.runtime.NavKey
import com.yunfie.illustia.data.RequestErrorStrings
import com.yunfie.illustia.data.proxyPixivImageUrl
import com.yunfie.illustia.platform.AppStrings
import com.yunfie.illustia.platform.ComposeStringProvider
import com.yunfie.illustia.platform.IncomingLink
import com.yunfie.illustia.platform.IosAppLogger
import com.yunfie.illustia.platform.IosImageCache
import com.yunfie.illustia.platform.LocalStringProvider
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.configureIosImageDiskCache
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.app_logo
import com.yunfie.illustia.settings.appThemeColorSchemeMode
import com.yunfie.illustia.settings.effectiveAppHapticMode
import com.yunfie.illustia.ui.app.AppRoute
import com.yunfie.illustia.ui.app.AppTab
import com.yunfie.illustia.ui.app.DetailEntrySnapshot
import com.yunfie.illustia.ui.app.IllustiaAppStateBundle
import com.yunfie.illustia.ui.app.LocalAppHostServices
import com.yunfie.illustia.ui.app.LocalAppIconPainter
import com.yunfie.illustia.ui.app.LocalTabUiState
import com.yunfie.illustia.ui.app.RootScaffold
import com.yunfie.illustia.ui.app.SearchEntrySnapshot
import com.yunfie.illustia.ui.app.TabUiState
import com.yunfie.illustia.ui.app.mainTabs
import com.yunfie.illustia.ui.app.startupTabFor
import com.yunfie.illustia.ui.app.visibleTabs
import com.yunfie.illustia.ui.components.AppHapticPerformer
import com.yunfie.illustia.ui.components.ArtworkCardPreferences
import com.yunfie.illustia.ui.components.AvatarImageRenderer
import com.yunfie.illustia.ui.components.BookmarkHeartButton
import com.yunfie.illustia.ui.components.IllustCardBookmarkButtonRenderer
import com.yunfie.illustia.ui.components.LocalAppHapticEffect
import com.yunfie.illustia.ui.components.LocalAppHapticMode
import com.yunfie.illustia.ui.components.LocalAppHapticPerformer
import com.yunfie.illustia.ui.components.LocalAppNavigationScrimColor
import com.yunfie.illustia.ui.components.LocalArtworkCardPreferences
import com.yunfie.illustia.ui.components.LocalAvatarImageRenderer
import com.yunfie.illustia.ui.components.LocalBackHandler
import com.yunfie.illustia.ui.components.LocalBottomSheetBackgroundColor
import com.yunfie.illustia.ui.components.LocalClipboardServices
import com.yunfie.illustia.ui.components.LocalDisplayWideColorGamut
import com.yunfie.illustia.ui.components.LocalGlassTopAppBarEnabled
import com.yunfie.illustia.ui.components.LocalHapticsSupported
import com.yunfie.illustia.ui.components.LocalHardwareBlurSupported
import com.yunfie.illustia.ui.components.LocalIllustCardBookmarkButtonRenderer
import com.yunfie.illustia.ui.components.LocalMiuixGlassEnabled
import com.yunfie.illustia.ui.components.LocalPixivImageProxyBaseUrl
import com.yunfie.illustia.ui.components.LocalPixivImageRenderer
import com.yunfie.illustia.ui.components.LocalPixivPrefetchRenderer
import com.yunfie.illustia.ui.components.LocalPreferLowDataImages
import com.yunfie.illustia.ui.components.LocalTextSharing
import com.yunfie.illustia.ui.components.LocalTransientBackHandler
import com.yunfie.illustia.ui.components.LocalUrlOpener
import com.yunfie.illustia.ui.components.PixivImageRenderer
import com.yunfie.illustia.ui.components.PixivPrefetchRenderer
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.getBytes
import platform.Foundation.writeToFile
import platform.UIKit.UIViewController
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.setUnhandledExceptionHook

/**
 * 起動段階のトレースをファイルへ追記する。
 *
 * シミュレータでの起動クラッシュは `NSLog` が unified log に残らず、console-pty にも出ない
 * ことがあり、原因の段階特定ができない。Documents 配下のファイルへ毎回 flush 付きで書き出す
 * ことで、プロセスが落ちても「どこまで進んだか」を確実に残す。CI ではこのファイルを
 * `simctl get_app_container` で取り出して artifact に含める。
 */
private fun traceStartup(stage: String) {
    IosAppLogger.warn("Startup", stage)
    runCatching {
        val list = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        val dir = (list.firstOrNull() as? NSString)?.toString() ?: return@runCatching
        val path = "$dir/startup-trace.log"
        val existing = readBytesFromFile(path) ?: ByteArray(0)
        val merged = existing + (stage + "\n").encodeToByteArray()
        merged.toNSData().writeToFile(path, atomically = true)
    }
}

/**
 * 起動境界の切り分け用プローブ。Swift から `MainViewController()` の直前に呼ぶ。
 *
 * これがファイルを残せば Kotlin 側のエントリは動いており、クラッシュは
 * `MainViewController()` 本体内。残らなければフレームワーク初期化の段階。
 */
fun startupProbe(): String {
    traceStartup("probe: kotlin entry reached")
    return "ok"
}

private fun readBytesFromFile(path: String): ByteArray? {
    val data: NSData = NSData.dataWithContentsOfFile(path) ?: return null
    val size = data.length.toInt()
    if (size == 0) return ByteArray(0)
    val out = ByteArray(size)
    out.usePinned { pinned -> data.getBytes(pinned.addressOf(0), length = data.length) }
    return out
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.convert())
    }
}

/**
 * iOS アプリのルート画面。
 *
 * ナビゲーション（`RootScaffold` / `AppNavHost`）は `composeApp` の共通ソースに移したので、
 * ここでは Android と同じシェルを iOS 用のホスト実装（[IosAppHostServices] /
 * [IosAppPlatformScreens]）で組み立てるだけ。
 */
@Composable
fun App(
    viewModel: IosIllustiaViewModel,
    deps: IosViewModelDeps,
) {
    val state by viewModel.uiState.collectAsState()
    val settings = state.settings
    val appState = IllustiaAppStateBundle(state)
    val tabs = remember(settings.shortsFeedEnabled, settings.navigationOrder) { mainTabs(settings) }
    val visibleTabs =
        remember(
            settings.shortsFeedEnabled,
            settings.navigationOrder,
            settings.hiddenNavigationTabs,
        ) { visibleTabs(settings) }
    val initialTab = remember(settings.startupScreen, tabs) { startupTabFor(settings.startupScreen, tabs) }
    val pagerState = rememberPagerState { tabs.size }
    val backStack = remember { mutableStateListOf<NavKey>(AppRoute.Main) }
    var selectedTab by remember { mutableStateOf(initialTab) }
    val visitedTabs = remember { mutableStateOf(setOf(pagerState.currentPage)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val homeScrollBehavior = MiuixScrollBehavior()
    val detailSnapshots = remember { mutableStateMapOf<Long, DetailEntrySnapshot>() }
    val searchSnapshots = remember { mutableStateMapOf<String, SearchEntrySnapshot>() }
    var showTokenLogin by remember { mutableStateOf(false) }
    val selectedWatchlistSeriesIds = viewModel.selectedWatchlistSeriesIds
    var selectedCommentTarget by remember { mutableStateOf<Pair<Long, com.yunfie.illustia.data.pixiv.CommentArtworkType>?>(null) }
    val searchFocusRequest = remember { mutableIntStateOf(0) }
    val viewerRefreshRequest = remember { mutableIntStateOf(0) }
    val coroutineScope = rememberCoroutineScope()

    val hostServices = rememberIosAppHostServices(deps)
    val platformScreens = rememberIosAppPlatformScreens(deps)
    val tabUiState = remember { TabUiState() }

    // 文言プロバイダを共有 UI（非 Composable の AppStrings 経由も含む）へ一度だけ配線する。
    LaunchedEffect(deps) {
        AppStrings.install(deps.strings)
        RequestErrorStrings.install(deps.strings)
    }

    // 画像キャッシュの結線:
    // - clear() でメモリ LRU（IosImageLoader）も空にするためフックを渡す。
    // - 容量設定（imageCacheSizeMb）をディスクキャッシュへ反映する。
    DisposableEffect(deps) {
        val diskCache = deps.imageCache as? IosImageCache
        diskCache?.onClear = { IosImageLoader.clear() }
        onDispose { diskCache?.onClear = null }
    }
    LaunchedEffect(settings.imageCacheSizeMb) {
        configureIosImageDiskCache(settings.imageCacheSizeMb.toLong() * 1024L * 1024L)
    }

    fun navigate(route: AppRoute) {
        if (backStack.lastOrNull() != route) backStack.add(route)
    }

    fun popRoute() {
        if (selectedCommentTarget != null) {
            selectedCommentTarget = null
        } else if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    // 未ログインなら Onboarding（ログイン/トークン入力）へ、ログイン済みかゲストなら Main へ寄せる。
    // Android の IllustiaAppRoot と同じ挙動。
    LaunchedEffect(state.settingsLoaded, settings.refreshToken, settings.browseAsGuest) {
        if (!state.settingsLoaded) return@LaunchedEffect
        if (settings.refreshToken.isNotBlank() || settings.browseAsGuest) {
            delay(120)
            viewModel.loadInitialHomeIfNeeded()
            if (backStack.lastOrNull() == AppRoute.Onboarding) {
                backStack.clear()
                backStack.add(AppRoute.Main)
                selectedWatchlistSeriesIds.clear()
                viewModel.clearDetailSnapshots()
            }
        } else {
            backStack.clear()
            backStack.add(AppRoute.Onboarding)
            selectedWatchlistSeriesIds.clear()
            viewModel.clearDetailSnapshots()
        }
    }

    // ViewModel からのナビゲーション要求（設定を開く・ログイン方法を選ぶ等）を受けて遷移する。
    LaunchedEffect(viewModel) {
        viewModel.navigationRequests.collect { request -> navigate(request.toRoute()) }
    }

    // 作品カードのタップ→詳細、画像タップ→ビューアを、タップと同一フレームで遷移させる。
    // Android の IllustiaAppRoot と同じフック。これが無いとカードを押しても何も起きない。
    SideEffect {
        viewModel.detailNavigator = { illustId -> navigate(AppRoute.Detail(illustId)) }
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.detailNavigator = null }
    }
    SideEffect {
        viewModel.imageViewerNavigator = { navigate(AppRoute.ImageViewer) }
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.imageViewerNavigator = null }
    }

    // プロフィール遷移要求（作品詳細のアーティスト名タップ等）を購読する。
    // Android の IllustiaAppRoot と同じフック。これが無いと iOS では作品から
    // アーティスト名を押しても AppRoute.UserProfile が積まれずプロフィールが開かない。
    LaunchedEffect(viewModel) {
        viewModel.userNavigationRequests.collect { userId ->
            navigate(AppRoute.UserProfile(userId))
        }
    }

    // showUserPage / userPageDismissed / 対象 userId の変化でプロフィールの push/pop を同期する。
    // 同じユーザーの再訪時は既存エントリまで戻し、別ユーザーなら積む（Android と同一）。
    val activeUserId = state.selectedUserId ?: state.selectedUser?.id
    LaunchedEffect(state.showUserPage, state.userPageDismissed, activeUserId) {
        if (state.showUserPage && !state.userPageDismissed && activeUserId != null) {
            val route = AppRoute.UserProfile(activeUserId)
            if (backStack.lastOrNull() != route) {
                val existingIndex = backStack.indexOfLast { it == route }
                if (existingIndex >= 0 && backStack.drop(existingIndex + 1).all { it is AppRoute.UserProfile }) {
                    while (backStack.lastIndex > existingIndex) {
                        backStack.removeAt(backStack.lastIndex)
                    }
                } else {
                    backStack.add(route)
                }
            }
        } else if (backStack.lastOrNull() is AppRoute.UserProfile) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    // 戻る操作でプロフィールを去ったら VM 側のアクティブプロフィールを同期する。
    LaunchedEffect(backStack.lastOrNull()) {
        viewModel.setActiveUserProfile((backStack.lastOrNull() as? AppRoute.UserProfile)?.userId)
    }

    // 全プロフィールがスタックから消えたらキャッシュを閉じる（Android と同じ 350ms 猶予）。
    LaunchedEffect(Unit) {
        snapshotFlow { backStack.any { it is AppRoute.UserProfile } }
            .collect { hasUserProfile ->
                if (!hasUserProfile) {
                    delay(350)
                    if (backStack.none { it is AppRoute.UserProfile }) {
                        viewModel.closeUserPage()
                    }
                }
            }
    }

    // Web ログイン要求が立ったら、認可URLをシステムブラウザで開く。開けなければエラー表示。
    LaunchedEffect(state.webLoginRequest) {
        val request = state.webLoginRequest ?: return@LaunchedEffect
        if (!openExternalUrl(request.authorizationUrl)) {
            viewModel.failWebLogin(AppStrings.get(StringKey.ErrorBrowserFailed))
        }
    }

    // Swift の onOpenURL から届いたディープリンク（OAuth コールバック等）を ViewModel へ渡す。
    LaunchedEffect(viewModel) {
        IncomingLinkBridge.links.collect { url ->
            if (url == null) return@collect
            IncomingLinkBridge.clear()
            viewModel.handleIncomingIntent(IncomingLink(dataString = url))
        }
    }

    val hapticMode = effectiveAppHapticMode(settings.hapticMode, supported = true)

    val artworkCardPreferences =
        remember(
            settings.showCardTitle,
            settings.showCardArtist,
            settings.showCardTags,
            settings.showCardBookmarkCount,
            settings.showAiBadge,
            settings.showR18Badge,
            settings.showRelatedR18,
            settings.showCardBookmarkButton,
            settings.doubleTapToBookmark,
        ) {
            ArtworkCardPreferences(
                showTitle = settings.showCardTitle,
                showArtist = settings.showCardArtist,
                showTags = settings.showCardTags,
                showBookmarkCount = settings.showCardBookmarkCount,
                showAiBadge = settings.showAiBadge,
                showR18Badge = settings.showR18Badge,
                showRelatedR18 = settings.showRelatedR18,
                showBookmarkButton = settings.showCardBookmarkButton,
                doubleTapToBookmark = settings.doubleTapToBookmark,
            )
        }

    // 設定のテーマ（system/light/dark）に追従する Miuix テーマ。Android/Desktop と同じく
    // themeMode を消費する。iOS でも isSystemInDarkTheme() は LocalConfiguration 経由で動く。
    val systemDark = isSystemInDarkTheme()
    val themeController =
        remember(settings.themeMode, systemDark) {
            ThemeController(
                colorSchemeMode = appThemeColorSchemeMode(settings.themeMode),
                isDark = systemDark,
            )
        }

    MiuixTheme(controller = themeController) {
        CompositionLocalProvider(
            LocalAppHostServices provides hostServices,
            LocalTabUiState provides tabUiState,
            LocalStringProvider provides deps.strings,
            LocalPixivImageProxyBaseUrl provides settings.pixivImageProxyBaseUrl,
            LocalBottomSheetBackgroundColor provides MiuixTheme.colorScheme.surfaceContainerHigh,
            LocalAppNavigationScrimColor provides MiuixTheme.colorScheme.surface,
            LocalUrlOpener provides { url -> openExternalUrl(url) },
            LocalTextSharing provides { text -> presentTextShare(text) },
            LocalClipboardServices provides IosClipboard,
            LocalAppHapticMode provides hapticMode,
            LocalAppHapticEffect provides { effect -> performIosHaptic(effect) },
            LocalAppHapticPerformer provides AppHapticPerformer { effect -> performIosHaptic(effect) },
            LocalHapticsSupported provides true,
            LocalBackHandler provides IosBackHandlerRegistrar,
            LocalTransientBackHandler provides IosBackHandlerRegistrar,
            LocalAppIconPainter provides painterResource(Res.drawable.app_logo),
            LocalPreferLowDataImages provides deps.connectivity.isMetered(),
            LocalDisplayWideColorGamut provides true,
            LocalHardwareBlurSupported provides false,
            LocalMiuixGlassEnabled provides false,
            LocalGlassTopAppBarEnabled provides false,
            LocalArtworkCardPreferences provides artworkCardPreferences,
            LocalPixivImageRenderer provides
                PixivImageRenderer { spec ->
                    IosRemoteImage(
                        url = proxyPixivImageUrl(spec.url, settings.pixivImageProxyBaseUrl),
                        contentDescription = spec.contentDescription,
                        contentScale = spec.contentScale,
                        modifier = spec.modifier,
                        retryToken = spec.retryToken,
                        showLoadingSpinner = spec.showLoadingSpinner,
                        crossfade = spec.crossfade,
                        onSuccess = spec.onSuccess,
                        onError = spec.onError,
                        onLoadingStateChanged = spec.onLoadingStateChanged,
                    )
                },
            LocalPixivPrefetchRenderer provides
                object : PixivPrefetchRenderer {
                    @Composable
                    override fun Prefetch(
                        urls: List<String>,
                        limit: Int,
                    ) {
                        val proxyBase = settings.pixivImageProxyBaseUrl
                        LaunchedEffect(urls, proxyBase) {
                            urls.take(limit).forEach { IosImageLoader.prefetch(proxyPixivImageUrl(it, proxyBase)) }
                        }
                    }
                },
            LocalAvatarImageRenderer provides
                AvatarImageRenderer { url, contentDescription, modifier, _ ->
                    IosRemoteImage(
                        url = proxyPixivImageUrl(url, settings.pixivImageProxyBaseUrl),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = modifier,
                        retryToken = 0,
                        showLoadingSpinner = false,
                        crossfade = false,
                        onSuccess = null,
                        onError = null,
                        onLoadingStateChanged = null,
                    )
                },
            LocalIllustCardBookmarkButtonRenderer provides
                object : IllustCardBookmarkButtonRenderer {
                    @Composable
                    override fun Render(
                        isBookmarked: Boolean,
                        onClick: () -> Unit,
                        modifier: Modifier,
                        onLongClick: (() -> Unit)?,
                        size: Dp,
                        iconSize: Dp,
                    ) {
                        BookmarkHeartButton(
                            isBookmarked = isBookmarked,
                            onClick = onClick,
                            modifier = modifier,
                            onLongClick = onLongClick,
                            size = size,
                            iconSize = iconSize,
                        )
                    }
                },
        ) {
            RootScaffold(
                appState = appState,
                viewModel = viewModel,
                repository = viewModel.repositoryForUi,
                platformScreens = platformScreens,
                backStack = backStack,
                detailSnapshots = detailSnapshots,
                searchSnapshots = searchSnapshots,
                tabs = tabs,
                visibleTabs = visibleTabs,
                selectedTab = selectedTab,
                pagerState = pagerState,
                visitedTabs = visitedTabs.value,
                onTabPageVisited = { page -> if (page !in visitedTabs.value) visitedTabs.value = visitedTabs.value + page },
                homeScrollBehavior = homeScrollBehavior,
                artworkPopSettling = false,
                artworkEnterSettling = false,
                showTokenLogin = showTokenLogin,
                onShowTokenLoginChange = { showTokenLogin = it },
                selectedWatchlistSeriesId = selectedWatchlistSeriesIds.lastOrNull(),
                onSelectedWatchlistSeriesIdChange = { seriesId ->
                    if (seriesId == null) {
                        if (selectedWatchlistSeriesIds.isNotEmpty()) {
                            selectedWatchlistSeriesIds.removeAt(selectedWatchlistSeriesIds.lastIndex)
                        }
                    } else {
                        selectedWatchlistSeriesIds.add(seriesId)
                    }
                },
                selectedCommentTarget = selectedCommentTarget,
                onSelectedCommentTargetChange = { selectedCommentTarget = it },
                searchFocusRequest = searchFocusRequest.intValue,
                onSearchFocusHandled = { searchFocusRequest.intValue = 0 },
                viewerRefreshRequest = viewerRefreshRequest.intValue,
                snackbarHostState = snackbarHostState,
                isDesktopDevice = false,
                onNavigate = { route -> navigate(route) },
                onPopRoute = { popRoute() },
                onSearchTag = { word ->
                    viewModel.searchFromTag(word)
                    navigate(AppRoute.TagSearch(word))
                },
                onTabSelected = { index, tab ->
                    if (selectedTab == tab && pagerState.currentPage == index) {
                        tabUiState.requestScrollToTop(tab)
                    } else {
                        selectedTab = tab
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(index)
                        }
                        if (tab == AppTab.Bookmarks) viewModel.refreshBookmarks()
                    }
                    if (index !in visitedTabs.value) visitedTabs.value = visitedTabs.value + index
                },
                onNavigateRailTab = { tab, index ->
                    selectedTab = tab
                    if (index !in visitedTabs.value) visitedTabs.value = visitedTabs.value + index
                },
            )
        }
    }
}

/** ViewModel からのナビゲーション要求を画面ルートへ対応づける。Android と同じ対応。 */
private fun com.yunfie.illustia.IllustiaNavigationRequest.toRoute(): AppRoute =
    when (this) {
        com.yunfie.illustia.IllustiaNavigationRequest.Settings -> AppRoute.Settings
        com.yunfie.illustia.IllustiaNavigationRequest.GeneralSettings -> AppRoute.GeneralSettings
        com.yunfie.illustia.IllustiaNavigationRequest.ImageSettings -> AppRoute.ImageSettings
        com.yunfie.illustia.IllustiaNavigationRequest.BookmarkSettings -> AppRoute.BookmarkSettings
        com.yunfie.illustia.IllustiaNavigationRequest.AccountSettings -> AppRoute.AccountSettings
        com.yunfie.illustia.IllustiaNavigationRequest.AccountLoginMethod -> AppRoute.AccountLoginMethod
        com.yunfie.illustia.IllustiaNavigationRequest.DataSettings -> AppRoute.DataSettings
        com.yunfie.illustia.IllustiaNavigationRequest.ViewHistory -> AppRoute.ViewHistory
        com.yunfie.illustia.IllustiaNavigationRequest.Notifications -> AppRoute.Notifications
        com.yunfie.illustia.IllustiaNavigationRequest.MuteSettings -> AppRoute.MuteSettings
        com.yunfie.illustia.IllustiaNavigationRequest.AppData -> AppRoute.AppData
        com.yunfie.illustia.IllustiaNavigationRequest.DownloadQueue -> AppRoute.DownloadQueue
        com.yunfie.illustia.IllustiaNavigationRequest.OfflineLibrary -> AppRoute.OfflineLibrary
        com.yunfie.illustia.IllustiaNavigationRequest.SavedIllustViewer -> AppRoute.SavedIllustViewer
        com.yunfie.illustia.IllustiaNavigationRequest.About -> AppRoute.About
        com.yunfie.illustia.IllustiaNavigationRequest.FavoriteTags -> AppRoute.FavoriteTags
        com.yunfie.illustia.IllustiaNavigationRequest.AppLockSetup -> AppRoute.AppLockSetup
        com.yunfie.illustia.IllustiaNavigationRequest.AppLockPinEntry -> AppRoute.AppLockPinEntry
        com.yunfie.illustia.IllustiaNavigationRequest.PrivacyModeSettings -> AppRoute.PrivacyModeSettings
        com.yunfie.illustia.IllustiaNavigationRequest.FeatureFlags -> AppRoute.FeatureFlags
        com.yunfie.illustia.IllustiaNavigationRequest.UpdateSettings -> AppRoute.UpdateSettings
        com.yunfie.illustia.IllustiaNavigationRequest.DiscordSettings -> AppRoute.DiscordSettings
        com.yunfie.illustia.IllustiaNavigationRequest.DiscordLogin -> AppRoute.DiscordLogin
        com.yunfie.illustia.IllustiaNavigationRequest.WallpaperPlaylistSettings -> AppRoute.WallpaperPlaylistSettings
        com.yunfie.illustia.IllustiaNavigationRequest.NavigationSettings -> AppRoute.NavigationSettings
        com.yunfie.illustia.IllustiaNavigationRequest.CardCustomizationSettings -> AppRoute.CardCustomizationSettings
        com.yunfie.illustia.IllustiaNavigationRequest.DetailSectionSettings -> AppRoute.DetailSectionSettings
        com.yunfie.illustia.IllustiaNavigationRequest.DownloadSettings -> AppRoute.DownloadSettings
        com.yunfie.illustia.IllustiaNavigationRequest.NetworkSettings -> AppRoute.NetworkSettings
        com.yunfie.illustia.IllustiaNavigationRequest.InternalProxySettings -> AppRoute.InternalProxySettings
        com.yunfie.illustia.IllustiaNavigationRequest.Novels -> AppRoute.NovelList
    }

/**
 * Swift から呼ばれるエントリ。`MainViewControllerKt.MainViewController()` として公開される。
 */
@OptIn(ExperimentalNativeApi::class)
fun MainViewController(): UIViewController {
    traceStartup("mainvc: entered (before hook)")
    // 未捕捉例外がどこで出ても、terminate される直前に本当の型とメッセージを NSLog へ出す。
    // 起動直後のクラッシュはスタックに Kotlin のフレーム名が無く（シンボル未解決）、原因の
    // 特定にこれが要る。フックは既定の terminate 挙動を置き換えてログだけ残す。
    setUnhandledExceptionHook { error ->
        IosAppLogger.warn("Unhandled", "Fatal Kotlin exception at startup", error)
    }
    traceStartup("mainvc: hook installed")
    // 起動直後の `Dispatchers.Default` コルーチンで例外が出ると、Kotlin/Native は未捕捉例外として
    // `abort()` し、アプリが起動と同時に落ちる。`SupervisorJob` は兄弟のキャンセルを防ぐだけで、
    // 未捕捉例外は既定で terminate に回る。ここでハンドラを付け、ログに残して生存させる。
    val exceptionHandler =
        CoroutineExceptionHandler { _, error ->
            IosAppLogger.warn("Startup", "Uncaught coroutine exception", error)
        }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + exceptionHandler)
    traceStartup("entered")
    val strings = ComposeStringProvider()
    scope.launch {
        runCatching { strings.preload() }
            .onFailure { traceStartup("string preload failed: ${it::class.simpleName}: ${it.message}") }
        traceStartup("string preload done")
    }
    traceStartup("building IosViewModelDeps")
    val deps = IosViewModelDeps(applicationScope = scope, strings = strings)
    traceStartup("IosViewModelDeps ready")
    val viewModel = IosIllustiaViewModel(deps)
    traceStartup("viewModel ready; building ComposeUIViewController")
    return ComposeUIViewController {
        traceStartup("composition started")
        DisposableEffect(viewModel) {
            onDispose {
                viewModel.dispose()
                scope.cancel()
            }
        }
        // Compose は composition 中の例外を握りつぶし "Error was captured in composition." とだけ
        // 出すため、ここは try/catch できない（コンパイラが禁止）。代わりに起動段階のマーカーで
        // どこまで進んだかをファイルに残し、例外は setUnhandledExceptionHook 側で拾う。
        traceStartup("invoking App()")
        App(viewModel, deps)
        traceStartup("App() returned (first composition completed)")
    }
}
