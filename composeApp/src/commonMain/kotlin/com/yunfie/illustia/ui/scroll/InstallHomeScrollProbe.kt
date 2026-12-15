package com.yunfie.illustia.ui.scroll

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

fun LazyGridState.asScrollPositionProbe(): ScrollPositionProbe =
    ScrollPositionProbe {
        firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0 || isScrollInProgress
    }

fun LazyListState.asScrollPositionProbe(): ScrollPositionProbe =
    ScrollPositionProbe {
        firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0 || isScrollInProgress
    }

/**
 * ホームフィードのグリッド状態を購読側へ接続する。
 * このグリッドが画面から外れたら、参照も初期値に戻す。
 */
@Composable
fun InstallHomeScrollProbe(
    state: LazyGridState,
    onProbeChanged: (ScrollPositionProbe) -> Unit,
) {
    // Feed と Following は同時にコンポーズされる（横スワイプ中）。破棄された側が
    // ScrollPositionProbe.Never を書き戻すと、現役タブのプローブを潰してしまうため、
    // 「自分が今の登録者であるときだけ解除する」調停役を挟む。
    val coordinator = remember(onProbeChanged) { HomeScrollProbeCoordinator(onProbeChanged) }
    DisposableEffect(coordinator, state) {
        val probe = state.asScrollPositionProbe()
        coordinator.install(probe)
        onDispose { coordinator.uninstall(probe) }
    }
}

/**
 * ホームのスクロールプローブ登録を調停する。
 *
 * 最後に [install] されたプローブが現役になる。[uninstall] は自分が現役のときだけ
 * [ScrollPositionProbe.Never] へ戻すので、破棄済みのタブが現役タブの状態を消さない。
 */
class HomeScrollProbeCoordinator(
    private val onProbeChanged: (ScrollPositionProbe) -> Unit,
) {
    private var active: ScrollPositionProbe? = null

    fun install(probe: ScrollPositionProbe) {
        active = probe
        onProbeChanged(probe)
    }

    fun uninstall(probe: ScrollPositionProbe) {
        if (active !== probe) return
        active = null
        onProbeChanged(ScrollPositionProbe.Never)
    }
}
