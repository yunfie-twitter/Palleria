package com.yunfie.illustia.ui.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 隣接タブの入れ子 Pager が端までスワイプされたときの余り（over-scroll）が
 * ルート Pager に伝わってタブが切り替わるバグの回帰防止テスト。
 *
 * RootPagerScrollBarrier は、子 Pager の余った水平デルタ/フリングを握りつぶし、
 * ルート Pager へ一切渡さない（タブはタップでのみ切り替わる）。
 */
class RootPagerScrollBarrierTest {
    @Test
    fun postScrollConsumesHorizontalDeltaAndLeavesVertical() {
        val consumed =
            RootPagerScrollBarrier.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(-40f, 0f),
                source = NestedScrollSource.UserInput,
            )
        assertEquals(-40f, consumed.x)
        assertEquals(0f, consumed.y)
    }

    @Test
    fun postScrollLeavesVerticalScrollingUntouched() {
        val consumed =
            RootPagerScrollBarrier.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, 120f),
                source = NestedScrollSource.UserInput,
            )
        assertEquals(0f, consumed.x)
        assertEquals(0f, consumed.y)
    }

    @Test
    fun postFlingConsumesHorizontalVelocityOnly() {
        val consumed =
            runBlocking {
                RootPagerScrollBarrier.onPostFling(
                    consumed = Velocity.Zero,
                    available = Velocity(1500f, 0f),
                )
            }
        assertEquals(1500f, consumed.x)
        assertEquals(0f, consumed.y)
    }
}
