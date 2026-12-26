package com.yunfie.illustia.ui.app

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.yunfie.illustia.AppShortcutDestination
import com.yunfie.illustia.AppShortcutRouter
import com.yunfie.illustia.IllustiaNavigationRequest
import com.yunfie.illustia.IllustiaViewModel
import com.yunfie.illustia.R
import com.yunfie.illustia.data.RequestErrorStrings
import com.yunfie.illustia.data.pixiv.CommentArtworkType
import com.yunfie.illustia.platform.AndroidStringProvider
import com.yunfie.illustia.platform.AppStrings
import com.yunfie.illustia.platform.DesktopCommand
import com.yunfie.illustia.platform.DesktopEnvironment
import com.yunfie.illustia.platform.LocalStringProvider
import com.yunfie.illustia.platform.PlatformCapabilities
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.WindowSizeClass
import com.yunfie.illustia.settings.AppHapticMode
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.effectiveAppHapticMode
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.ui.components.ArtworkCardPreferences
import com.yunfie.illustia.ui.components.CenteredErrorOverlay
import com.yunfie.illustia.ui.components.LocalAppHapticMode
import com.yunfie.illustia.ui.components.LocalArtworkCardPreferences
import com.yunfie.illustia.ui.components.LocalBottomSheetBackgroundColor
import com.yunfie.illustia.ui.components.LocalFastScrolling
import com.yunfie.illustia.ui.components.LocalPixivImageProxyBaseUrl
import com.yunfie.illustia.ui.components.LocalPreferLowDataImages
import com.yunfie.illustia.ui.components.NoOpHapticFeedback
import com.yunfie.illustia.ui.components.appNavigationScrim
import com.yunfie.illustia.ui.components.isActiveNetworkMetered
import com.yunfie.illustia.ui.components.isAppHapticsSupported
import com.yunfie.illustia.ui.components.rememberPlatformHapticAction
import com.yunfie.illustia.ui.components.rememberScrollRendering
import com.yunfie.illustia.ui.screens.CalculatorScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private const val ARTWORK_PREDICTIVE_POP_SETTLE_MS = 550L

