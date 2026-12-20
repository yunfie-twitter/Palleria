@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yunfie.illustia

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import androidx.navigation3.runtime.NavKey
import com.yunfie.illustia.platform.ComposeStringProvider
import com.yunfie.illustia.platform.IosAppLogger
import com.yunfie.illustia.ui.app.AppRoute
import com.yunfie.illustia.ui.app.DetailEntrySnapshot
import com.yunfie.illustia.ui.app.IllustiaAppStateBundle
import com.yunfie.illustia.ui.app.LocalAppHostServices
import com.yunfie.illustia.ui.app.LocalTabUiState
import com.yunfie.illustia.ui.app.RootScaffold
import com.yunfie.illustia.ui.app.SearchEntrySnapshot
import com.yunfie.illustia.ui.app.TabUiState
import com.yunfie.illustia.ui.app.mainTabs
import com.yunfie.illustia.ui.app.startupTabFor
import com.yunfie.illustia.ui.app.visibleTabs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.getBytes
import platform.Foundation.writeToFile
import platform.Foundation.create
import platform.UIKit.UIViewController
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SnackbarHostState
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

    val hostServices = rememberIosAppHostServices(deps)
    val platformScreens = rememberIosAppPlatformScreens(deps)
    val tabUiState = remember { TabUiState() }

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
                isDesktopDevice = false,
                onNavigate = { route -> backStack.add(route) },
                onPopRoute = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                onSearchTag = { word -> backStack.add(AppRoute.TagSearch(word)) },
                onTabSelected = { index, tab ->
                    selectedTab = tab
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