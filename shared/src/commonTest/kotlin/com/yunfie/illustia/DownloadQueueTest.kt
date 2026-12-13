package com.yunfie.illustia

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * H6: ダウンロードキュー id は同一ミリ秒に大量 enqueue しても衝突してはならない。
 */
class DownloadQueueIdTest {
    @Test
    fun idsAreUniqueUnderRapidAllocationInSameMillisecond() {
        val base = 1_700_000_000_000L
        val ids = (0 until 100).map { DownloadQueueId.next(sameMillis = base) }
        assertEquals(100, ids.toSet().size, "同一ミリ秒でも id は一意であること")
    }

    @Test
    fun idsAreStrictlyMonotonic() {
        val base = 1_700_000_000_000L
        val ids = (0 until 10).map { DownloadQueueId.next(sameMillis = base) }
        for (i in 1 until ids.size) {
            assertTrue(ids[i] > ids[i - 1], "id は単調増加であること: ${ids[i - 1]} -> ${ids[i]}")
        }
    }
}

/**
 * H7: キューを上限で切り詰めても、まだ進行中（Waiting/Downloading）のエントリは失わない。
 */
class DownloadQueueLimiterTest {
    private fun entry(
        id: Long,
        status: DownloadQueueStatus,
    ) = DownloadQueueEntry(id = id, title = "t$id", subtitle = "s$id", status = status)

    @Test
    fun trimKeepsAllInProgressEntries() {
        // 新しい順（先頭が最新 id=40）。古い側に進行中 1..5 を置く。
        val entries =
            (40L downTo 1L).map { id ->
                val status = if (id <= 5L) DownloadQueueStatus.Downloading else DownloadQueueStatus.Completed
                entry(id, status)
            }
        val trimmed = DownloadQueueLimiter.trim(entries, limit = 32)
        assertTrue(trimmed.size <= 32)
        val ids = trimmed.map { it.id }.toSet()
        // 新しくない（切り捨て対象になりやすい）進行中 1..5 も必ず残る。
        (1L..5L).forEach { assertTrue(it in ids, "進行中 id=$it が切り捨てられた") }
    }

    @Test
    fun trimKeepsNewestCompletedWhenOverLimit() {
        // キューは新しい順（先頭が最新）で保持される。
        val entries = (40L downTo 1L).map { entry(it, DownloadQueueStatus.Completed) }
        val trimmed = DownloadQueueLimiter.trim(entries, limit = 32)
        assertEquals(32, trimmed.size)
        // 最新 32 件（id 40..9）が残り、古い 1..8 が落ちる。
        assertEquals(40L, trimmed.first().id)
        assertEquals(9L, trimmed.last().id)
    }

    @Test
    fun inProgressBeyondLimitAreStillProtected() {
        // 新しい順（40..1）。最後の 1 件（id=1、最も古い）だけ進行中。
        val entries =
            (40L downTo 1L).map { id ->
                entry(id, if (id == 1L) DownloadQueueStatus.Downloading else DownloadQueueStatus.Completed)
            }
        val trimmed = DownloadQueueLimiter.trim(entries, limit = 10)
        assertTrue(trimmed.any { it.id == 1L }, "進行中エントリは上限超過でも残す")
        assertTrue(trimmed.size <= 10)
    }
}
