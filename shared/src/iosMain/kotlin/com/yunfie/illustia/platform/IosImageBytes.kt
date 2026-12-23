package com.yunfie.illustia.platform

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 既定の画像ディスクキャッシュ上限（300MiB）。AppSettings.imageCacheSizeMb の既定と一致。 */
const val DEFAULT_IMAGE_CACHE_BYTES: Long = 300L * 1024L * 1024L

/**
 * iOS のネットワーク画像バイト取得。
 *
 * Compose 側（composeApp/iosMain）は Coil が無く、`NSURLSession`/`NSData` の
 * cinterop オーバーロードが環境で揺れやすいため、`shared` で既に使っている
 * Ktor（Darwin エンジン）で取得して共有する。結果はそのまま Skia でデコードする。
 *
 * 取得したエンコード済みバイトは [IosImageDiskCache] に保存し、再起動後も
 * ネットワークなしで表示できるようにする（Coil のディスクキャッシュ相当）。
 */
internal object IosImageBytesFetcher {
    private val client: HttpClient by lazy {
        HttpClient(Darwin) { expectSuccess = false }
    }

    private val diskCache: IosImageDiskCache by lazy { IosImageDiskCache() }

    /** ディスクキャッシュの上限バイト数。設定の imageCacheSizeMb から設定される。 */
    var maxCacheBytes: Long = DEFAULT_IMAGE_CACHE_BYTES

    suspend fun fetch(url: String): ByteArray {
        diskCache.read(url)?.let { return it }
        val bytes =
            client
                .prepareGet(url) {
                    // pixiv の画像 CDN (i.pximg.net) は Referer が無いと 403 を返す。
                    // Android/Desktop の画像ローダも同じヘッダを付けている。
                    header("Referer", "https://www.pixiv.net/")
                    header("User-Agent", "PixivAndroidApp/6.184.0 (iPhone; Illustia)")
                    timeout {
                        connectTimeoutMillis = 12_000
                        socketTimeoutMillis = 60_000
                    }
                }.execute { response ->
                    if (!response.status.isSuccess()) error("HTTP ${response.status.value} for $url")
                    response.bodyAsBytes()
                }
        withContext(Dispatchers.Default) {
            diskCache.write(url, bytes)
            diskCache.trimTo(maxCacheBytes)
        }
        return bytes
    }
}

/** composeApp から呼ぶ公開入口。 */
suspend fun fetchIosImageBytes(url: String): ByteArray = IosImageBytesFetcher.fetch(url)

/** 設定の imageCacheSizeMb をディスクキャッシュへ反映する。 */
fun configureIosImageDiskCache(maxBytes: Long) {
    IosImageBytesFetcher.maxCacheBytes = maxBytes
}

/** 画像ディスクキャッシュを全削除する。設定の「キャッシュ削除」から呼ぶ。 */
fun clearIosImageDiskCache() {
    IosImageDiskCache().clear()
}
