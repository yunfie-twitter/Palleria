package com.yunfie.illustia

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.navigation3.runtime.NavKey
import com.yunfie.illustia.data.pixivLoginCodeOrNull
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.NovelTextContent
import com.yunfie.illustia.platform.AppInfo
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.platform.ComposeStringProvider
import com.yunfie.illustia.platform.DocumentIo
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.ui.app.AppHostServices
import com.yunfie.illustia.ui.app.AppPlatformScreens
import com.yunfie.illustia.ui.app.AppRoute
import com.yunfie.illustia.ui.app.AppTab
import com.yunfie.illustia.ui.app.DetailEntrySnapshot
import com.yunfie.illustia.ui.app.IllustiaAppStateBundle
import com.yunfie.illustia.ui.app.LocalAppHostServices
import com.yunfie.illustia.ui.app.LocalAppIconPainter
import com.yunfie.illustia.ui.app.LocalTabUiState
import com.yunfie.illustia.ui.app.NoOpUserProfilePlatform
import com.yunfie.illustia.ui.app.RootScaffold
import com.yunfie.illustia.ui.app.SearchEntrySnapshot
import com.yunfie.illustia.ui.app.TabUiState
import com.yunfie.illustia.ui.app.mainTabs
import com.yunfie.illustia.ui.app.startupTabFor
import com.yunfie.illustia.ui.app.visibleTabs
import com.yunfie.illustia.ui.components.AppDialog
import com.yunfie.illustia.ui.screens.AboutActions
import com.yunfie.illustia.ui.screens.AboutScreen
import com.yunfie.illustia.ui.screens.AppLockSetupScreen
import com.yunfie.illustia.ui.screens.DataSettingsScreen
import com.yunfie.illustia.ui.screens.DownloadSettingsScreen
import com.yunfie.illustia.ui.screens.OnboardingActions
import com.yunfie.illustia.ui.screens.OnboardingScreen
import com.yunfie.illustia.ui.screens.ThirdPartyLicenseItem
import com.yunfie.illustia.ui.screens.UpdateSettingsScreen
import com.yunfie.illustia.ui.screens.WallpaperPlaylistSettingsScreen
import com.yunfie.illustia.ui.screens.asDataSettingsActions
import com.yunfie.illustia.ui.screens.asDownloadSettingsActions
import com.yunfie.illustia.ui.screens.asLoginActions
import com.yunfie.illustia.ui.screens.discord.DiscordRpcPlatform
import com.yunfie.illustia.ui.screens.discord.DiscordSettingsScreen
import com.yunfie.illustia.ui.screens.novel.reader.NovelReaderScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.VerticalDivider
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.window.MiuixWindow
import top.yukonga.miuix.kmp.window.MiuixWindowProperties
import top.yukonga.miuix.kmp.window.WindowDraggableArea
import top.yukonga.miuix.kmp.window.defaultCaptionBarHeight
import java.io.File

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun main() {
    // Linux では AWT/Swing の GUI が必須。ヘッドレス環境で起動されても描画できるよう明示する。
    System.setProperty("java.awt.headless", "false")
    application {
        // application {} の本文は再コンポーズされ得るため、ViewModel とスコープは remember で保持する。
        val env =
            remember {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
                val strings = ComposeStringProvider()
                com.yunfie.illustia.platform.AppStrings
                    .install(strings)
                com.yunfie.illustia.data.RequestErrorStrings
                    .install(strings)
                scope.launch { strings.preload() }
                com.yunfie.illustia.platform.JvmImageLoader
                    .install()
                val deps = JvmViewModelDeps(applicationScope = scope, strings = strings)
                DesktopAppEnv(scope, deps, JvmIllustiaViewModel(deps))
            }
        // ウィンドウ装飾（キャプションバー・角丸）が miuix テーマの色を使うため、
        // ウィンドウ自体をテーマで包む。
        val state by env.viewModel.uiState.collectAsState()
        DesktopTheme(state.settings) {
            MiuixWindow(
                onCloseRequest = {
                    env.viewModel.dispose()
                    env.scope.cancel()
                    exitApplication()
                },
                title = "Palleria",
                state = rememberWindowState(width = 1280.dp, height = 860.dp),
                properties = MiuixWindowProperties.default(minSize = DpSize(480.dp, 360.dp)),
            ) {
                Column(Modifier.fillMaxSize()) {
                    // キャプションバー。ナビゲーションレールがあるときは、その真上を
                    // レールと同じ色で塗ってウィンドウバーと一体に見せる。
                    WindowCaptionStrip(
                        showNavigationRail = state.settingsLoaded && state.settings.refreshToken.isNotBlank(),
                    )
                    Box(Modifier.weight(1f)) { App(env.viewModel, env.deps) }
                }
            }
        }
    }
}

