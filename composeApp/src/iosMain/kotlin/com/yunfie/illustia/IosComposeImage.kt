package com.yunfie.illustia

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.yunfie.illustia.platform.fetchIosImageBytes
import com.yunfie.illustia.ui.components.LoadingIndicator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage

/**
 * iOS 用のネットワーク画像ローダ。
 *
 * Android は Coil に任せているが、iOS には共有できる画像ローダが無いため、
 * `shared` の Ktor（Darwin）でバイトを取得し、Skia でデコードして [ImageBitmap] に
 * する最小実装を置く。共有 UI は `LocalPixivImageRenderer` 等の契約越しに使う。
 *
 * キャッシュはアクセス順 (LRU) を保ち、合計バイト数が上限を超えたら古いものから追い出す。
 */
internal object IosImageLoader {
    private const val MAX_CACHE_BYTES = 128L * 1024 * 1024

    private class Entry(
        val bitmap: ImageBitmap,
        val bytes: Long,
    )

    // アクセス順 LRU を自前で管理する（Kotlin/Native の LinkedHashMap は final で
    // accessOrder コンストラクタも無いため、サブクラス化できない）。
    private val cache = LinkedHashMap<String, Entry>()

    private var cachedBytes = 0L
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun cached(url: String): ImageBitmap? {
        val entry = cache[url] ?: return null
        // アクセスした要素を末尾へ移して LRU を更新する。
        cache.remove(url)
        cache[url] = entry
        return entry.bitmap
    }

    suspend fun load(url: String): ImageBitmap {
        cached(url)?.let { return it }
        val bytes = fetchIosImageBytes(url)
        return withContext(Dispatchers.Default) {
            val bitmap = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
            put(url, bitmap, bytes.size.toLong())
            bitmap
        }
    }

    private fun put(
        url: String,
        bitmap: ImageBitmap,
        bytes: Long,
    ) {
        // 1 枚だけで上限を超えるような特大画像はキャッシュせず返すだけにする。
        if (bytes > MAX_CACHE_BYTES) return
        cache.remove(url)?.let { cachedBytes -= it.bytes }
        cache[url] = Entry(bitmap, bytes)
        cachedBytes += bytes
        evictIfNeeded()
    }

    private fun evictIfNeeded() {
        val iterator = cache.entries.iterator()
        while (cachedBytes > MAX_CACHE_BYTES && iterator.hasNext()) {
            val entry = iterator.next()
            cachedBytes -= entry.value.bytes
            iterator.remove()
        }
    }

    fun prefetch(url: String) {
        if (url.isBlank() || cached(url) != null) return
        prefetchScope.launch { runCatching { load(url) } }
    }

    /** 画像キャッシュを空にする。設定の「画像キャッシュを削除」から呼ぶ。 */
    fun clear() {
        cache.clear()
        cachedBytes = 0L
    }
}

/** 読み込み中/失敗時に敷く下地色。白い空白を避けるための控えめなグレー。 */
private val ImagePlaceholderColor = Color(0xFF2A2A2E)

/**
 * 共有 UI から `LocalPixivImageRenderer` 経由で呼ばれる描画本体。
 *
 * - 読み込み中はプレースホルダ色（またはスピナー）を敷き、白い空白にしない。
 * - 失敗時はプレースホルダ色のまま留め、`onError` を通知する。
 * - `crossfade` 時はフェードインする。
 */
@Composable
internal fun IosRemoteImage(
    url: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    retryToken: Int,
    showLoadingSpinner: Boolean,
    crossfade: Boolean,
    onSuccess: (() -> Unit)?,
    onError: (() -> Unit)?,
    onLoadingStateChanged: ((Boolean) -> Unit)?,
) {
    var bitmap by remember(url) { mutableStateOf(IosImageLoader.cached(url)) }
    var loading by remember(url) { mutableStateOf(bitmap == null) }
    LaunchedEffect(url, retryToken) {
        if (bitmap != null) {
            loading = false
            return@LaunchedEffect
        }
        if (url.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        onLoadingStateChanged?.invoke(true)
        runCatching { IosImageLoader.load(url) }
            .onSuccess {
                bitmap = it
                onSuccess?.invoke()
            }.onFailure { onError?.invoke() }
        loading = false
        onLoadingStateChanged?.invoke(false)
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(ImagePlaceholderColor),
            contentAlignment = Alignment.Center,
        ) {
            if (loading && showLoadingSpinner) {
                LoadingIndicator(modifier = Modifier.fillMaxSize(0.2f))
            }
        }
    }
}
