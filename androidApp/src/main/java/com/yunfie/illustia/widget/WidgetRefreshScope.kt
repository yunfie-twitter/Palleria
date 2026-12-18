package com.yunfie.illustia.widget

import com.yunfie.illustia.isCancellationFailure
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal object WidgetRefreshScope {
    private val exceptionHandler =
        CoroutineExceptionHandler { _, _ -> }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    fun launchSafe(
        tag: String,
        block: suspend () -> Unit,
    ): Job =
        scope.launch {
            runGuarded(tag, block)
        }

    // ウィジェット更新は本プロセスを落としてはいけない。CancellationException だけは
    // 再送出して協調的キャンセルを保ち、それ以外は失敗として記録して握り潰す。
    @Suppress("TooGenericExceptionCaught")
    suspend fun runGuarded(
        tag: String,
        block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (failure: Throwable) {
            if (failure.isCancellationFailure()) throw failure
            runCatching { android.util.Log.w(tag, "Widget refresh failed", failure) }
        }
    }
}
