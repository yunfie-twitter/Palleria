package com.yunfie.illustia

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.yunfie.illustia.models.pixiv.UgoiraPlayback
import com.yunfie.illustia.models.pixiv.normalizedUgoiraDelayMillis
import com.yunfie.illustia.ui.screens.profile.UserProfilePlatform
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.getBytes
import org.jetbrains.skia.Image as SkiaImage

/**
 * iOS 用の [UserProfilePlatform]。
 *
 * Android の `UgoiraArtwork` / Desktop の `DesktopUgoira` に相当する、うごイラのフレーム再生を提供する。
 * フレームは `shared` の [MediaEncoder]（iOS では `IosMediaEncoder`）が既に PNG ファイルとして
 * 書き出しているため、`UgoiraPlaybackFrame.filePath` を読み込んで Skia でデコードし、
 * `delayMillis` 間隔で順送りするだけでよい。
 */
@Composable
internal fun rememberIosUserProfilePlatform(): UserProfilePlatform =
    remember {
        object : UserProfilePlatform {
            @Composable
            override fun UgoiraPlayer(
                previewUrl: String,
                contentDescription: String?,
                loadPlayback: suspend () -> UgoiraPlayback,
                powerSaveEnabled: Boolean,
                isActive: Boolean,
                onTap: () -> Unit,
                modifier: Modifier,
            ) {
                IosUgoira(
                    previewUrl = previewUrl,
                    contentDescription = contentDescription,
                    loadPlayback = loadPlayback,
                    isActive = isActive,
                    powerSaveEnabled = powerSaveEnabled,
                    onTap = onTap,
                    modifier = modifier,
                )
            }

            @Composable
            override fun ViewerUgoira(
                previewUrl: String,
                contentDescription: String,
                loadPlayback: suspend () -> UgoiraPlayback,
                powerSaveEnabled: Boolean,
                onZoomChanged: (Boolean) -> Unit,
                onTap: () -> Unit,
                modifier: Modifier,
            ) {
                // iOS ビューアは共有側でズームを持つため、ここではズーム連動はせず常に再生する。
                androidx.compose.runtime.SideEffect { onZoomChanged(false) }
                IosUgoira(
                    previewUrl = previewUrl,
                    contentDescription = contentDescription,
                    loadPlayback = loadPlayback,
                    isActive = true,
                    powerSaveEnabled = powerSaveEnabled,
                    onTap = onTap,
                    modifier = modifier,
                )
            }
        }
    }

@Composable
private fun IosUgoira(
    previewUrl: String,
    contentDescription: String?,
    loadPlayback: suspend () -> UgoiraPlayback,
    isActive: Boolean,
    powerSaveEnabled: Boolean,
    onTap: () -> Unit,
    modifier: Modifier,
) {
    var playback by remember(previewUrl) { mutableStateOf<UgoiraPlayback?>(null) }
    var frameIndex by remember(previewUrl) { mutableStateOf(0) }
    val proxyBase = com.yunfie.illustia.ui.components.LocalPixivImageProxyBaseUrl.current
    val effectivePreviewUrl =
        remember(previewUrl, proxyBase) {
            com.yunfie.illustia.data
                .proxyPixivImageUrl(previewUrl, proxyBase)
        }

    LaunchedEffect(previewUrl) {
        playback = runCatching { loadPlayback() }.getOrNull()
        frameIndex = 0
    }

    val current = playback
    // 再生データがまだ無い、または省電力/非アクティブで1枚だけなら、プレビュー静止画を出す。
    if (current == null || current.frames.isEmpty() || powerSaveEnabled || (current.frames.size <= 1 || !isActive)) {
        IosRemoteImage(
            url = effectivePreviewUrl,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier =
                modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTap,
                ),
            retryToken = 0,
            showLoadingSpinner = false,
            crossfade = false,
            onSuccess = null,
            onError = null,
            onLoadingStateChanged = null,
        )
        return
    }

    val frames = current.frames
    val safeIndex = frameIndex % frames.size
    val frame = frames[safeIndex]

    LaunchedEffect(frames, isActive, safeIndex) {
        if (!isActive || frames.size <= 1) return@LaunchedEffect
        delay(normalizedUgoiraDelayMillis(frame.delayMillis))
        frameIndex = (safeIndex + 1) % frames.size
    }

    var frameBitmap by remember(frame.filePath) { mutableStateOf<IosFrameCacheEntry?>(null) }
    LaunchedEffect(frame.filePath) {
        frameBitmap = IosUgoiraFrameLoader.load(frame.filePath)
    }

    val bitmap = frameBitmap
    if (bitmap != null) {
        Image(
            bitmap = bitmap.bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier =
                modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTap,
                ),
        )
    } else {
        Box(
            modifier =
                modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTap,
                ),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            IosRemoteImage(
                url = effectivePreviewUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                retryToken = 0,
                showLoadingSpinner = false,
                crossfade = false,
                onSuccess = null,
                onError = null,
                onLoadingStateChanged = null,
            )
        }
    }
}

private class IosFrameCacheEntry(
    val bitmap: ImageBitmap,
)

/**
 * うごイラのフレーム（PNG ファイル）を Skia でデコードするローダ。
 *
 * フレーム数は多くても数十枚程度だが、ファイル読み込み＋デコードは重いので
 * 直近の数枚だけを保持する簡易 LRU を持つ。
 */
private object IosUgoiraFrameLoader {
    private const val MAX_FRAMES = 24

    // load は Main ディスパッチャの LaunchedEffect から呼ばれるため、同期化は不要。
    private val cache = LinkedHashMap<String, ImageBitmap>()

    suspend fun load(path: String): IosFrameCacheEntry? {
        if (path.isBlank()) return null
        cache[path]?.let { return IosFrameCacheEntry(it) }
        val bitmap =
            runCatching {
                withContext(Dispatchers.Default) {
                    val bytes = readBytes(path) ?: return@withContext null
                    SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
                }
            }.getOrNull() ?: return null
        cache[path] = bitmap
        if (cache.size > MAX_FRAMES) {
            val iterator = cache.keys.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        return IosFrameCacheEntry(bitmap)
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun readBytes(path: String): ByteArray? {
        val data: NSData = NSData.dataWithContentsOfFile(path) ?: return null
        val size = data.length.toInt()
        if (size == 0) return ByteArray(0)
        val out = ByteArray(size)
        out.usePinned { pinned -> data.getBytes(pinned.addressOf(0), length = data.length) }
        return out
    }
}
