package com.yunfie.illustia

import com.yunfie.illustia.platform.currentTimeMillis
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * ダウンロードキュー id の単調増加生成器（H6）。
 *
 * 以前は `currentTimeMillis()` をそのまま id にしていたため、同一ミリ秒に
 * 複数ページを enqueue すると id が衝突し、Compose の `LazyColumn` で
 * 重複 key 例外や状態混線を引き起こしていた。時刻をベースにしつつ
 * 同一ミリ秒では +1 して必ず一意・単調増加にする。
 */
object DownloadQueueId {
    // `@Synchronized` は JVM 専用で Kotlin/Native (iOS) では解決できない。
    // 全ターゲット共通なので atomicfu の可搬モニタを使う。
    private val lock = SynchronizedObject()
    private var last = 0L

    fun next(sameMillis: Long = currentTimeMillis()): Long =
        synchronized(lock) {
            val candidate = if (sameMillis > last) sameMillis else last + 1
            last = candidate
            candidate
        }
}

/**
 * ダウンロードキューのトリミング（H7）。
 *
 * 件数上限を超えたとき、古い完了エントリから捨てる。ただし
 * `Waiting`/`Downloading` の進行中エントリは、上限を超えても失わない
 * （失うと完了通知が届かず進行中バーが残り続ける）。
 */
object DownloadQueueLimiter {
    fun trim(
        entries: List<DownloadQueueEntry>,
        limit: Int,
    ): List<DownloadQueueEntry> {
        if (entries.size <= limit) return entries
        val inProgress = entries.filter { it.status == DownloadQueueStatus.Waiting || it.status == DownloadQueueStatus.Downloading }
        if (inProgress.size >= limit) {
            // 進行中だけで上限以上なら、進行中のみを先頭から上限件残す（古い完了は全部捨てる）。
            return entries.filter { it in inProgress }.take(limit)
        }
        val keepInProgress = inProgress.toSet()
        val slotsForOthers = limit - inProgress.size
        val others = entries.filter { it !in keepInProgress }.take(slotsForOthers)
        // 元の並び順を維持しつつ、進行中 + 残り枠を残す。
        val kept = keepInProgress + others.toSet()
        return entries.filter { it in kept }.take(limit)
    }
}
