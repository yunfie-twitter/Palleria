package com.yunfie.illustia.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSNumber

/**
 * iOS の画像ディスクキャッシュ。
 *
 * Android/Desktop の Coil ディスクキャッシュに相当する最小実装。エンコード済みの画像バイトを
 * `NSCachesDirectory/image_cache/<sha256(url)>` に保存し、再起動後もネットワーク取得なしで
 * 表示できるようにする。合計バイトが上限を超えたら、一部を削除して予算内に収める。
 *
 * `NSCachesDirectory` 配下に置くので、`readStorageUsage()` の「キャッシュサイズ」にも
 * そのまま計上され、OS のキャッシュパージ対象にもなる。
 */
@OptIn(ExperimentalForeignApi::class)
class IosImageDiskCache(
    private val fileSystem: FileSystem = IosFileSystem(),
    cacheRoot: String = IosAppPaths().cacheDir(),
) {
    private val directory: String = "$cacheRoot/image_cache"
    private val manager = NSFileManager.defaultManager

    init {
        fileSystem.makeDirectories(directory)
    }

    private fun pathFor(url: String): String = "$directory/${url.sha256Hex()}"

    fun read(url: String): ByteArray? = runCatching { fileSystem.readBytes(pathFor(url)) }.getOrNull()

    fun write(
        url: String,
        bytes: ByteArray,
    ) {
        runCatching {
            fileSystem.makeDirectories(directory)
            (fileSystem as? IosFileSystem)?.writeBytes(pathFor(url), bytes)
                ?: run {
                    fileSystem.openWrite(pathFor(url)).use { it.write(bytes) }
                }
        }
    }

    fun clear() {
        runCatching { fileSystem.delete(directory) }
        fileSystem.makeDirectories(directory)
    }

    /** 合計バイトが [maxBytes] を超えていたら、超える分だけ削除する。 */
    fun trimTo(maxBytes: Long) {
        if (maxBytes <= 0L) return
        val entries = entries() ?: return
        var total = entries.sumOf { it.size }
        if (total <= maxBytes) return
        for (entry in entries) {
            if (total <= maxBytes) break
            runCatching { manager.removeItemAtPath(entry.path, error = null) }
            total -= entry.size
        }
    }

    private data class Entry(
        val path: String,
        val size: Long,
    )

    private fun entries(): List<Entry>? {
        val names = runCatching { fileSystem.list(directory) }.getOrNull() ?: return null
        return names
            .mapNotNull { name ->
                val path = "$directory/$name"
                val attributes =
                    manager.attributesOfItemAtPath(path, error = null) ?: return@mapNotNull null
                if (attributes[NSFileType] as? String != NSFileTypeRegular) return@mapNotNull null
                val size = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
                Entry(path, size)
            }.sortedBy { it.path }
    }
}
