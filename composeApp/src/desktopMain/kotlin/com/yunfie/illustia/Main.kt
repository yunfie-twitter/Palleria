package com.yunfie.illustia

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.navigation3.runtime.NavKey
import com.yunfie.illustia.PermissionRationaleType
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
import com.yunfie.illustia.ui.screens.AboutActions
import com.yunfie.illustia.ui.screens.AboutScreen
import com.yunfie.illustia.ui.screens.DataSettingsScreen
import com.yunfie.illustia.ui.screens.DownloadSettingsScreen
import com.yunfie.illustia.ui.screens.OnboardingActions
import com.yunfie.illustia.ui.screens.OnboardingScreen
import com.yunfie.illustia.ui.screens.ThirdPartyLicenseItem
import com.yunfie.illustia.ui.screens.asDataSettingsActions
import com.yunfie.illustia.ui.screens.asDownloadSettingsActions
import com.yunfie.illustia.ui.screens.asLoginActions
import com.yunfie.illustia.ui.screens.discord.DiscordRpcPlatform
import com.yunfie.illustia.ui.screens.discord.DiscordSettingsScreen
import com.yunfie.illustia.ui.screens.novel.reader.NovelReaderScreen
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SnackbarHostState

fun main() =
    application {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val strings = ComposeStringProvider()
        scope.launch { strings.preload() }
        val deps = JvmViewModelDeps(applicationScope = scope, strings = strings)
        val viewModel = JvmIllustiaViewModel(deps)
        Window(
            onCloseRequest = {
                viewModel.dispose()
                scope.cancel()
                exitApplication()
            },
            title = "Palleria",
        ) {
            App(viewModel, deps)
        }
    }

@Composable
fun App(
    viewModel: JvmIllustiaViewModel,
    deps: JvmViewModelDeps,
) {
    val state by viewModel.uiState.collectAsState()
    val appState = IllustiaAppStateBundle(state)
    val tabs = remember(state.settings.shortsFeedEnabled, state.settings.navigationOrder) { mainTabs(state.settings) }
    val visibleTabs =
        remember(
            state.settings.shortsFeedEnabled,
            state.settings.navigationOrder,
            state.settings.hiddenNavigationTabs,
        ) { visibleTabs(state.settings) }
    val initialTab = remember(state.settings.startupScreen, tabs) { startupTabFor(state.settings.startupScreen, tabs) }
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

    MaterialTheme {
        CompositionLocalProvider(
            LocalAppHostServices provides hostServices,
            LocalTabUiState provides tabUiState,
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
    }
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

    override suspend fun copyImageToClipboard(url: String): Boolean = false

    override suspend fun prefetchImage(url: String) {
        runCatching { deps.imageCache.prefetch(url) }
    }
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
                saveLocation = "",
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
                onShowMessage = {},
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
            ) = Unit

            @Composable
            override fun WallpaperPlaylistSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = Unit

            @Composable
            override fun AppLockSetup(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = Unit
        }
    }
