package com.yunfie.illustia.platform

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess

/**
 * iOS のネットワーク画像バイト取得。
 *
 * Compose 側（composeApp/iosMain）は Coil が無く、`NSURLSession`/`NSData` の
 * cinterop オーバーロードが環境で揺れやすいため、`shared` で既に使っている
 * Ktor（Darwin エンジン）で取得して共有する。結果はそのまま Skia でデコードする。
 */
internal object IosImageBytesFetcher {
    private val client: HttpClient by lazy {
        HttpClient(Darwin) { expectSuccess = false }
    }

    suspend fun fetch(url: String): ByteArray =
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
}

/** composeApp から呼ぶ公開入口。 */
suspend fun fetchIosImageBytes(url: String): ByteArray = IosImageBytesFetcher.fetch(url)
