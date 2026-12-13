package com.yunfie.illustia.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.yunfie.illustia.platform.currentTimeMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

const val DEFAULT_GRID_BUFFER = 48
const val DEFAULT_LIST_BUFFER = 24
const val AUTO_LOAD_COOLDOWN_MS = 250L
const val AUTO_LOAD_FAILURE_BACKOFF_MS = 3000L
const val AUTO_LOAD_DEBOUNCE_MS = 40L

object AutoLoadMoreThrottle {
    fun calculateDelayMillis(
        now: Long,
        lastRequestTime: Long,
        isSameUrl: Boolean,
        lastRequestFailed: Boolean,
        cooldownMs: Long = AUTO_LOAD_COOLDOWN_MS,
        failureBackoffMs: Long = AUTO_LOAD_FAILURE_BACKOFF_MS,
    ): Long {
        val elapsed = (now - lastRequestTime).coerceAtLeast(0L)
        return when {
            isSameUrl && lastRequestFailed -> (failureBackoffMs - elapsed).coerceAtLeast(0L)
            isSameUrl -> (cooldownMs - elapsed).coerceAtLeast(0L)
            else -> 0L
        }
    }
}

/**
 * ページング発火の状態機械。Compose から切り離してテスト可能にする（M13）。
 * `lastRequestFailed` は「同じ nextUrl で読み込みが終わっても URL が変わらない＝失敗」を表す。
 * 失敗後もバックオフ経過後は再試行できる（永久停止しない）。
 */
class AutoLoadMoreGate {
    private var lastRequestedUrl: String? = null
    private var lastRequestTime: Long = 0L

    var lastRequestFailed: Boolean = false
        private set

    fun reset() {
        lastRequestedUrl = null
        lastRequestTime = 0L
        lastRequestFailed = false
    }

    fun isSameUrl(url: String?): Boolean = url != null && url == lastRequestedUrl

    fun recordRequest(
        now: Long,
        nextUrl: String,
    ) {
        lastRequestedUrl = nextUrl
        lastRequestTime = now
    }

    /** ロード完了時に呼ぶ。nextUrl が変わらなければ失敗とみなす。戻り値は「失敗か否か」。 */
    fun onLoadFinished(nextUrl: String?): Boolean {
        lastRequestFailed = nextUrl != null && nextUrl == lastRequestedUrl
        return lastRequestFailed
    }

    fun isBackingOff(now: Long): Boolean =
        lastRequestFailed &&
            (now - lastRequestTime).coerceAtLeast(0L) < AUTO_LOAD_FAILURE_BACKOFF_MS

    fun requiredDelay(now: Long): Long =
        AutoLoadMoreThrottle.calculateDelayMillis(
            now = now,
            lastRequestTime = lastRequestTime,
            isSameUrl = lastRequestedUrl != null,
            lastRequestFailed = lastRequestFailed,
        )
}

@Composable
fun AutoLoadMoreEffect(
    gridState: LazyGridState,
    enabled: Boolean,
    nextUrl: String?,
    isLoading: Boolean,
    buffer: Int = DEFAULT_GRID_BUFFER,
    onLoadMore: () -> Unit,
) {
    AutoLoadMoreCore(
        enabled = enabled,
        nextUrl = nextUrl,
        isLoading = isLoading,
        buffer = buffer,
        onLoadMore = onLoadMore,
        checkNearBottom = {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleItemIndex >= totalItems - 1 - buffer
        },
    )
}

@Composable
fun AutoLoadMoreEffect(
    listState: LazyListState,
    enabled: Boolean,
    nextUrl: String?,
    isLoading: Boolean,
    buffer: Int = DEFAULT_LIST_BUFFER,
    onLoadMore: () -> Unit,
) {
    AutoLoadMoreCore(
        enabled = enabled,
        nextUrl = nextUrl,
        isLoading = isLoading,
        buffer = buffer,
        onLoadMore = onLoadMore,
        checkNearBottom = {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleItemIndex >= totalItems - 1 - buffer
        },
    )
}

@Composable
private fun AutoLoadMoreCore(
    enabled: Boolean,
    nextUrl: String?,
    isLoading: Boolean,
    buffer: Int,
    onLoadMore: () -> Unit,
    checkNearBottom: () -> Boolean,
) {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentNextUrl by rememberUpdatedState(nextUrl)
    val currentIsLoading by rememberUpdatedState(isLoading)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    // checkNearBottom は呼び出し元の gridState/listState を閉じ込むため、キーに含めると
    // state が切り替わるたびに derivedStateOf を作り直してしまう。最新参照だけ追わせる。
    val currentCheckNearBottom by rememberUpdatedState(checkNearBottom)

    val isNearBottom by remember(buffer) {
        derivedStateOf {
            if (!currentEnabled || currentNextUrl == null || currentIsLoading) return@derivedStateOf false
            currentCheckNearBottom()
        }
    }

    val gate = remember { AutoLoadMoreGate() }
    var wasLoading by remember { mutableStateOf(false) }

    LaunchedEffect(currentIsLoading, currentNextUrl) {
        if (wasLoading && !currentIsLoading) {
            gate.onLoadFinished(currentNextUrl)
        }
        wasLoading = currentIsLoading
    }

    LaunchedEffect(currentEnabled) {
        snapshotFlow {
            currentEnabled && !currentIsLoading && currentNextUrl != null && isNearBottom
        }.distinctUntilChanged()
            .filter { it }
            .collectLatest {
                delay(AUTO_LOAD_DEBOUNCE_MS)

                val targetUrl = currentNextUrl ?: return@collectLatest
                if (!currentEnabled || currentIsLoading) return@collectLatest

                val now = currentTimeMillis()
                val requiredDelay = gate.requiredDelay(now)
                if (requiredDelay > 0) {
                    delay(requiredDelay)
                }

                val canTrigger = currentEnabled && !currentIsLoading
                if (canTrigger && currentNextUrl == targetUrl && currentCheckNearBottom()) {
                    gate.recordRequest(currentTimeMillis(), targetUrl)
                    currentOnLoadMore()
                }
            }
    }
}

@Deprecated("Pass gridState or listState to tie pagination to scroll position instead of eager loading.")
@Composable
fun AutoLoadMoreEffect(
    enabled: Boolean,
    nextUrl: String?,
    isLoading: Boolean,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(enabled, nextUrl, isLoading) {
        if (enabled && nextUrl != null && !isLoading) {
            onLoadMore()
        }
    }
}