internal val LocalUseNavigationRail = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
internal fun IllustiaAppRoot(viewModel: IllustiaViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tabUiState = remember { TabUiState() }
    val settings = state.settings
    val startupScreen = state.settings.startupScreen
    val tabs = remember(settings.shortsFeedEnabled, settings.navigationOrder) { mainTabs(settings) }
    val rootVisibleTabs =
        remember(settings.shortsFeedEnabled, settings.navigationOrder, settings.hiddenNavigationTabs) {
            visibleTabs(settings)
        }
    val initialTab =
        remember(startupScreen, tabs, rootVisibleTabs) {
            tabUiState.activeTab?.takeIf { it in rootVisibleTabs }
                ?: startupTabFor(startupScreen, tabs).takeIf { it in rootVisibleTabs }
                ?: rootVisibleTabs.firstOrNull()
                ?: tabs.first()
        }
    val initialPage = remember(initialTab, tabs) { tabs.indexOf(initialTab).coerceAtLeast(0) }
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    var previousTab by remember { mutableStateOf<AppTab?>(null) }
    var showTokenLogin by remember { mutableStateOf(false) }
    val selectedWatchlistSeriesIds = viewModel.selectedWatchlistSeriesIds
    var selectedCommentTarget by remember { mutableStateOf<Pair<Long, CommentArtworkType>?>(null) }
    val backStack = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<NavKey>(AppRoute.Main) }
    val detailSnapshots = viewModel.detailSnapshots
    val searchSnapshots = viewModel.searchSnapshots
    val pagerState =
        androidx.compose.foundation.pager.rememberPagerState(
            initialPage = initialPage,
            pageCount = { tabs.size },
        )
    val coroutineScope = rememberCoroutineScope()
    // どのタブページを一度でも表示したか。MainSurface（Main エントリ）の中で remember すると、
    // エントリが作り直されるたびに pagerState の現在ページだけを初期値に取り直し、
    // その後 pager が scrollToPage で移動したページが未訪問のまま残って空白になる。
    // pagerState と同じ寿命になるようここで保持する。
    val visitedTabs = remember { mutableStateOf(setOf(pagerState.currentPage)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val homeScrollBehavior = MiuixScrollBehavior()
    val context = LocalContext.current
    // セッション中のガラス有効可否。クラッシュ安全装置による無効化は起動時に一度だけ評価し、
    // 非同期で設定へ永続化・解除されてもミッドセッションで再びガラスが有効化されないようにする。
    val glassCrashDisabled =
        remember {
            com.yunfie.illustia.GlassCrashGuard
                .isGlassDisabled(context)
        }
    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { }
    val pendingShortcut by AppShortcutRouter.pending.collectAsStateWithLifecycle()
    var showCommandPalette by remember { mutableStateOf(false) }
    val paletteEnabled = settings.commandPaletteEnabled
    val paletteAvailable = paletteEnabled && !state.appLocked && !state.privacyLocked
    val fastScrollRenderingEnabled = settings.isFeatureEnabled(FeatureFlag.FastScrollRendering)
    val scrollRendering = rememberScrollRendering(enabled = fastScrollRenderingEnabled)
    val scrollRenderingConnection = scrollRendering.connection
    val fastScrollingState = scrollRendering.fastScrollingState
    LaunchedEffect(paletteEnabled, state.appLocked, state.privacyLocked) {
        if (!paletteEnabled || state.appLocked || state.privacyLocked) showCommandPalette = false
    }
    var searchFocusRequest by remember { mutableStateOf(0) }
    var viewerRefreshRequest by remember { mutableStateOf(0) }
    var artworkPopSettling by remember { mutableStateOf(false) }
    var artworkPopGeneration by remember { mutableIntStateOf(0) }
    var artworkEnterSettling by remember { mutableStateOf(false) }
    var artworkEnterGeneration by remember { mutableIntStateOf(0) }
    val discordRpcManager =
        remember(state.settings.discordRpcEnabled) {
            if (state.settings.discordRpcEnabled) {
                com.yunfie.illustia.discord
                    .DiscordRpcManager(context.applicationContext)
            } else {
                null
            }
        }

    val appState = remember(state) { IllustiaAppStateBundle(state) }

    LaunchedEffect(state.webLoginRequest) {
        val request = state.webLoginRequest ?: return@LaunchedEffect
        runCatching {
            CustomTabsIntent
                .Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .build()
                .launchUrl(context, request.authorizationUrl.toUri())
        }.onFailure {
            viewModel.failWebLogin(AppStrings.get(StringKey.ErrorBrowserFailed))
        }
    }

    fun navigate(route: AppRoute) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
            if (route is AppRoute.Detail) {
                // The detail header joins the card as a shared element, so its first frames are the
                // flight itself. Keep the progressive placeholder out of those frames; the card
                // bitmap is already on screen and would otherwise be replaced mid-flight.
                val transitionDelay =
                    if (settings.smoothTransitions && PlatformCapabilities.supportsRichAnimations(context)) {
                        ARTWORK_PREDICTIVE_POP_SETTLE_MS
                    } else {
                        0L
                    }
                if (transitionDelay > 0L) {
                    val generation = ++artworkEnterGeneration
                    artworkEnterSettling = true
                    coroutineScope.launch {
                        delay(transitionDelay)
                        if (artworkEnterGeneration == generation) artworkEnterSettling = false
                    }
                }
            }
        }
    }

    fun openWatchlistSeries(seriesId: Long) {
        selectedWatchlistSeriesIds.add(seriesId)
        navigate(AppRoute.IllustSeries)
    }

    // Taps route through this hook so the detail page is pushed in the same callback as the tap,
    // rather than waiting for the state flow to round-trip and force a recomposition first.
    SideEffect {
        viewModel.detailNavigator = { illustId -> navigate(AppRoute.Detail(illustId)) }
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.detailNavigator = null }
    }
    // The fullscreen viewer goes through the same synchronous hook. The state watcher below still
    // owns closing, but pushing here keeps the route inside the tap frame so its slide plays.
    SideEffect {
        viewModel.imageViewerNavigator = { navigate(AppRoute.ImageViewer) }
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.imageViewerNavigator = null }
    }

    fun popRoute() {
        if (selectedCommentTarget != null) {
            selectedCommentTarget = null
            viewModel.setDetailExtrasSuppressed(false)
            return
        }
        if (backStack.size <= 1) {
            if (state.selectedIllust != null) {
                viewModel.closeIllust()
            }
            return
        }
        val removed = backStack.removeAt(backStack.lastIndex)
        val revealed = backStack.lastOrNull()
        when (removed) {
            is AppRoute.Detail -> {
                if (backStack.none { it == removed }) {
                    detailSnapshots.remove(removed.illustId)
                }
            }

            AppRoute.ImageViewer -> {
                viewModel.closeImageViewer()
            }

            is AppRoute.TagSearch -> {
                if (backStack.none { it == removed }) {
                    searchSnapshots.remove(removed.word)
                }
                if (revealed !is AppRoute.TagSearch && revealed !is AppRoute.SearchResults) {
                    searchSnapshots.clear()
                    viewModel.clearSearchResults()
                }
            }

            is AppRoute.SearchResults -> {
                if (backStack.none { it == removed }) {
                    searchSnapshots.remove(removed.query)
                }
                if (revealed !is AppRoute.SearchResults && revealed !is AppRoute.TagSearch) {
                    searchSnapshots.clear()
                    viewModel.clearSearchResults()
                }
            }

            AppRoute.NovelList -> {
                Unit
            }

            AppRoute.NovelReader -> {
                viewModel.closeNovel()
            }

            AppRoute.IllustSeries -> {
                if (selectedWatchlistSeriesIds.isNotEmpty()) {
                    selectedWatchlistSeriesIds.removeAt(selectedWatchlistSeriesIds.lastIndex)
                }
            }

            is AppRoute.UserProfile -> {
                viewModel.closeUserPage()
            }

            else -> {
                Unit
            }
        }
        when (revealed) {
            is AppRoute.Detail -> {
                val snapshot = detailSnapshots[revealed.illustId]
                if (snapshot != null) {
                    viewModel.restoreIllustDetail(
                        illust = snapshot.illust,
                        user = snapshot.user,
                        firstComment = snapshot.firstComment,
                        relatedIllusts = snapshot.relatedIllusts,
                        relatedIllustsLoaded = snapshot.relatedIllustsLoaded,
                    )
                } else {
                    viewModel.openIllust(revealed.illustId)
                }
            }

            is AppRoute.UserProfile -> {
                if (state.selectedUserId != revealed.userId) {
                    viewModel.openUserPage(revealed.userId)
                }
            }

            is AppRoute.SearchResults -> {
                val snapshot = searchSnapshots[revealed.query]
                if (snapshot != null) {
                    viewModel.restoreSearchResults(snapshot)
                } else if (state.activeSearchWord != revealed.query) {
                    viewModel.submitSearch(revealed.query)
                }
            }

            is AppRoute.TagSearch -> {
                val snapshot = searchSnapshots[revealed.word]
                if (snapshot != null) {
                    viewModel.restoreSearchResults(snapshot)
                } else if (state.activeSearchWord != revealed.word) {
                    viewModel.submitSearch(revealed.word)
                }
            }

            else -> {
                Unit
            }
        }
        if (revealed !is AppRoute.Detail && removed is AppRoute.Detail) {
            val transitionDelay =
                if (settings.smoothTransitions && PlatformCapabilities.supportsRichAnimations(context)) {
                    ARTWORK_PREDICTIVE_POP_SETTLE_MS
                } else {
                    0L
                }
            if (transitionDelay > 0L) {
                val generation = ++artworkPopGeneration
                artworkPopSettling = true
                coroutineScope.launch {
                    delay(transitionDelay)
                    if (artworkPopGeneration == generation) artworkPopSettling = false
                }
                viewModel.closeIllustAfterTransition(removed.illustId, transitionDelay)
            } else {
                viewModel.closeIllust()
            }
        }
    }

    fun searchFromDetail(tag: String) {
        viewModel.submitSearch(tag)
        navigate(AppRoute.SearchResults(tag))
    }

    LaunchedEffect(state.settingsLoaded, state.settings.refreshToken, state.settings.browseAsGuest) {
        if (!state.settingsLoaded) return@LaunchedEffect
        if (state.settings.refreshToken.isNotBlank() || state.settings.browseAsGuest) {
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

    LaunchedEffect(state.appLocked) {
        if (state.appLocked && state.settings.appLockEnabled) {
            backStack.clear()
            backStack.add(AppRoute.Main)
            selectedWatchlistSeriesIds.clear()
            viewModel.clearDetailSnapshots()
        }
    }

    LaunchedEffect(pagerState.settledPage, tabs) {
        val tab = tabs.getOrNull(pagerState.settledPage) ?: tabs.firstOrNull() ?: initialTab
        selectedTab = tab
        tabUiState.activeTab = tab
    }

    LaunchedEffect(tabs, rootVisibleTabs) {
        // Hiding the selected tab (or a start-tab change) must not leave the selection on a tab
        // whose NavigationBarItem no longer exists: the bar would show nothing selected.
        val targetTab =
            selectedTab
                .takeIf { it in rootVisibleTabs }
                ?: initialTab.takeIf { it in rootVisibleTabs }
                ?: rootVisibleTabs.firstOrNull()
                ?: tabs.firstOrNull()
                ?: return@LaunchedEffect
        val targetIndex = tabs.indexOf(targetTab).coerceAtLeast(0)
        selectedTab = targetTab
        tabUiState.activeTab = targetTab
        if (pagerState.currentPage != targetIndex) pagerState.scrollToPage(targetIndex)
    }

    LaunchedEffect(selectedTab) {
        tabUiState.activeTab = selectedTab
        if (previousTab == AppTab.Search && selectedTab != AppTab.Search) {
            viewModel.clearSearchResults()
        }
        if (selectedTab == AppTab.ShortsFeed && previousTab != AppTab.ShortsFeed) {
            viewModel.refreshShortsFeed()
        }
        previousTab = selectedTab
    }

    LaunchedEffect(state.activeSearchWord) {
        if (state.activeSearchWord.isNotBlank()) {
            if (
                backStack.lastOrNull() !is AppRoute.TagSearch &&
                backStack.lastOrNull() !is AppRoute.SearchResults
            ) {
                navigate(AppRoute.SearchResults(state.activeSearchWord))
            }
        }
    }

    LaunchedEffect(
        pendingShortcut,
        state.settingsLoaded,
        state.settings.refreshToken,
        state.appLocked,
        state.privacyLocked,
        settings.shortsFeedEnabled,
    ) {
        val destination = pendingShortcut ?: return@LaunchedEffect
        if (
            !state.settingsLoaded ||
            (!state.settings.isLoggedIn && !state.settings.browseAsGuest) ||
            state.appLocked ||
            state.privacyLocked
        ) {
            return@LaunchedEffect
        }

        backStack.clear()
        backStack.add(AppRoute.Main)
        selectedWatchlistSeriesIds.clear()
        viewModel.clearDetailSnapshots()
        when (destination) {
            AppShortcutDestination.Search -> {
                if (settings.shortsFeedEnabled) {
                    navigate(AppRoute.Search)
                } else {
                    selectedTab = AppTab.Search
                    tabs
                        .indexOf(AppTab.Search)
                        .takeIf { it >= 0 }
                        ?.let { pagerState.scrollToPage(it) }
                }
            }

            AppShortcutDestination.Ranking -> {
                selectedTab = AppTab.Ranking
                tabs
                    .indexOf(AppTab.Ranking)
                    .takeIf { it >= 0 }
                    ?.let { pagerState.scrollToPage(it) }
            }

            AppShortcutDestination.Bookmarks -> {
                selectedTab = AppTab.Bookmarks
                tabs
                    .indexOf(AppTab.Bookmarks)
                    .takeIf { it >= 0 }
                    ?.let { pagerState.scrollToPage(it) }
                viewModel.refreshBookmarks()
            }

            AppShortcutDestination.ViewHistory -> {
                navigate(AppRoute.ViewHistory)
            }
        }
        AppShortcutRouter.consume(destination)
    }

    val desktopHandler by rememberUpdatedState<(DesktopCommand) -> Boolean> { command ->
        if (state.appLocked || state.privacyLocked) {
            false
        } else if (command == DesktopCommand.Palette) {
            val allowed = paletteAvailable && (settings.isLoggedIn || settings.browseAsGuest)
            if (allowed) showCommandPalette = !showCommandPalette
            allowed
        } else if (!state.sessionReady) {
            false
        } else {
            val route = backStack.lastOrNull()
            when (command) {
                DesktopCommand.Palette -> {
                    false
                }

                DesktopCommand.Search -> {
                    val hasSearchBar =
                        when (route) {
                            AppRoute.Search, is AppRoute.SearchResults, is AppRoute.TagSearch -> true
                            AppRoute.Main -> selectedTab == AppTab.Search
                            else -> false
                        }
                    if (!hasSearchBar) {
                        navigate(AppRoute.Search)
                    }
                    searchFocusRequest++
                    true
                }

                DesktopCommand.Refresh -> {
                    if (route == AppRoute.ImageViewer) {
                        viewerRefreshRequest++
                        true
                    } else {
                        refreshDesktopDestination(route, selectedTab, state, viewModel)
                    }
                }

                DesktopCommand.CloseReader -> {
                    if (route == AppRoute.ImageViewer || route == AppRoute.NovelReader || route == AppRoute.SavedIllustViewer) {
                        popRoute()
                        true
                    } else {
                        false
                    }
                }
            }
        }
    }
    DisposableEffect(context) {
        val activity = context as? com.yunfie.illustia.MainActivity
        activity?.desktopShortcutHandler = { desktopHandler(it) }
        onDispose { activity?.desktopShortcutHandler = null }
    }

    SnackbarMessageEffect(
        viewModel = viewModel,
        snackbarHostState = snackbarHostState,
        currentRoute = backStack.lastOrNull() ?: AppRoute.Main,
    )

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("freedroidwarn_prefs", Context.MODE_PRIVATE)
        val (lastWarnedVersion, currentVersion) =
            withContext(Dispatchers.IO) {
                val last = prefs.getLong("version_code_warn", 0L)
                val current =
                    runCatching {
                        val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                        androidx.core.content.pm.PackageInfoCompat
                            .getLongVersionCode(pInfo)
                    }.getOrDefault(0L)
                last to current
            }
        if (currentVersion > 0L && currentVersion > lastWarnedVersion) {
            delay(1200L)
            val warnMessage = context.getString(org.woheller69.freeDroidWarn.R.string.dialog_Warning)
            val moreInfoLabel = context.getString(org.woheller69.freeDroidWarn.R.string.dialog_more_info)

            val result =
                snackbarHostState.showSnackbar(
                    message = warnMessage,
                    actionLabel = moreInfoLabel,
                    withDismissAction = true,
                    duration = SnackbarDuration.Custom(9000L),
                )
            prefs.edit().putLong("version_code_warn", currentVersion).apply()

            if (result == SnackbarResult.ActionPerformed) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, "https://keepandroidopen.org".toUri())
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navigationRequests.collect { request ->
            navigate(
                when (request) {
                    IllustiaNavigationRequest.Settings -> AppRoute.Settings
                    IllustiaNavigationRequest.GeneralSettings -> AppRoute.GeneralSettings
                    IllustiaNavigationRequest.ImageSettings -> AppRoute.ImageSettings
                    IllustiaNavigationRequest.BookmarkSettings -> AppRoute.BookmarkSettings
                    IllustiaNavigationRequest.AccountSettings -> AppRoute.AccountSettings
                    IllustiaNavigationRequest.AccountLoginMethod -> AppRoute.AccountLoginMethod
                    IllustiaNavigationRequest.DataSettings -> AppRoute.DataSettings
                    IllustiaNavigationRequest.ViewHistory -> AppRoute.ViewHistory
                    IllustiaNavigationRequest.Notifications -> AppRoute.Notifications
                    IllustiaNavigationRequest.MuteSettings -> AppRoute.MuteSettings
                    IllustiaNavigationRequest.AppData -> AppRoute.AppData
                    IllustiaNavigationRequest.DownloadQueue -> AppRoute.DownloadQueue
                    IllustiaNavigationRequest.OfflineLibrary -> AppRoute.OfflineLibrary
                    IllustiaNavigationRequest.SavedIllustViewer -> AppRoute.SavedIllustViewer
                    IllustiaNavigationRequest.About -> AppRoute.About
                    IllustiaNavigationRequest.FavoriteTags -> AppRoute.FavoriteTags
                    IllustiaNavigationRequest.AppLockSetup -> AppRoute.AppLockSetup
                    IllustiaNavigationRequest.AppLockPinEntry -> AppRoute.AppLockPinEntry
                    IllustiaNavigationRequest.PrivacyModeSettings -> AppRoute.PrivacyModeSettings
                    IllustiaNavigationRequest.FeatureFlags -> AppRoute.FeatureFlags
                    IllustiaNavigationRequest.UpdateSettings -> AppRoute.UpdateSettings
                    IllustiaNavigationRequest.DiscordSettings -> AppRoute.DiscordSettings
                    IllustiaNavigationRequest.DiscordLogin -> AppRoute.DiscordLogin
                    IllustiaNavigationRequest.WallpaperPlaylistSettings -> AppRoute.WallpaperPlaylistSettings
                    IllustiaNavigationRequest.NavigationSettings -> AppRoute.NavigationSettings
                    IllustiaNavigationRequest.CardCustomizationSettings -> AppRoute.CardCustomizationSettings
                    IllustiaNavigationRequest.DetailSectionSettings -> AppRoute.DetailSectionSettings
                    IllustiaNavigationRequest.DownloadSettings -> AppRoute.DownloadSettings
                    IllustiaNavigationRequest.NetworkSettings -> AppRoute.NetworkSettings
                    IllustiaNavigationRequest.InternalProxySettings -> AppRoute.InternalProxySettings
                    IllustiaNavigationRequest.Novels -> AppRoute.NovelList
                },
            )
        }
    }

    val currentRoute = backStack.lastOrNull()
    val viewingIllust = state.selectedIllust.takeIf { currentRoute is AppRoute.Detail }
    LaunchedEffect(
        state.settings.discordRpcEnabled,
        state.settings.discordToken,
        state.settings.discordApplicationId,
        state.settings.discordRpcShowArtworkDetails,
        state.settings.discordRpcShowButtons,
        currentRoute,
        viewingIllust,
    ) {
        discordRpcManager?.updatePresence(
            settings = state.settings,
            selectedIllust = viewingIllust,
        )
    }

    DisposableEffect(discordRpcManager) {
        onDispose {
            discordRpcManager?.close()
        }
    }

    LaunchedEffect(state.selectedIllust?.id) {
        val selected = state.selectedIllust
        if (selected != null) {
            navigate(AppRoute.Detail(selected.id))
        } else if (backStack.lastOrNull() is AppRoute.Detail) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    LaunchedEffect(
        state.selectedIllust,
        state.relatedIllusts,
        state.relatedIllustsLoaded,
        state.selectedIllustFirstComment,
        state.selectedIllustUser,
    ) {
        state.selectedIllust?.let { illust ->
            detailSnapshots[illust.id] =
                DetailEntrySnapshot(
                    illust = illust,
                    relatedIllusts = state.relatedIllusts,
                    relatedIllustsLoaded = state.relatedIllustsLoaded,
                    firstComment = state.selectedIllustFirstComment,
                    user = state.selectedIllustUser,
                )
        }
    }

    LaunchedEffect(
        state.activeSearchWord,
        state.searchItems,
        state.searchNextUrl,
        state.searchNovelItems,
        state.searchNovelNextUrl,
        state.userSearchItems,
        state.userSearchNextUrl,
        state.searchSelectedTab,
    ) {
        if (state.activeSearchWord.isNotBlank()) {
            searchSnapshots[state.activeSearchWord] =
                SearchEntrySnapshot(
                    query = state.activeSearchWord,
                    searchItems = state.searchItems,
                    searchNextUrl = state.searchNextUrl,
                    searchNovelItems = state.searchNovelItems,
                    searchNovelNextUrl = state.searchNovelNextUrl,
                    userSearchItems = state.userSearchItems,
                    userSearchNextUrl = state.userSearchNextUrl,
                    selectedTab = state.searchSelectedTab,
                )
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.detailNavigationRequests.collect { illustId ->
            navigate(AppRoute.Detail(illustId))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.imageViewerNavigationRequests.collect {
            navigate(AppRoute.ImageViewer)
        }
    }

    // 作品ページから同じユーザーを再び開く場合、下の showUserPage キーの Effect は
    // 3 つとも値が変わらないため発火しない（プロフィール → 作品 → プロフィールで
    // 戻ると showUserPage=true のまま残る）。作品側と同じく明示的な要求を購読する。
    LaunchedEffect(viewModel) {
        viewModel.userNavigationRequests.collect { userId ->
            navigate(AppRoute.UserProfile(userId))
        }
    }

    LaunchedEffect(state.imageViewerIllust?.id, state.imageViewerStartPage) {
        if (state.imageViewerIllust != null) {
            navigate(AppRoute.ImageViewer)
        } else if (backStack.lastOrNull() == AppRoute.ImageViewer) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    LaunchedEffect(state.selectedNovel?.id) {
        if (state.selectedNovel != null) {
            navigate(AppRoute.NovelReader)
        } else if (backStack.lastOrNull() == AppRoute.NovelReader) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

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

    LaunchedEffect(backStack.lastOrNull()) {
        viewModel.setActiveUserProfile((backStack.lastOrNull() as? AppRoute.UserProfile)?.userId)
    }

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

    val preferLowDataImages = remember(context) { context.isActiveNetworkMetered() }
    val platformHapticFeedback = LocalHapticFeedback.current
    val hapticsSupported = remember(context) { isAppHapticsSupported(context) }
    val effectiveHapticMode = effectiveAppHapticMode(state.settings.hapticMode, hapticsSupported)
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
    val selectTab: (AppTab) -> Unit = { tab ->
        val index = tabs.indexOf(tab)
        if (index >= 0) {
            selectedTab = tab
            coroutineScope.launch {
                pagerState.animateScrollToPage(index, animationSpec = tabScrollAnimationSpec)
            }
        }
    }
    // パレットのアクション実行は画面ツリーから切り離したハンドラに委譲する。
    val handlePaletteAction =
        rememberCommandPaletteActionHandler(
            viewModel = viewModel,
            backStack = backStack,
            settings = settings,
            onNavigate = ::navigate,
            onDismissPalette = { showCommandPalette = false },
            onSelectTab = selectTab,
        )

    val isDesktopDevice = remember(context) { DesktopEnvironment.isDesktop(context) }
    val desktopActions =
        if (isDesktopDevice) {
            com.yunfie.illustia.ui.components
                .rememberArtworkDesktopActions(viewModel)
        } else {
            null
        }
    val appStringProvider =
        remember(context) {
            AndroidStringProvider(context).apply {
                AppStrings.install(this)
                RequestErrorStrings.install(this)
            }
        }
    val appHostServices =
        rememberAndroidAppHostServices(
            requestPermission = { type ->
                when (type) {
                    com.yunfie.illustia.PermissionRationaleType.Notification -> {
                        notificationPermissionOrNull()?.let { permissionLauncher.launch(it) }
                    }

                    com.yunfie.illustia.PermissionRationaleType.Storage -> {
                        legacyStoragePermissionOrNull()?.let { permissionLauncher.launch(it) }
                    }
                }
            },
            requestBiometricAuth = { onSuccess -> requestBiometric(context, onSuccess) },
            isBiometricAvailable = { biometricAvailable(context) },
            exitApplication = { (context as? android.app.Activity)?.finish() },
            prefetchImage = { url -> androidPrefetchImage(context, url) },
        )
    val appPlatformScreens = rememberAndroidAppPlatformScreens()

    CompositionLocalProvider(
        LocalAppHostServices provides appHostServices,
        LocalAppIconPainter provides painterResource(R.drawable.splashscreen_logo),
        com.yunfie.illustia.ui.components.LocalArtworkDesktopActions provides desktopActions,
        LocalStringProvider provides appStringProvider,
        LocalTabUiState provides tabUiState,
        LocalFastScrolling provides fastScrollingState,
        LocalPixivImageProxyBaseUrl provides state.settings.pixivImageProxyBaseUrl,
        LocalPreferLowDataImages provides preferLowDataImages,
        com.yunfie.illustia.ui.components.LocalWideColorGamutEnabled provides settings.wideColorGamutEnabled,
        com.yunfie.illustia.ui.components.LocalVelocityLandingPrefetchEnabled provides
            settings.isFeatureEnabled(FeatureFlag.VelocityLandingPrefetch),
        LocalBottomSheetBackgroundColor provides MiuixTheme.colorScheme.surfaceContainerHigh,
        LocalArtworkCardPreferences provides artworkCardPreferences,
        LocalAppHapticMode provides effectiveHapticMode,
        com.yunfie.illustia.ui.components.LocalHardwareBlurSupported provides
            (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S),
        com.yunfie.illustia.ui.components.LocalMiuixGlassEnabled provides
            (settings.isFeatureEnabled(FeatureFlag.MiuixGlass) && !glassCrashDisabled),
        // GlassTopAppBar は MiuixGlass とは独立した専用フラグ。クラッシュ安全装置は
        // MiuixGlass 固有のネイティブクラッシュ対策なので、ここでは適用しない。
        com.yunfie.illustia.ui.components.LocalGlassTopAppBarEnabled provides
            settings.isFeatureEnabled(FeatureFlag.GlassTopAppBar),
        com.yunfie.illustia.ui.components.LocalAppHapticEffect provides
            rememberPlatformHapticAction(),
        com.yunfie.illustia.ui.components.LocalHapticsSupported provides hapticsSupported,
        com.yunfie.illustia.ui.components.LocalDynamicColorAvailable provides
            com.yunfie.illustia.settings
                .isDynamicColorAvailable(),
        com.yunfie.illustia.ui.components.LocalDisplayWideColorGamut provides
            PlatformCapabilities.supportsWideColorGamut(context),
        com.yunfie.illustia.ui.components.LocalIsDesktopEnvironment provides
            DesktopEnvironment.isDesktop(context),
        com.yunfie.illustia.ui.components.LocalTextSharing provides
            remember(context) { { text -> startTextShare(context, text) } },
        com.yunfie.illustia.ui.components.LocalUrlOpener provides
            remember(context) { { url -> openExternalUrl(context, url) } },
        com.yunfie.illustia.ui.components.LocalAppHapticPerformer provides
            com.yunfie.illustia.ui.components
                .AppHapticPerformer(rememberPlatformHapticAction()),
        com.yunfie.illustia.ui.components.LocalBackHandler provides
            remember {
                object : com.yunfie.illustia.ui.components.BackHandlerRegistrar {
                    @Composable
                    override fun Register(
                        enabled: Boolean,
                        onBack: () -> Unit,
                    ) {
                        if (com.yunfie.illustia.platform.PlatformCapabilities
                                .supportsPredictiveBack()
                        ) {
                            return
                        }
                        BackHandler(enabled = enabled) { onBack() }
                    }
                }
            },
        com.yunfie.illustia.ui.components.LocalTransientBackHandler provides
            remember {
                object : com.yunfie.illustia.ui.components.BackHandlerRegistrar {
                    @Composable
                    override fun Register(
                        enabled: Boolean,
                        onBack: () -> Unit,
                    ) {
                        // 予測型戻る端末でも画面内の戻る（入力欄の展開を閉じる等）を効かせる。
                        BackHandler(enabled = enabled) { onBack() }
                    }
                }
            },
        com.yunfie.illustia.ui.components.LocalAvatarImageRenderer provides
            com.yunfie.illustia.ui.components.AvatarImageRenderer { url, contentDescription, modifier, maxDecodeDimensionPx ->
                com.yunfie.illustia.ui.components.CoilPixivImage(
                    url = url,
                    contentDescription = contentDescription,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = modifier,
                    thumbnail = true,
                    maxDecodeDimensionPx = maxDecodeDimensionPx,
                )
            },
        com.yunfie.illustia.ui.components.LocalIllustCardBookmarkButtonRenderer provides
            object : com.yunfie.illustia.ui.components.IllustCardBookmarkButtonRenderer {
                @Composable
                override fun Render(
                    isBookmarked: Boolean,
                    onClick: () -> Unit,
                    modifier: Modifier,
                    onLongClick: (() -> Unit)?,
                    size: androidx.compose.ui.unit.Dp,
                    iconSize: androidx.compose.ui.unit.Dp,
                ) {
                    com.yunfie.illustia.ui.components.BookmarkHeartButton(
                        isBookmarked = isBookmarked,
                        onClick = onClick,
                        modifier = modifier,
                        onLongClick = onLongClick,
                        size = size,
                        iconSize = iconSize,
                    )
                }
            },
        com.yunfie.illustia.ui.components.LocalArtworkCardDecorator provides
            object : com.yunfie.illustia.ui.components.ArtworkCardDecorator {
                @Composable
                override fun decorate(
                    illust: com.yunfie.illustia.models.Illust,
                    modifier: Modifier,
                ): Modifier =
                    com.yunfie.illustia.ui.components
                        .artworkDesktopMenuDecoration(illust, modifier)
            },
        com.yunfie.illustia.ui.components.LocalPixivImageRenderer provides
            com.yunfie.illustia.ui.components.PixivImageRenderer { spec ->
                com.yunfie.illustia.ui.components.CoilPixivImage(
                    url = spec.url,
                    contentDescription = spec.contentDescription,
                    contentScale = spec.contentScale,
                    modifier = spec.modifier,
                    crossfade = spec.crossfade,
                    thumbnail = spec.thumbnail,
                    maxDecodeDimensionPx = spec.maxDecodeDimensionPx,
                    allowRgb565 = spec.allowRgb565,
                    showLoadingSpinner = spec.showLoadingSpinner,
                    placeholderUrl = spec.placeholderUrl,
                    retryToken = spec.retryToken,
                    onSuccess = spec.onSuccess?.let { callback -> { _: android.graphics.Bitmap -> callback() } },
                    onError = spec.onError,
                    onLoadingStateChanged = spec.onLoadingStateChanged,
                )
            },
        com.yunfie.illustia.ui.components.LocalPixivPrefetchRenderer provides
            object : com.yunfie.illustia.ui.components.PixivPrefetchRenderer {
                @androidx.compose.runtime.Composable
                override fun Prefetch(
                    urls: List<String>,
                    limit: Int,
                ) {
                    com.yunfie.illustia.ui.components
                        .CoilPrefetchPixivImages(urls = urls, limit = limit)
                }
            },
        LocalHapticFeedback provides
            if (effectiveHapticMode == AppHapticMode.Off) {
                NoOpHapticFeedback
            } else {
                platformHapticFeedback
            },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .appNavigationScrim()
                    .nestedScroll(scrollRenderingConnection)
                    .then(
                        if (effectiveHapticMode == AppHapticMode.Off) Modifier else Modifier.scrollEndHaptic(),
                    ),
        ) {
            if (showCommandPalette && paletteAvailable) {
                CommandPalette(
                    onDismiss = { showCommandPalette = false },
                    onAction = handlePaletteAction,
                )
            }
            if (!state.privacyLocked || state.isTransitioningToIllustia) {
                RootScaffold(
                    appState = appState,
                    viewModel = viewModel,
                    repository = viewModel.repositoryForUi,
                    platformScreens = appPlatformScreens,
                    backStack = backStack,
                    detailSnapshots = detailSnapshots,
                    searchSnapshots = searchSnapshots,
                    tabs = tabs,
                    visibleTabs = rootVisibleTabs,
                    selectedTab = selectedTab,
                    pagerState = pagerState,
                    visitedTabs = visitedTabs.value,
                    onTabPageVisited = { page -> if (page !in visitedTabs.value) visitedTabs.value = visitedTabs.value + page },
                    homeScrollBehavior = homeScrollBehavior,
                    artworkPopSettling = artworkPopSettling,
                    artworkEnterSettling = artworkEnterSettling,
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
                    searchFocusRequest = searchFocusRequest,
                    onSearchFocusHandled = { searchFocusRequest = 0 },
                    viewerRefreshRequest = viewerRefreshRequest,
                    snackbarHostState = snackbarHostState,
                    isDesktopDevice = isDesktopDevice,
                    onNavigate = ::navigate,
                    onPopRoute = ::popRoute,
                    onSearchTag = ::searchFromDetail,
                    onTabSelected = { index, tab ->
                        if (selectedTab == tab && pagerState.currentPage == index) {
                            tabUiState.requestScrollToTop(tab)
                        } else {
                            selectedTab = tab
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(index, animationSpec = tabScrollAnimationSpec)
                            }
                            if (tab == AppTab.Bookmarks) viewModel.refreshBookmarks()
                        }
                    },
                    onNavigateRailTab = { tab, pageIndex ->
                        viewModel.closeAccountSwitcher()
                        val wasOnMain = backStack.lastOrNull() == AppRoute.Main
                        if (!wasOnMain) {
                            backStack.clear()
                            backStack.add(AppRoute.Main)
                            selectedWatchlistSeriesIds.clear()
                        }
                        if (wasOnMain && selectedTab == tab && pagerState.currentPage == pageIndex) {
                            tabUiState.requestScrollToTop(tab)
                        } else {
                            selectedTab = tab
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(pageIndex, animationSpec = tabScrollAnimationSpec)
                            }
                            if (tab == AppTab.Bookmarks) viewModel.refreshBookmarks()
                        }
                    },
                )
            } else {
                CalculatorScreen(
                    viewModel = viewModel,
                    isTransitioning = false,
                )
            }

            GlobalDownloadProgressBar(
                viewModel = viewModel,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            CenteredErrorMessageEffect(viewModel = viewModel)
        }
    }
}

@Composable
private fun CenteredErrorMessageEffect(viewModel: IllustiaViewModel) {
    val centeredError by viewModel.centeredErrorState.collectAsStateWithLifecycle()
    CenteredErrorOverlay(
        message = centeredError,
        onDismiss = viewModel::clearCenteredError,
    )
}

@Composable
private fun SnackbarMessageEffect(
    viewModel: IllustiaViewModel,
    snackbarHostState: SnackbarHostState,
    currentRoute: NavKey,
) {
    // Collect only the transient message. Reading state.message in IllustiaAppRoot used to
    // invalidate the whole root composition every time a toast/snackbar was queued.
    val message by viewModel.messageState.collectAsStateWithLifecycle()
    val centeredError by viewModel.centeredErrorState.collectAsStateWithLifecycle()
    // 画面遷移で前の画面の通知を持ち越さない。SnackbarHostState は明示的に閉じるまで
    // エントリを保持するため、ルートが変わったら表示中の Snackbar を dismiss する。
    var shownRoute by remember { mutableStateOf(currentRoute) }
    LaunchedEffect(currentRoute) {
        if (shownRoute == currentRoute) return@LaunchedEffect
        shownRoute = currentRoute
        val active = snackbarHostState.newestSnackbarData() ?: return@LaunchedEffect
        active.dismiss()
    }
    LaunchedEffect(message, centeredError) {
        // The centred error already explains the failure. Showing a toast on top of it just
        // duplicates the message in a second place, so drop the queued message.
        if (centeredError != null) {
            if (message != null) viewModel.clearMessage()
            return@LaunchedEffect
        }
        message?.let {
            snackbarHostState.showSnackbar(
                message = it,
                duration = SnackbarDuration.Custom(2400L),
            )
            viewModel.clearMessage()
        }
    }
}

@Composable
private fun GlobalDownloadProgressBar(
    viewModel: IllustiaViewModel,
    modifier: Modifier = Modifier,
) {
    val activeDownloads by viewModel.activeDownloadsState.collectAsStateWithLifecycle()
    if (activeDownloads > 0) {
        LinearProgressIndicator(
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(3.dp),
        )
    }
}
