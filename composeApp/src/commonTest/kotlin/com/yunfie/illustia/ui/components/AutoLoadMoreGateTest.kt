package com.yunfie.illustia.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * M13: 失敗後に同じ nextUrl で永久にバックオフし続けてページングが止まる問題。
 * 純粋なゲート（AutoLoadMoreGate）に状態遷移を切り出して検証する。
 */
class AutoLoadMoreGateTest {
    @Test
    fun advancesThroughPagesWhenNextUrlChanges() {
        val gate = AutoLoadMoreGate()
        gate.recordRequest(now = 0, nextUrl = "page2")
        assertFalse(gate.onLoadFinished(nextUrl = "page3")) // url が変わった → 成功
        assertFalse(gate.isSameUrl("page3"))
    }

    @Test
    fun backoffAppliesAfterFailedUnchangedUrlLoadThenRecovers() {
        val gate = AutoLoadMoreGate()
        gate.recordRequest(now = 1000, nextUrl = "page2")
        assertTrue(gate.onLoadFinished(nextUrl = "page2")) // 同じ url → 失敗
        assertTrue(gate.isBackingOff(now = 1000))
        assertFalse(gate.isBackingOff(now = 1000 + AUTO_LOAD_FAILURE_BACKOFF_MS + 1))
    }

    @Test
    fun doesNotBlockForeverAfterFailureOnceBackoffElapses() {
        val gate = AutoLoadMoreGate()
        val start = 10_000L
        gate.recordRequest(now = start, nextUrl = "page2")
        gate.onLoadFinished(nextUrl = "page2") // failed
        assertEquals(
            0L,
            AutoLoadMoreThrottle.calculateDelayMillis(
                now = start + AUTO_LOAD_FAILURE_BACKOFF_MS + 10,
                lastRequestTime = start,
                isSameUrl = gate.isSameUrl("page2"),
                lastRequestFailed = gate.lastRequestFailed,
            ),
        )
    }

    @Test
    fun resetClearsStaleRequestTracking() {
        val gate = AutoLoadMoreGate()
        gate.recordRequest(now = 500, nextUrl = "page2")
        gate.onLoadFinished(nextUrl = "page2")
        gate.reset()
        assertFalse(gate.lastRequestFailed)
        assertFalse(gate.isSameUrl("page2"))
    }
}
