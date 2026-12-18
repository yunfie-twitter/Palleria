package com.yunfie.illustia.data

import io.ktor.client.HttpClient
import okhttp3.OkHttpClient

/**
 * Pixiv API 用クライアントの寿命管理。
 *
 * [createKtorPixivClient] は OkHttp を `preconfigured` として Ktor に橋渡しするが、Ktor の
 * OkHttp エンジンは呼び出し側が渡した OkHttp の所有権を取らないため、`HttpClient.close()` だけでは
 * OkHttp の Dispatcher スレッドと ConnectionPool が残る。両方を明示的に閉じるためにここで保持する。
 */
internal class DisposableApiClient(
    val httpClient: HttpClient,
    private val okHttpClient: OkHttpClient,
) : AutoCloseable {
    override fun close() {
        runCatching { httpClient.close() }
        runCatching { httpClient.engine.close() }
        runCatching { okHttpClient.dispatcher.executorService.shutdown() }
        runCatching { okHttpClient.connectionPool.evictAll() }
    }
}
