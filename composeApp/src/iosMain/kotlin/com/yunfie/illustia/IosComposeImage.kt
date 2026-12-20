@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yunfie.illustia

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.getBytes
import org.jetbrains.skia.Image as SkiaImage

/**
 * iOS 用のネットワーク画像ローダ。
 *
 * Android は Coil に任せているが、iOS には共有できる画像ローダが無いため、
 * `NSURLSession`（標準の URL キャッシュが効く）で取得し、Skia でデコードして
 * [ImageBitmap] にする最小実装を置く。共有 UI は `LocalPixivImageRenderer` 等の
 * 契約越しにこれを使う。
 */
internal object IosImageLoader {
    private val cache = mutableMapOf<String, ImageBitmap>()
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun cached(url: String): ImageBitmap? = cache[url]

    suspend fun load(url: String): ImageBitmap {
        cached(url)?.let { return it }
        val bytes = withContext(Dispatchers.Default) { fetchBytes(url) }
        return withContext(Dispatchers.Default) {
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap().also { cache[url] = it }
        }
    }

    fun prefetch(url: String) {
        if (cached(url) != null) return
        prefetchScope.launch { runCatching { load(url) } }
    }

    // NSURLSession の完了ハンドラ付きオーバーロードは cinterop の解決が環境で揺れるため、
    // 標準の同期 API を Dispatchers.Default 上で呼ぶ。NSURLCache 経由で HTTP キャッシュも効く。
    private fun fetchBytes(url: String): ByteArray {
        val nsUrl = NSURL.URLWithString(url) ?: throw IllegalArgumentException("invalid url: $url")
        val data = NSData.dataWithContentsOfURL(nsUrl) ?: throw RuntimeException("empty response for $url")
        return data.toByteArray()
    }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val out = ByteArray(size)
    out.usePinned { pinned -> getBytes(pinned.addressOf(0), length = length) }
    return out
}

/**
 * 共有 UI から `LocalPixivImageRenderer` 経由で呼ばれる描画本体。
 * 読み込み中は空の Box、成功で [Image]、失敗は [onError] を通知して空のままにする。
 */
@Composable
internal fun IosRemoteImage(
    url: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    retryToken: Int,
    onSuccess: (() -> Unit)?,
    onError: (() -> Unit)?,
    onLoadingStateChanged: ((Boolean) -> Unit)?,
) {
    var bitmap by remember(url) { mutableStateOf(IosImageLoader.cached(url)) }
    LaunchedEffect(url, retryToken) {
        if (bitmap != null) return@LaunchedEffect
        onLoadingStateChanged?.invoke(true)
        runCatching { IosImageLoader.load(url) }
            .onSuccess {
                bitmap = it
                onSuccess?.invoke()
            }.onFailure { onError?.invoke() }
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
        Box(modifier = modifier) {}
    }
}
