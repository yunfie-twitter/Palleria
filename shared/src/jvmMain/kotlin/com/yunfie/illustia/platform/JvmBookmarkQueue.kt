package com.yunfie.illustia.platform

import com.yunfie.illustia.data.JvmIllustiaRepository
import com.yunfie.illustia.models.Restrict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * デスクトップ用のブックマーク切り替えキュー。
 *
 * Android は WorkManager に永続ジョブとして積むが、デスクトップには WorkManager が無い。
 * 代わりに単一のバックグラウンドスコープで直列に送信し、失敗してもリトライはしない
 * （次回の画面操作で楽観的状態が再送される）。
 */
object JvmBookmarkQueue {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var repository: JvmIllustiaRepository? = null

    fun install(repository: JvmIllustiaRepository) {
        this.repository = repository
    }

    fun enqueue(
        illustId: Long,
        bookmarked: Boolean,
        restrict: Restrict,
        tags: List<String>,
    ) {
        val repo = repository ?: return
        scope.launch {
            runCatching { repo.setBookmarkState(illustId, bookmarked, restrict, tags) }
        }
    }
}
