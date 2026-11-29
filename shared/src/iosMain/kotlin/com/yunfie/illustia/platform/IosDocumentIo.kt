package com.yunfie.illustia.platform

import com.yunfie.illustia.settings.AppSettings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile

/**
 * `NSURL` / `NSFileManager` を使う iOS 実装。
 *
 * Android では SAF の `content://` URI を `ContentResolver` で開くが、iOS には同等の
 * 汎用 URI 解決が無いため `file://` URI のみを受け付ける。`IosBackupHost` が
 * 共有シート／`UIDocumentPickerViewController` 経由で得た `absoluteString` を渡す。
 */
@OptIn(ExperimentalForeignApi::class)
class IosDocumentIo(
    private val downloader: DownloadService = IosDownloadService(),
) : DocumentIo {
    private val manager = NSFileManager.defaultManager

    override fun export(
        uri: String,
        settings: AppSettings,
    ) {
        val path = pathFromUri(uri)
        val text = BackupCodec.encode(settings, exportedAt = currentTimeMillis())
        if (!text.encodeToByteArray().toNSData().writeToFile(path, atomically = true)) {
            error("Unable to write backup to $path")
        }
    }

    override fun import(
        uri: String,
        current: AppSettings,
    ): AppSettings {
        val path = pathFromUri(uri)
        val data = NSData.dataWithContentsOfFile(path) ?: error("Unable to read backup at $path")
        val text =
            NSString.create(data = data, encoding = NSUTF8StringEncoding) as String?
                ?: error("Backup is not valid UTF-8")
        return BackupCodec.decode(text, current)
    }

    override fun downloadToUri(
        url: String,
        headers: Map<String, String>,
        uri: String,
    ) {
        val path = pathFromUri(uri)
        val partPath = "$path.part"
        downloader.downloadToPartFile(
            url = url,
            partPath = partPath,
            resumeEnabled = false,
            headers = headers,
        )
        manager.removeItemAtPath(path, error = null)
        if (!manager.moveItemAtPath(partPath, toPath = path, error = null)) {
            error("Unable to move downloaded file to $path")
        }
    }

    private fun pathFromUri(uri: String): String = NSURL.URLWithString(uri)?.path ?: error("Unsupported document URI: $uri")
}

@OptIn(ExperimentalForeignApi::class)
private fun ByteArray.toNSData(): NSData =
    usePinned { pinned ->
        NSData.create(
            bytes = pinned.addressOf(0),
            length = size.convert(),
        )
    }
