package com.yunfie.illustia.platform

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.seekToEndOfFile
import platform.Foundation.writeData

/**
 * Ktor（Darwin エンジン）を使う iOS 実装。
 *
 * `Range: bytes=<offset>-` を付けて `.part` ファイルへ追記していくため、途中で落ちても
 * 次回の呼び出しで続きから再開できる。`DownloadService` は同期 API なので、
 * Ktor の suspend 呼び出しは内部で [runBlocking] する。呼び出し側（ViewModel）は
 * 常に `Dispatchers.Default` から呼ぶため、メインスレッドを止めることはない。
 */
@OptIn(ExperimentalForeignApi::class)
class IosDownloadService(
    private val client: HttpClient = defaultClient(),
) : DownloadService {
    private val manager = NSFileManager.defaultManager

    override fun downloadToPartFile(
        url: String,
        partPath: String,
        resumeEnabled: Boolean,
        headers: Map<String, String>,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadResult =
        runBlocking {
            val existingBytes = if (resumeEnabled) existingSize(partPath) else 0L
            if (!resumeEnabled) manager.removeItemAtPath(partPath, error = null)
            if (!manager.fileExistsAtPath(partPath)) {
                manager.createFileAtPath(partPath, contents = null, attributes = null)
            }

            val handle =
                NSFileHandle.fileHandleForWritingAtPath(partPath)
                    ?: error("Cannot open download target: $partPath")
            handle.seekToEndOfFile()

            try {
                var isResumed = false
                var contentType: String? = null
                var totalBytes = -1L
                var receivedBytes = 0L

                client
                    .prepareGet(url) {
                        headers.forEach { (key, value) -> header(key, value) }
                        if (existingBytes > 0L) header(HttpHeaders.Range, "bytes=$existingBytes-")
                        timeout {
                            connectTimeoutMillis = 12_000
                            socketTimeoutMillis = 60_000
                        }
                    }.execute { response ->
                        val status = response.status
                        if (!status.isSuccess() && status != HttpStatusCode.PartialContent) {
                            error("HTTP ${status.value} for $url")
                        }
                        isResumed = status == HttpStatusCode.PartialContent
                        contentType = response.headers[HttpHeaders.ContentType]
                        totalBytes = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L

                        val channel = response.bodyAsChannel()
                        val buffer = ByteArray(CHUNK_SIZE)
                        while (true) {
                            val read = channel.readAvailable(buffer, 0, buffer.size)
                            if (read <= 0) break
                            handle.writeData(buffer.toNSData(read))
                            receivedBytes += read
                            onProgress(receivedBytes, totalBytes)
                        }
                    }

                DownloadResult(
                    filePath = partPath,
                    contentType = contentType,
                    isResumed = isResumed,
                    bytesDownloaded = receivedBytes,
                )
            } finally {
                handle.closeFile()
            }
        }

    private fun existingSize(path: String): Long {
        if (!manager.fileExistsAtPath(path)) return 0L
        val attributes = manager.attributesOfItemAtPath(path, error = null) ?: return 0L
        return (attributes["NSFileSize"] as? Number)?.toLong() ?: 0L
    }

    private fun ByteArray.toNSData(length: Int): NSData =
        usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = length.convert()) }

    private companion object {
        const val CHUNK_SIZE = 64 * 1024

        fun defaultClient(): HttpClient =
            HttpClient(Darwin) {
                expectSuccess = false
            }
    }
}
