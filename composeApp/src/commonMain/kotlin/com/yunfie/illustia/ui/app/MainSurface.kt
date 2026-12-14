package com.yunfie.illustia.ui.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.data.IllustiaRepositoryApi
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.msg_double_back_exit
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.ui.components.AppHapticEffect
import com.yunfie.illustia.ui.components.AppNavigationBar
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.components.LocalSystemUiCovered
import com.yunfie.illustia.ui.components.LocalTabPageActive
import com.yunfie.illustia.ui.components.rememberHapticFeedbackAction
import com.yunfie.illustia.ui.screens.AccountSwitchSheet
import com.yunfie.illustia.ui.screens.AppLockScreen
import com.yunfie.illustia.ui.screens.AppLockUnlockActions
import com.yunfie.illustia.ui.screens.BookmarkScreen
import com.yunfie.illustia.ui.screens.CalculatorScreen
import com.yunfie.illustia.ui.screens.HomeScreen
import com.yunfie.illustia.ui.screens.MoreScreen
import com.yunfie.illustia.ui.screens.RankingScreen
import com.yunfie.illustia.ui.screens.SearchScreen
import com.yunfie.illustia.ui.screens.ShortsFeedScreen
import com.yunfie.illustia.visibleWith
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.anim.SinOutEasing
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainSurface(
    appState: IllustiaAppStateBundle,
    searchFocusRequest: Int = 0,
    onSearchFocusHandled: () -> Unit = {},
    viewModel: IllustiaViewModelCore,
    repository: IllustiaRepositoryApi,
    selectedTab: AppTab,
    pagerState: PagerState,
    visitedPages: Set<Int>,
    onPageVisited: (Int) -> Unit,
    homeScrollBehavior: ScrollBehavior,
    onTabSelected: (Int, AppTab) -> Unit,
    onSearch: () -> Unit,
    onOpenNovels: () -> Unit,
    onOpenComments: (Long) -> Unit,
    onOpenWatchlistSeries: (Long) -> Unit,
    onOpenBookmarkTagSort: () -> Unit,
    onNavigateToResults: (String) -> Unit,
) {
    val performHaptic = rememberHapticFeedbackAction()
    val tabs = remember(appState.settings.shortsFeedEnabled, appState.settings.navigationOrder) { mainTabs(appState.settings) }
    val navigationTabs =
        remember(appState.settings.shortsFeedEnabled, appState.settings.navigationOrder, appState.settings.hiddenNavigationTabs) {
            visibleTabs(appState.settings)
        }
    val hostServices = LocalAppHostServices.current
    var lastBackAt by remember { mutableStateOf(0L) }
    var navigationVisible by remember(appState.settings.navigationStyle) { mutableStateOf(true) }
    val navigationScrollConnection =
        remember(appState.settings.navigationStyle) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (appState.settings.navigationStyle == "auto") {
                        if (available.y < -2f) navigationVisible = false
                        if (available.y > 2f) navigationVisible = true
                    }
                    return Offset.Zero
                }
            }
        }
    val doubleBackExitMessage = stringResource(Res.string.msg_double_back_exit)

    LaunchedEffect(selectedTab) {
        if (appState.state.showAccountSwitcher) {
            viewModel.closeAccountSwitcher()
        }
    }

    BackNavigationHandler(enabled = appState.settings.doubleBackToExit) {
        val now = hostServices.elapsedRealtimeMillis()
        if (now - lastBackAt < 1800L) {
            hostServices.exitApplication()
        } else {
            lastBackAt = now
            viewModel.showMessage(doubleBackExitMessage)
        }
    }

    val useNavigationRail = LocalUseNavigationRail.current
    val isBlurEnabled = appState.settings.isFeatureEnabled(FeatureFlag.TopScrollBlur)
    val supportsBlur = hostServices.supportsBackgroundBlur()
    val miuixGlassActive = com.yunfie.illustia.ui.components.LocalMiuixGlassActive
    // GlassTopAppBar 専用フラグだけが有効な場合でも、トップバーのガラスが背後をサンプリング
    // できるよう、共有 backdrop の提供と録画レイヤーを有効にする。
    val glassTopAppBarActive = com.yunfie.illustia.ui.components.LocalGlassTopAppBarActive
    val sharedGlassActive = miuixGlassActive || glassTopAppBarActive
    // ガラス有効時は AppNavHost が全ルート用に provide した backdrop を共有し、録画はこの
    // pager 本体 1 段だけで行う。非ガラス時の TopScrollBlur 用にローカル録画レイヤーも常に確保する
    // （remember を条件付きで呼ばないよう無条件に生成し、共有があればそちらを優先する）。
    val localBackdrop = rememberLayerBackdrop()
    val navBackdrop = com.yunfie.illustia.ui.components.LocalAppBackdrop.current ?: localBackdrop

    CompositionLocalProvider(
        com.yunfie.illustia.ui.components.LocalAppBackdrop provides if (sharedGlassActive) navBackdrop else null,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            AccountSwitchSheet(
                show = appState.state.showAccountSwitcher,
                accounts = appState.state.settings.accounts,
                activeAccountIndex = appState.state.settings.activeAccountIndex,
                viewModel = viewModel,
                onDismiss = viewModel::closeAccountSwitcher,
                onAddAccount = viewModel::openAccountLoginMethod,
            )

            Scaffold(
                modifier = Modifier.nestedScroll(navigationScrollConnection),
                containerColor = MiuixTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    if (!useNavigationRail && !miuixGlassActive && appState.settings.navigationStyle == "standard" && !isBlurEnabled) {
                        // NavigationBar 自身が surfaceContainer を塗るため、外側に背景 Box を重ねると
                        // 画面遷移中にバーの背後へ不透明な色が残る。追加の背景は持たせない。
                        AppNavigationBar(settings = appState.settings) {
                            navigationTabs.forEach { tab ->
                                val pageIndex = tabs.indexOf(tab)
                                NavigationBarItem(
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                    selected = selectedTab == tab,
                                    onClick = {
                                        performHaptic(com.yunfie.illustia.ui.components.AppHapticEffect.Click)
                                        viewModel.closeAccountSwitcher()
                                        onTabSelected(pageIndex, tab)
                                    },
                                    icon = tab.icon,
                                    label = stringResource(tab.labelResId),
                                )
                            }
                        }
                    }
                },
            ) { paddingValues ->
                // ガラス調バー、または標準バーでのブラー有効時は、バーがコンテンツに重なるため
                // 下部パディングを 0 にして本文をバーの下まで伸ばす。
                val overlaysBottomBar =
                    (isBlurEnabled && !useNavigationRail && appState.settings.navigationStyle == "standard") ||
                        (miuixGlassActive && !useNavigationRail)
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(
                                top = paddingValues.calculateTopPadding(),
                                bottom = if (overlaysBottomBar) 0.dp else paddingValues.calculateBottomPadding(),
                                start = paddingValues.calculateStartPadding(LocalLayoutDirection.current),
                                end = paddingValues.calculateEndPadding(LocalLayoutDirection.current),
                            ),
                ) {
                    SystemUiAwareBackdropBox(
                        // タブ画面では、ブラーヘッダー用（TopScrollBlur）またはガラス UI 用に
                        // この pager 本体を唯一の録画レイヤーとして使う。ガラス UI 部品は
                        // LocalAppBackdrop（= navBackdrop）を共有し、追加の録画レイヤーは持たない。
                        enabled = (!useNavigationRail) && ((isBlurEnabled && supportsBlur) || sharedGlassActive),
                        backdrop = navBackdrop,
                        backdropModifier = { Modifier.layerBackdrop(it) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LaunchedEffect(pagerState.currentPage) {
                            onPageVisited(pagerState.currentPage)
                        }
                        // 表示中のページは常にコンポーズ対象にする。visitedPages は Main エントリの
                        // 外で保持しているが、エントリ再生成と pagerState の scrollToPage が競合すると
                        // 「今いるページが未訪問」という状態を経由するため、ここで必ず含めておかないと
                        // 空白の Box が残る。
                        val currentPage = pagerState.currentPage
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 0,
                            // 下部ナビゲーションはタップ操作のみで切り替える。ここをスワイプ可能に
                            // すると、画面内の上部タブ（タイムライン/ブックマーク など）を横スワイプ
                            // したときに下部タブまで同時に動いてしまうため、常に無効化する。
                            userScrollEnabled = false,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(MiuixTheme.colorScheme.surface),
                        ) { page ->
                            // 一度も表示していないタブはコンポーズしない。ルート Pager はスワイプ中
                            // 隣接ページを必ずコンポーズするため、重量級の画面（ネスト Pager や
                            // Grid、ブラー用 backdrop）が同時に 2 つ生きるとスワイプが重くなる。
                            if (page !in visitedPages && page != currentPage) {
                                Box(modifier = Modifier.fillMaxSize())
                                return@HorizontalPager
                            }
                            // ページのスクロール位置（ページ単位）を 1 本の進捗に正規化し、
                            // MIUI 風のフェード＋微スケールを graphicsLayer だけで適用する。
                            // state の読み取りを graphicsLayer 内に閉じ込めることで、
                            // スワイプ中に再コンポーズせず draw 段階だけで補間できる。
                            // アクティブなページかを state のまま配ると Pager 側の再コンポーズで
                            // 全ページが無効化されるため、provider 経由で読ませる。非アクティブな
                            // ページはブラー合成を止め、スワイプ中の負荷を下げる。
                            val pageOffset =
                                remember(page, pagerState) {
                                    derivedStateOf {
                                        (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                    }
                                }
                            val pageModifier =
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val t = tabTransitionFraction(pageOffset.value)
                                        alpha = 1f - t * (1f - TAB_TRANSITION_MIN_ALPHA)
                                        val scale = 1f - t * (1f - TAB_TRANSITION_MIN_SCALE)
                                        scaleX = scale
                                        scaleY = scale
                                    }
                            CompositionLocalProvider(LocalTabPageActive provides { page == pagerState.settledPage }) {
                                // 入れ子 Pager（ホーム/ランキング/ブックマーク）を端までスワイプした
                                // 余りの水平デルタがルート Pager に伝わってタブが勝手に切り替わるのを
                                // 防ぐ。子 Pager とルート Pager の間に挟み、水平成分だけ消費する。
                                Box(modifier = pageModifier.nestedScroll(RootPagerScrollBarrier)) {
                                    when (tabs[page]) {
                                        AppTab.Home -> {
                                            HomeScreen(
                                                items = appState.homeItems,
                                                timelineItems = appState.timelineItems,
                                                loadState = appState.loadState,
                                                timelineLoadState = appState.timelineLoadState,
                                                nextUrl = appState.homeChrome.homeNextUrl,
                                                timelineNextUrl = appState.homeChrome.timelineNextUrl,
                                                settings = appState.settings,
                                                currentAccount = appState.state.currentAccount,
                                                viewModel = viewModel,
                                                scrollBehavior = homeScrollBehavior,
                                                onSearch = onSearch,
                                                onOpenNovels = onOpenNovels,
                                                isHomeRefreshing = appState.homeChrome.isHomeRefreshing,
                                                isHomePaginating = appState.homeChrome.isHomePaginating,
                                                isTimelineRefreshing = appState.homeChrome.isTimelineRefreshing,
                                                isTimelinePaginating = appState.homeChrome.isTimelinePaginating,
                                                isOfflineCached = appState.homeChrome.isOfflineCached,
                                                pendingHomeItemsCount = appState.homeChrome.pendingHomeItemsCount,
                                                initialTab = appState.homeChrome.selectedTab,
                                            )
                                        }

                                        AppTab.Novel -> {
                                            Unit
                                        }

                                        AppTab.Ranking -> {
                                            RankingScreen(
                                                items = appState.rankingItems,
                                                loadState = appState.loadState,
                                                nextUrl = appState.rankingChrome.rankingNextUrl,
                                                mode = appState.rankingChrome.rankingMode,
                                                settings = appState.settings,
                                                viewModel = viewModel,
                                            )
                                        }

                                        AppTab.Bookmarks -> {
                                            BookmarkScreen(
                                                settings = appState.settings,
                                                loadState = appState.loadState,
                                                timelineLoadState = appState.timelineLoadState,
                                                followingUsersLoadState = appState.followingUsersLoadState,
                                                bookmarkItems = appState.bookmarkItems,
                                                bookmarkTag = appState.state.bookmarkTag,
                                                timelineItems = appState.timelineItems,
                                                followingUsers = appState.followingUsers,
                                                chrome = appState.bookmarkChrome,
                                                viewModel = viewModel,
                                                repository = repository,
                                                onOpenWatchlistSeries = onOpenWatchlistSeries,
                                                onOpenBookmarkTagSort = onOpenBookmarkTagSort,
                                            )
                                        }

                                        AppTab.Search -> {
                                            SearchTabContent(
                                                onFocusRequestHandled = onSearchFocusHandled,
                                                focusRequest = if (selectedTab == AppTab.Search) searchFocusRequest else 0,
                                                viewModel = viewModel,
                                                repository = repository,
                                                onNavigateToResults = onNavigateToResults,
                                            )
                                        }

                                        AppTab.ShortsFeed -> {
                                            val shortsFeedItems =
                                                remember(
                                                    appState.state.shortsFeedItems,
                                                    appState.state.mutedIllustsSet,
                                                    appState.state.mutedUsersSet,
                                                    appState.state.mutedTagsSet,
                                                ) {
                                                    appState.state.shortsFeedItems.visibleWith(appState.state)
                                                }
                                            ShortsFeedScreen(
                                                items = shortsFeedItems,
                                                loadState = appState.state.loadState,
                                                currentIllustId = appState.state.shortsFeedCurrentIllustId,
                                                viewModel = viewModel,
                                                onOpenComments = onOpenComments,
                                            )
                                        }

                                        AppTab.More -> {
                                            MoreScreen(
                                                state = appState.state,
                                                viewModel = viewModel,
                                                appInfo = hostServices.appInfo(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!useNavigationRail && !miuixGlassActive && appState.settings.navigationStyle == "standard" && isBlurEnabled) {
                        val surfaceContainer = MiuixTheme.colorScheme.surfaceContainer
                        val outline = MiuixTheme.colorScheme.outline
                        // `enabled` must not depend on SystemUiCovered here: at launch the window has no
                        // focus yet, so toggling the wrapper's modifier remounts the whole bar inside the
                        // splash exit window and shows up as a flash of the navigation bar.
                        SystemUiAwareBackdropBox(
                            enabled = supportsBlur,
                            backdrop = navBackdrop,
                            backdropModifier = {
                                Modifier.progressiveTextureBlur(
                                    backdrop = it,
                                    shape = RectangleShape,
                                    blurRadius = 30f,
                                    gradient = ProgressiveBlur.Bottom,
                                )
                            },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .drawWithContent {
                                        val baseAlpha = if (supportsBlur) 0.72f else 0.92f
                                        drawRect(color = surfaceContainer.copy(alpha = baseAlpha))
                                        val dividerHeightPx = 1.dp.toPx()
                                        drawRect(
                                            color = outline.copy(alpha = 0.08f),
                                            topLeft =
                                                androidx.compose.ui.geometry
                                                    .Offset(0f, 0f),
                                            size =
                                                androidx.compose.ui.geometry
                                                    .Size(size.width, dividerHeightPx),
                                        )
                                        drawContent()
                                    },
                        ) {
                            AppNavigationBar(
                                settings = appState.settings,
                                color = Color.Transparent,
                                showDivider = false,
                            ) {
                                navigationTabs.forEach { tab ->
                                    val pageIndex = tabs.indexOf(tab)
                                    NavigationBarItem(
                                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                        selected = selectedTab == tab,
                                        onClick = {
                                            performHaptic(com.yunfie.illustia.ui.components.AppHapticEffect.Click)
                                            viewModel.closeAccountSwitcher()
                                            onTabSelected(pageIndex, tab)
                                        },
                                        icon = tab.icon,
                                        label = stringResource(tab.labelResId),
                                    )
                                }
                            }
                        }
                    }

                    if (!useNavigationRail && !miuixGlassActive && appState.settings.navigationStyle in setOf("floating", "auto")) {
                        AnimatedVisibility(
                            visible = appState.settings.navigationStyle != "auto" || navigationVisible,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            FloatingNavigationBar(
                                color =
                                    if (isBlurEnabled) {
                                        MiuixTheme.colorScheme.surfaceContainerHigh.copy(
                                            alpha = if (supportsBlur) 0.78f else 0.92f,
                                        )
                                    } else {
                                        MiuixTheme.colorScheme.surfaceContainerHigh
                                    },
                                showDivider = true,
                            ) {
                                navigationTabs.forEach { tab ->
                                    val pageIndex = tabs.indexOf(tab)
                                    FloatingNavigationBarItem(
                                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                        selected = selectedTab == tab,
                                        onClick = {
                                            performHaptic(com.yunfie.illustia.ui.components.AppHapticEffect.Click)
                                            navigationVisible = true
                                            viewModel.closeAccountSwitcher()
                                            onTabSelected(pageIndex, tab)
                                        },
                                        icon = tab.icon,
                                        label = stringResource(tab.labelResId),
                                    )
                                }
                            }
                        }
                    }
                    if (!useNavigationRail && miuixGlassActive) {
                        val glassItems =
                            navigationTabs.map { tab ->
                                top.yukonga.miuix.kmp.glass.GlassNavigationItem(
                                    icon = tab.icon,
                                    label = stringResource(tab.labelResId),
                                    contentDescription = stringResource(tab.labelResId),
                                )
                            }
                        val selectedIndex = navigationTabs.indexOf(selectedTab).coerceAtLeast(0)
                        top.yukonga.miuix.kmp.glass.GlassNavigationBar(
                            items = glassItems,
                            selectedIndex = selectedIndex,
                            onSelect = { index ->
                                val tab = navigationTabs.getOrNull(index) ?: return@GlassNavigationBar
                                val pageIndex = tabs.indexOf(tab)
                                performHaptic(com.yunfie.illustia.ui.components.AppHapticEffect.Click)
                                navigationVisible = true
                                viewModel.closeAccountSwitcher()
                                onTabSelected(pageIndex, tab)
                            },
                            backdrop = navBackdrop,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 12.dp),
                            visible = appState.settings.navigationStyle != "auto" || navigationVisible,
                        )
                    }
                }
            }

            if (appState.state.privacyLocked) {
                CalculatorScreen(
                    viewModel = viewModel,
                    isTransitioning = appState.state.isTransitioningToIllustia,
                )
            } else if (appState.state.appLocked && appState.state.settings.appLockEnabled) {
                AppLockScreen(
                    biometricEnabled = appState.state.settings.biometricEnabled,
                    failCount = appState.state.settings.appLockFailCount,
                    cooldownUntil = appState.state.settings.appLockCooldownUntil,
                    actions = appLockUnlockActions(viewModel, hostServices),
                )
            }
        }
    }
}

/**
 * App Lock 解除画面の操作を ViewModel + ホスト実装（生体認証・時計）から組み立てる。
 */
@Composable
private fun appLockUnlockActions(
    viewModel: IllustiaViewModelCore,
    hostServices: AppHostServices,
): AppLockUnlockActions =
    remember(viewModel, hostServices) {
        object : AppLockUnlockActions {
            override suspend fun verifyPin(pin: String) = viewModel.verifyPin(pin)

            override fun resetLockFailCount() = viewModel.resetLockFailCount()

            override fun recordLockFailure() = viewModel.recordLockFailure()

            override fun confirmUnlock() = viewModel.confirmUnlock()

            override fun openRecoveryWebLogin() = viewModel.openRecoveryWebLogin()

            override fun resetAppFromLock() = viewModel.resetAppFromLock()

            override fun isBiometricAvailable(): Boolean = hostServices.isBiometricAvailable()

            override fun requestBiometricAuth(onSuccess: () -> Unit) = hostServices.requestBiometricAuth(onSuccess)

            override fun elapsedRealtimeMillis(): Long = hostServices.elapsedRealtimeMillis()
        }
    }

/**
 * Keep SystemUI coverage changes local to the backdrop layer. Reading the coverage local in
 * MainSurface invalidated the large tab/pager composition whenever Quick Settings opened or
 * closed, even though the only required change was to stop recording this backdrop.
 */
@Composable
private fun <Backdrop> SystemUiAwareBackdropBox(
    enabled: Boolean,
    backdrop: Backdrop,
    backdropModifier: (Backdrop) -> Modifier,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Keep this state read in a small leaf instead of invalidating MainSurface and its whole
    // tab/pager tree when Quick Settings opens or closes.
    val systemCovered = LocalSystemUiCovered.current
    Box(
        modifier =
            modifier.then(
                if (enabled && !systemCovered) {
                    backdropModifier(backdrop)
                } else {
                    Modifier
                },
            ),
        content = { content() },
    )
}

/**
 * タブ切り替え時の Pager アニメーション。MIUI の標準スプリング（folmeSpring）に合わせる。
 */
val tabScrollAnimationSpec = folmeSpring<Float>(damping = 0.86f, response = 0.32f)

/**
 * Pager のページずれ（ページ単位）を 0..1 の遷移進捗に変換する。
 * 0 が完全に表示中、1 以上は画面外（隣接ページ）。
 * MIUI の SinOut イージングで知覚カーブを揃える。
 */
private fun tabTransitionFraction(offset: Float): Float = SinOutEasing.transform(offset.coerceIn(0f, 1f))

private const val TAB_TRANSITION_MIN_ALPHA = 0.55f
private const val TAB_TRANSITION_MIN_SCALE = 0.94f

@Composable
private fun SearchTabContent(
    focusRequest: Int,
    onFocusRequestHandled: () -> Unit,
    viewModel: IllustiaViewModelCore,
    repository: IllustiaRepositoryApi,
    onNavigateToResults: (String) -> Unit,
) {
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    SearchScreen(
        focusRequest = focusRequest,
        onFocusRequestHandled = onFocusRequestHandled,
        state = searchState,
        viewModel = viewModel,
        repository = repository,
        isResultRoute = false,
        onNavigateToResults = onNavigateToResults,
    )
}
