package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * マウスホイール（トラックパッドのスクロールを含む）の回転速度に応じて、
 * 1 ノッチあたりのスクロール量を増やす「加速度スクロール」を付与する。
 *
 * 高速に回すほど倍率が上がり、手を止めると基準倍率へ戻る。デスクトップ専用で、
 * 他のプラットフォームでは何もしない。
 *
 * 実装は画面ルートの 1 点に付けるだけでアプリ全体に効く。ホイールイベント自体は
 * 消費せずに読むだけ（[pointerInput]）で速度を測り、実際の増幅は
 * `NestedScrollConnection.onPreScroll` でスクロール量を「先取り」して行う。
 * 子のスクロール可能コンテナは `delta - consumed` だけスクロールするため、
 * 逆方向の値を先取りすると 1 回あたりの移動量が増える。
 */
@Composable
actual fun Modifier.wheelAcceleration(): Modifier {
    val multiplier = remember { mutableFloatStateOf(WHEEL_BASE_MULTIPLIER) }
    return this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                var lastTime = 0L
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Scroll) continue
                    val deltaY = event.changes.sumOf { it.scrollDelta.y.toDouble() }.toFloat()
                    if (deltaY == 0f) continue
                    val now = event.changes.first().uptimeMillis
                    val interval = if (lastTime == 0L) Long.MAX_VALUE else now - lastTime
                    lastTime = now
                    multiplier.floatValue = accelerationFor(interval, abs(deltaY))
                }
            }
        }.nestedScroll(
            remember {
                object : NestedScrollConnection {
                    override fun onPreScroll(
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (source != NestedScrollSource.UserInput) return Offset.Zero
                        if (available.y == 0f) return Offset.Zero
                        val factor = multiplier.floatValue
                        if (factor <= WHEEL_BASE_MULTIPLIER) return Offset.Zero
                        // 増幅分を「親が先取りした」ことにして、子には factor 倍を渡す。
                        return Offset(0f, available.y * (1f - factor))
                    }
                }
            },
        )
}

/** ホイール間隔と量から倍率を求める。速いほど大きく、上限で頭打ちにする。 */
private fun accelerationFor(
    intervalMillis: Long,
    notches: Float,
): Float {
    // 連続して回している（間隔が短い）ほど速度を高く評価する。
    val speed =
        when {
            intervalMillis <= WHEEL_FAST_INTERVAL -> 1f
            intervalMillis >= WHEEL_SLOW_INTERVAL -> 0f
            else -> 1f - (intervalMillis - WHEEL_FAST_INTERVAL).toFloat() / (WHEEL_SLOW_INTERVAL - WHEEL_FAST_INTERVAL)
        }
    val perNotch = (notches.coerceIn(1f, WHEEL_MAX_NOTCHES) - 1f) / (WHEEL_MAX_NOTCHES - 1f)
    val intensity = (speed * 0.7f + perNotch * 0.3f).coerceIn(0f, 1f)
    return WHEEL_BASE_MULTIPLIER + (WHEEL_MAX_MULTIPLIER - WHEEL_BASE_MULTIPLIER) * intensity
}

private const val WHEEL_BASE_MULTIPLIER = 1f
private const val WHEEL_MAX_MULTIPLIER = 2.6f
private const val WHEEL_FAST_INTERVAL = 40L
private const val WHEEL_SLOW_INTERVAL = 260L
private const val WHEEL_MAX_NOTCHES = 3f