private class DesktopAppEnv(
    val scope: CoroutineScope,
    val deps: JvmViewModelDeps,
    val viewModel: JvmIllustiaViewModel,
)

/**
 * miuix-window のキャプションバー。ナビゲーションレールが表示されているときは、
 * レール幅ぶんだけ左側をレールと同じ色で塗り、ウィンドウバーとレールを連続して見せる。
 */
@Composable
private fun WindowCaptionStrip(showNavigationRail: Boolean) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(defaultCaptionBarHeight()),
    ) {
        if (showNavigationRail) {
            Box(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .width(NavigationRailDefaults.MinWidth),
            ) {
                Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surfaceContainer))
                VerticalDivider(modifier = Modifier.align(Alignment.CenterEnd))
            }
        }
        // キャプションバー全体をドラッグ領域にする（ボタン類は miuix-window 側が優先）。
        WindowDraggableArea(modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun App(
    viewModel: JvmIllustiaViewModel,
    deps: JvmViewModelDeps,
) {
    val state by viewModel.uiState.collectAsState()
    val appState = IllustiaAppStateBundle(state)
    val settings = state.settings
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
    val selectedWatchlistSeriesIds = remember { mutableStateListOf<Long>() }
    var selectedCommentTarget by remember { mutableStateOf<Pair<Long, com.yunfie.illustia.data.pixiv.CommentArtworkType>?>(null) }

    val hostServices = rememberDesktopAppHostServices(deps)
    val platformScreens = rememberDesktopAppPlatformScreens(deps)
    val tabUiState = remember { TabUiState() }
    val coroutineScope = rememberCoroutineScope()

    // 未ログインならオンボーディング（ログイン）へ、ログイン済みなら本編へ。
    LaunchedEffect(state.settingsLoaded, state.settings.refreshToken) {
        if (!state.settingsLoaded) return@LaunchedEffect
        if (state.settings.refreshToken.isNotBlank()) {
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

    // Pager の確定ページと選択タブを同期する（クリック・スワイプ両対応）。
    LaunchedEffect(pagerState.settledPage, tabs) {
        val tab = tabs.getOrNull(pagerState.settledPage) ?: tabs.firstOrNull() ?: initialTab
        selectedTab = tab
        tabUiState.activeTab = tab
    }

    // ショートフィードのタブに入るたびに並びを作り直す（Android 版と同じ）。
    var previousTab by remember { mutableStateOf<AppTab?>(null) }
    LaunchedEffect(selectedTab) {
        if (selectedTab == AppTab.ShortsFeed && previousTab != AppTab.ShortsFeed) {
            viewModel.refreshShortsFeed()
        }
        previousTab = selectedTab
    }

    // Web ログインはブラウザを開き、戻ってきたコールバック URL を貼り付けて完了する。
    LaunchedEffect(state.webLoginRequest) {
        val request = state.webLoginRequest ?: return@LaunchedEffect
        openInBrowser(request.authorizationUrl)
    }

    // カードのタップはコールバック内で直接プッシュし、状態の往復を待たない。
    androidx.compose.runtime.SideEffect {
        viewModel.detailNavigator = { illustId -> backStack.add(AppRoute.Detail(illustId)) }
    }
    androidx.compose.runtime.DisposableEffect(viewModel) {
        onDispose { viewModel.detailNavigator = null }
    }
    LaunchedEffect(viewModel) {
        viewModel.detailNavigationRequests.collect { illustId -> backStack.add(AppRoute.Detail(illustId)) }
    }
    LaunchedEffect(viewModel) {
        viewModel.userNavigationRequests.collect { userId -> backStack.add(AppRoute.UserProfile(userId)) }
    }
    LaunchedEffect(state.imageViewerIllust?.id, state.imageViewerStartPage) {
        if (state.imageViewerIllust != null) {
            if (backStack.lastOrNull() != AppRoute.ImageViewer) backStack.add(AppRoute.ImageViewer)
        } else if (backStack.lastOrNull() == AppRoute.ImageViewer) {
            backStack.removeAt(backStack.lastIndex)
        }
    }
    LaunchedEffect(state.selectedNovel?.id) {
        if (state.selectedNovel != null) {
            if (backStack.lastOrNull() != AppRoute.NovelReader) backStack.add(AppRoute.NovelReader)
        } else if (backStack.lastOrNull() == AppRoute.NovelReader) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navigationRequests.collect { request ->
            val route: AppRoute =
                when (request) {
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
            if (backStack.lastOrNull() != route) backStack.add(route)
        }
    }
    LaunchedEffect(state.selectedIllust?.id) {
        if (state.selectedIllust == null && backStack.lastOrNull() is AppRoute.Detail) {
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

    SnackbarMessageEffect(viewModel, snackbarHostState, backStack.lastOrNull())

    CompositionLocalProvider(
        LocalAppHostServices provides hostServices,
        LocalTabUiState provides tabUiState,
    ) {
        ProvideDesktopPlatform(
            viewModel = viewModel,
            proxyBaseUrl = settings.pixivImageProxyBaseUrl,
            strings = deps.strings,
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
                searchFocusRequest = 0,
                onSearchFocusHandled = {},
                viewerRefreshRequest = 0,
                snackbarHostState = snackbarHostState,
                isDesktopDevice = true,
                onNavigate = { route -> backStack.add(route) },
                onPopRoute = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                onSearchTag = { word -> backStack.add(AppRoute.TagSearch(word)) },
                onTabSelected = { index, tab ->
                    selectedTab = tab
                    if (index !in visitedTabs.value) visitedTabs.value = visitedTabs.value + index
                    coroutineScope.launch { pagerState.animateScrollToPage(index) }
                },
                onNavigateRailTab = { tab, index ->
                    if (backStack.lastOrNull() != AppRoute.Main) {
                        backStack.clear()
                        backStack.add(AppRoute.Main)
                        selectedWatchlistSeriesIds.clear()
                    }
                    selectedTab = tab
                    if (index !in visitedTabs.value) visitedTabs.value = visitedTabs.value + index
                    coroutineScope.launch { pagerState.animateScrollToPage(index) }
                },
            )
        }
        CenteredErrorMessageEffect(viewModel)
        if (state.webLoginRequest != null) {
            DesktopWebLoginDialog(
                onDismiss = viewModel::closeWebLogin,
                onComplete = { code -> viewModel.completeWebLogin(code) },
            )
        }
    }
}

private fun openInBrowser(url: String) {
    runCatching {
        val desktop = java.awt.Desktop.getDesktop()
        if (desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
            desktop.browse(java.net.URI(url))
        }
    }
}

@Composable
private fun SnackbarMessageEffect(
    viewModel: JvmIllustiaViewModel,
    snackbarHostState: SnackbarHostState,
    currentRoute: NavKey?,
) {
    val message by viewModel.messageState.collectAsState()
    val centeredError by viewModel.centeredErrorState.collectAsState()
    LaunchedEffect(message, centeredError) {
        if (centeredError != null) {
            if (message != null) viewModel.clearMessage()
            return@LaunchedEffect
        }
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
}

@Composable
private fun CenteredErrorMessageEffect(viewModel: JvmIllustiaViewModel) {
    val centeredError by viewModel.centeredErrorState.collectAsState()
    com.yunfie.illustia.ui.components.CenteredErrorOverlay(
        message = centeredError,
        onDismiss = viewModel::clearCenteredError,
    )
}

/**
 * デスクトップの Web ログイン。
 *
 * Custom Tabs が無いため、ブラウザで開いたのち、リダイレクト先 URL に含まれる `code=` を
 * 貼り付けて完了する。コールバック URL 全体を貼れば [pixivLoginCodeOrNull] で抽出する。
 */
@Composable
private fun DesktopWebLoginDialog(
    onDismiss: () -> Unit,
    onComplete: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val clipboard =
        java.awt.Toolkit
            .getDefaultToolkit()
            .systemClipboard
    AppDialog(
        show = true,
        title = "Pixiv ログイン",
        summary = "ブラウザでログインし、リダイレクト先 URL を貼り付けてください。",
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = input,
                onValueChange = { input = it },
                label = "コールバック URL または code",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        runCatching {
                            if (clipboard.isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.stringFlavor)) {
                                input = clipboard.getData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String ?: ""
                            }
                        }
                    },
                ) { Text("貼り付け") }
                Button(
                    onClick = {
                        val code = pixivLoginCodeOrNull(input.trim()) ?: input.trim()
                        if (code.isNotBlank()) {
                            onComplete(code)
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text("ログイン") }
            }
        }
    }
}

/** デスクトップのテーマ。設定のライト / ダーク / システムに追従する Miuix テーマ。 */
@Composable
private fun DesktopTheme(
    settings: AppSettings,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val mode =
        when (settings.themeMode) {
            "light" -> ColorSchemeMode.Light
            "dark" -> ColorSchemeMode.Dark
            else -> if (systemDark) ColorSchemeMode.Dark else ColorSchemeMode.Light
        }
    val controller = remember(mode) { ThemeController(colorSchemeMode = mode) }
    MiuixTheme(controller = controller) { content() }
}

@Composable
fun rememberDesktopAppHostServices(deps: JvmViewModelDeps): AppHostServices = remember(deps) { DesktopAppHostServices(deps) }

private class DesktopAppHostServices(
    private val deps: JvmViewModelDeps,
) : AppHostServices {
    override fun appInfo(): AppInfo = deps.appInfo

    override fun appServices(): AppServices = deps.appServices

    override fun supportsRichAnimations(): Boolean = true

    override fun supportsBackgroundBlur(): Boolean = true

    override fun exitApplication() = Unit

    override fun elapsedRealtimeMillis(): Long = deps.clock.elapsedRealtimeMillis()

    override fun isBiometricAvailable(): Boolean = false

    override fun requestBiometricAuth(onSuccess: () -> Unit) = Unit

    override fun requestPermission(type: PermissionRationaleType) = Unit

    override suspend fun copyImageToClipboard(url: String): Boolean =
        runCatching {
            com.yunfie.illustia.platform.JvmImageLoader
                .copyToClipboard(url)
        }.getOrDefault(false)

    override suspend fun prefetchImage(url: String) {
        runCatching { deps.imageCache.prefetch(url) }
    }

    @androidx.compose.runtime.Composable
    override fun userProfilePlatform(): com.yunfie.illustia.ui.screens.profile.UserProfilePlatform = rememberDesktopUserProfilePlatform()
}

private object DesktopDiscordRpcPlatform : DiscordRpcPlatform {
    override val defaultApplicationId: String = ""

    override val diagnostics: StateFlow<List<String>> = MutableStateFlow(emptyList())

    override fun isSupported(): Boolean = false

    override fun clearDiagnostics() = Unit
}

private class DesktopBackupHost(
    private val documentIo: DocumentIo,
) {
    private val path = File(System.getProperty("user.home"), ".palleria/backup.json").absolutePath

    fun export(settings: AppSettings) {
        runCatching { documentIo.export(path, settings) }
    }

    fun requestImport(onPicked: (String) -> Unit) {
        onPicked(path)
    }
}

@Composable
fun rememberDesktopAppPlatformScreens(deps: JvmViewModelDeps): AppPlatformScreens =
    remember(deps) {
        object : AppPlatformScreens {
            @Composable
            override fun DataSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) {
                var pendingImportUri by remember { mutableStateOf<String?>(null) }
                val host = remember(deps) { DesktopBackupHost(deps.documentIo) }
                DataSettingsScreen(
                    settings = settings,
                    viewModel = viewModel.asDataSettingsActions(),
                    onBack = onBack,
                    onExportData = { host.export(settings) },
                    onImportData = { host.requestImport { uri -> pendingImportUri = uri } },
                    importUri = pendingImportUri,
                    onImportConfirmed = { pendingImportUri = null },
                    onImportDismissed = { pendingImportUri = null },
                )
            }

            @Composable
            override fun DownloadSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = DownloadSettingsScreen(
                settings = settings,
                viewModel = viewModel.asDownloadSettingsActions(),
                onBack = onBack,
                saveLocation = File(System.getProperty("user.home"), "Palleria/Downloads").absolutePath,
                onPickSaveLocation = {},
            )

            @Composable
            override fun Onboarding(
                viewModel: IllustiaViewModelCore,
                onRefreshTokenLogin: () -> Unit,
                showTokenLogin: Boolean,
                onTokenLoginDismiss: () -> Unit,
            ) {
                val state by viewModel.uiState.collectAsState()
                val logo = LocalAppIconPainter.current ?: ColorPainter(Color.Transparent)
                val actions =
                    remember(viewModel) {
                        object : OnboardingActions {
                            override fun completeOnboardingSetup() = viewModel.completeOnboardingSetup()

                            override fun updateAppLanguage(value: String) = viewModel.updateAppLanguage(value)

                            override fun updatePixivImageProxyBaseUrl(url: String) = viewModel.updatePixivImageProxyBaseUrl(url)

                            override fun updatePixivNetworkMode(mode: String) = viewModel.updatePixivNetworkMode(mode)
                        }
                    }
                OnboardingScreen(
                    state = state,
                    actions = actions,
                    loginActions = viewModel.asLoginActions(),
                    appLogo = logo,
                    onRefreshTokenLogin = onRefreshTokenLogin,
                    showTokenLogin = showTokenLogin,
                    onTokenLoginDismiss = onTokenLoginDismiss,
                )
            }

            @Composable
            override fun NovelReader(
                novel: NovelPreview?,
                text: NovelTextContent?,
                loadState: LoadState,
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
                onRetry: () -> Unit,
            ) = NovelReaderScreen(
                novel = novel,
                text = text,
                loadState = loadState,
                settings = settings,
                viewModel = viewModel,
                platform = NoOpUserProfilePlatform,
                tts = null,
                onBack = onBack,
                onRetry = onRetry,
            )

            @Composable
            override fun DiscordLogin(
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = Unit

            @Composable
            override fun DiscordSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
                onOpenDiscordLogin: () -> Unit,
            ) = DiscordSettingsScreen(
                settings = settings,
                viewModel = viewModel,
                platform = DesktopDiscordRpcPlatform,
                onBack = onBack,
                onOpenDiscordLogin = {},
                onShowMessage = { viewModel.showMessage(it) },
            )

            @Composable
            override fun About(
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) {
                val updateState by viewModel.updateCheckState.collectAsState()
                val actions =
                    remember(viewModel, deps) {
                        object : AboutActions {
                            override fun checkForUpdates(silent: Boolean) = viewModel.checkForUpdates(silent)

                            override fun downloadUpdate(release: com.yunfie.illustia.updater.AppReleaseInfo) =
                                viewModel.downloadUpdate(release)

                            override fun cancelDownloadUpdate() = viewModel.cancelDownloadUpdate()

                            override fun installUpdate(apkPath: String) = Unit

                            override fun appVersion(): String? = deps.appInfo.versionName()

                            override fun readThirdPartyLicenses(): List<ThirdPartyLicenseItem> = emptyList()
                        }
                    }
                AboutScreen(
                    updateState = updateState,
                    actions = actions,
                    appIcon = ColorPainter(Color.Transparent),
                    onBack = onBack,
                    supportsSelfUpdate = deps.appInfo.supportsSelfUpdate(),
                )
            }

            @Composable
            override fun UpdateSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = UpdateSettingsScreen(
                settings = settings,
                shizukuState =
                    com.yunfie.illustia.ui.screens
                        .ShizukuInstallState(),
                actions =
                    remember(viewModel) {
                        object : com.yunfie.illustia.ui.screens.UpdateSettingsActions {
                            override fun updateInstallMethod(value: String) =
                                viewModel.updateUpdateInstallMethod(
                                    com.yunfie.illustia.updater.UpdateInstallMethod
                                        .fromValue(value),
                                )

                            override fun updateIncludePrereleaseUpdates(enabled: Boolean) =
                                viewModel.updateIncludePrereleaseUpdates(enabled)

                            override fun updateNotifyNewVersion(enabled: Boolean) = viewModel.updateNotifyNewVersion(enabled)

                            override fun updateCheckUpdatesInBackground(enabled: Boolean) =
                                viewModel.updateCheckUpdatesInBackground(enabled)

                            override fun updateAutoDownloadUpdates(enabled: Boolean) = viewModel.updateAutoDownloadUpdates(enabled)

                            override fun updateAutoDownloadWifiOnly(enabled: Boolean) = viewModel.updateAutoDownloadWifiOnly(enabled)

                            override fun updateAutoCheckUpdateOnStartup(enabled: Boolean) =
                                viewModel.updateAutoCheckUpdateOnStartup(enabled)

                            override fun requestShizukuPermission() = Unit

                            override fun openShizukuApp() = Unit

                            override fun installMethodOptions(): List<String> =
                                listOf(deps.strings.get(com.yunfie.illustia.platform.StringKey.UpdateMethodStandard))
                        }
                    },
                onBack = onBack,
            )

            @Composable
            override fun WallpaperPlaylistSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = WallpaperPlaylistSettingsScreen(
                actions =
                    remember(viewModel, settings) {
                        object : com.yunfie.illustia.ui.screens.WallpaperPlaylistActions {
                            override val settings: AppSettings = settings

                            override fun isLiveWallpaperSupported(): Boolean = false

                            override fun updateWallpaperPlaylistEnabled(enabled: Boolean) =
                                viewModel.updateWallpaperPlaylistEnabled(enabled)

                            override fun updateLiveWallpaperSource(value: String) = viewModel.updateLiveWallpaperSource(value)

                            override fun updateLiveWallpaperSourceFolder(folder: String) = viewModel.updateLiveWallpaperSourceFolder(folder)

                            override fun updateLiveWallpaperChangeMode(value: String) = viewModel.updateLiveWallpaperChangeMode(value)

                            override fun updateLiveWallpaperIntervalMinutes(minutes: Int) =
                                viewModel.updateLiveWallpaperIntervalMinutes(minutes)

                            override fun updateLiveWallpaperOrder(value: String) = viewModel.updateLiveWallpaperOrder(value)

                            override fun updateLiveWallpaperScaleMode(value: String) = viewModel.updateLiveWallpaperScaleMode(value)

                            override fun updateLiveWallpaperBackground(value: String) = viewModel.updateLiveWallpaperBackground(value)

                            override fun updateLiveWallpaperCrossfade(enabled: Boolean) = viewModel.updateLiveWallpaperCrossfade(enabled)

                            override fun updateLiveWallpaperExcludeSensitive(enabled: Boolean) =
                                viewModel.updateLiveWallpaperExcludeSensitive(enabled)

                            override fun folderLabel(folder: String): String = folder

                            override fun pickSourceFolder() = Unit

                            override fun showMessage(message: String) = viewModel.showMessage(message)

                            override fun openLiveWallpaperPreview() = Unit
                        }
                    },
                onBack = onBack,
            )

            @Composable
            override fun AppLockSetup(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = AppLockSetupScreen(
                settings = settings,
                actions =
                    remember(viewModel) {
                        object : com.yunfie.illustia.ui.screens.AppLockActions {
                            override suspend fun verifyPin(pin: String): Boolean = viewModel.verifyPin(pin)

                            override fun resetLockFailCount() = viewModel.resetLockFailCount()

                            override fun recordLockFailure() = viewModel.recordLockFailure()

                            override fun disableAppLock() = viewModel.disableAppLock()

                            override fun updateBiometricEnabled(enabled: Boolean) = viewModel.updateBiometricEnabled(enabled)

                            override fun updateAppLockTiming(value: String) = viewModel.updateAppLockTiming(value)

                            override fun openAppLockPinEntry() = viewModel.openAppLockPinEntry()
                        }
                    },
                onBack = onBack,
                requestBiometricAuth = { onSuccess, _ -> onSuccess() },
                elapsedRealtimeMillis = { deps.clock.elapsedRealtimeMillis() },
            )
        }
    }
