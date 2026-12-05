package com.yunfie.illustia.platform

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Path.Companion.toPath
import java.io.File

/**
 * デスクトップ用の Coil [ImageLoader]。
 *
 * Pixiv の画像は `Referer` が無いと 403 を返すため、OkHttp のインターセプタで付与する。
 * バックエンドは JVM 向け OkHttp ネットワークフェッチャで、ディスク・メモリキャッシュは
 * `~/.palleria/cache/coil` 配下に置く。
 */
object JvmImageLoader {
    private val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .addInterceptor { chain ->
                val request: Request =
                    chain
                        .request()
                        .newBuilder()
                        .header("Referer", "https://www.pixiv.net/")
                        .header("User-Agent", "PixivAndroidApp/6.184.0 (Android 14; Illustia)")
                        .build()
                chain.proceed(request)
            }.build()
    }

    private val loader: ImageLoader by lazy { create() }

    /** プロセス全体のシングルトンとして登録する。起動時に一度だけ呼ぶ。 */
    fun install() {
        SingletonImageLoader.setSafe { loader }
    }

    /** [url] を先読みする。Coil のメモリキャッシュに載れば十分なので結果は待たない。 */
    fun prefetch(url: String) {
        if (url.isBlank()) return
        loader.enqueue(ImageRequest.Builder(PlatformContext.INSTANCE).data(url).build())
    }

    /** [url] の画像を取得し、AWT のクリップボードへ載せる。 */
    suspend fun copyToClipboard(url: String): Boolean {
        if (url.isBlank()) return false
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).build()
                val bytes =
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        response.body.bytes()
                    } ?: return@runCatching false
                val buffered = javax.imageio.ImageIO.read(bytes.inputStream()) ?: return@runCatching false
                java.awt.Toolkit
                    .getDefaultToolkit()
                    .systemClipboard
                    .setContents(TransferableImage(buffered), null)
                true
            }.getOrDefault(false)
        }
    }

    fun clear() {
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }

    private fun create(): ImageLoader {
        val context: PlatformContext = PlatformContext.INSTANCE
        val cachePath = File(System.getProperty("user.home"), ".palleria/cache/coil").apply { mkdirs() }.absolutePath.toPath()
        return ImageLoader
            .Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache {
                DiskCache
                    .Builder()
                    .directory(cachePath)
                    .maxSizeBytes(512L * 1024 * 1024)
                    .build()
            }.build()
    }
}

/** `TransferableImage` 相当。AWT クリップボードに画像を渡す。 */
private class TransferableImage(
    private val image: java.awt.Image,
) : java.awt.datatransfer.Transferable {
    override fun getTransferDataFlavors(): Array<java.awt.datatransfer.DataFlavor> = arrayOf(java.awt.datatransfer.DataFlavor.imageFlavor)

    override fun isDataFlavorSupported(flavor: java.awt.datatransfer.DataFlavor): Boolean =
        flavor == java.awt.datatransfer.DataFlavor.imageFlavor

    override fun getTransferData(flavor: java.awt.datatransfer.DataFlavor): Any = image
}
