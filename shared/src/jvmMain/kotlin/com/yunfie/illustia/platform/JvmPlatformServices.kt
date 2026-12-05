package com.yunfie.illustia.platform

import com.yunfie.illustia.data.AppStorageUsage
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.pixiv.UgoiraPlaybackFrame
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.updater.AppReleaseInfo
import com.yunfie.illustia.updater.UpdateInstallMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object JvmAppLogger : AppLogger {
    override fun warn(
        tag: String,
        message: String,
        throwable: Throwable?,
    ) {
        System.err.println("[$tag] $message")
        throwable?.printStackTrace()
    }
}

object JvmMonotonicClock : MonotonicClock {
    override fun elapsedRealtimeMillis(): Long = System.nanoTime() / 1_000_000
}

object JvmMainThreadChecker : MainThreadChecker {
    override fun isMainThread(): Boolean = true
}

class JvmAppPaths : AppPaths {
    private val base: File = File(System.getProperty("user.home"), ".palleria")

    override fun cacheDir(): String = File(base, "cache").apply { mkdirs() }.absolutePath
}

class JvmAppInfo : AppInfo {
    override fun packageName(): String = "com.yunfie.illustia"

    override fun versionCode(): Int? = null

    override fun versionName(): String? = "desktop"

    override fun supportsSelfUpdate(): Boolean = false
}

class JvmConnectivity : Connectivity {
    override fun isWifiConnected(): Boolean = true

    override fun isOffline(): Boolean = false

    override fun isMetered(): Boolean = false
}

class JvmDeviceProfile : DeviceProfile {
    override val isLowRamDevice: Boolean = false

    override val dataStoreDebounceMs: Long = 300

    override val supportsDynamicColor: Boolean = false
}

object JvmTelemetry : Telemetry {
    override fun recordException(
        throwable: Throwable,
        tag: String?,
        extras: Map<String, Any?>?,
    ) {
        System.err.println("[telemetry]${tag?.let { " $it" } ?: ""} ${throwable.message}")
    }

    override fun <T> trace(
        name: String,
        operation: String,
        block: () -> T,
    ): T = block()

    override suspend fun <T> traceAsync(
        name: String,
        operation: String,
        block: suspend () -> T,
    ): T = block()
}

object JvmTelemetryControl : TelemetryControl {
    override fun setEnabled(enabled: Boolean) = Unit
}

object JvmAppIconSwitcher : AppIconSwitcher {
    override fun apply(
        privacyModeEnabled: Boolean,
        appIconVariant: String,
    ) = Unit
}

class JvmBackgroundWork : BackgroundWork {
    override fun appUpdateProgress(): Flow<AppUpdateEvent?> = emptyFlow()

    override fun startAppUpdateDownload(release: AppReleaseInfo) = Unit

    override fun cancelAppUpdateWork() = Unit

    override fun schedulePeriodicUpdateCheck() = Unit

    override fun cancelPeriodicUpdateCheck() = Unit
}

class JvmImageCache : ImageCache {
    override fun prefetch(url: String) = Unit

    override fun clear() = Unit
}

object JvmMediaEncoder : MediaEncoder {
    override fun encodeGif(
        frames: List<UgoiraPlaybackFrame>,
        outputPath: String,
    ): Unit = throw UnsupportedOperationException("Ugoira conversion is not available on desktop")

    override fun encodeMp4(
        frames: List<UgoiraPlaybackFrame>,
        outputPath: String,
    ): Unit = throw UnsupportedOperationException("Ugoira conversion is not available on desktop")
}

class JvmGallerySaver : GallerySaver {
    private val targetDir: File = File(System.getProperty("user.home"), "Palleria/Downloads")

    override fun saveFromFile(
        sourcePath: String,
        name: String,
        sourceUrl: String,
        responseMimeType: String?,
        clearOld: Boolean,
        illust: Illust?,
        embedMetadata: Boolean,
    ): Boolean {
        val source = File(sourcePath)
        if (!source.isFile) return false
        val dir = targetDir.apply { mkdirs() }
        val extension = source.extension.ifBlank { "bin" }
        val fileName = if (name.contains('.')) name else "$name.$extension"
        return runCatching {
            source.copyTo(File(dir, fileName), overwrite = true)
            true
        }.getOrDefault(false)
    }

    override fun exists(
        name: String,
        sourceUrl: String,
    ): Boolean = File(targetDir, name).exists()
}

class JvmOutputStreamHandle(
    private val stream: FileOutputStream,
) : OutputStreamHandle {
    override fun write(bytes: ByteArray) = stream.write(bytes)

    override fun write(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ) = stream.write(bytes, offset, length)

    override fun close() = stream.close()
}

class JvmFileSystem : FileSystem {
    override fun makeDirectories(path: String): Boolean = File(path).mkdirs()

    override fun list(path: String): List<String> = File(path).list()?.toList().orEmpty()

    override fun openWrite(path: String): OutputStreamHandle {
        File(path).parentFile?.mkdirs()
        return JvmOutputStreamHandle(FileOutputStream(path))
    }

    override fun readText(path: String): String? = File(path).takeIf { it.isFile }?.readText()

    override fun readBytes(path: String): ByteArray? = File(path).takeIf { it.isFile }?.readBytes()

    override fun stat(path: String): FileEntry? {
        val file = File(path)
        if (!file.exists()) return null
        return FileEntry(name = file.name, isDirectory = file.isDirectory, size = if (file.isDirectory) 0 else file.length())
    }

    override fun delete(path: String): Boolean = File(path).deleteRecursively()

    override fun createTempFile(
        prefix: String,
        suffix: String,
        directory: String,
    ): String {
        val dir = File(directory).apply { mkdirs() }
        return File.createTempFile(prefix, suffix, dir).absolutePath
    }

    override fun isDirectory(path: String): Boolean = File(path).isDirectory

    override fun copy(
        sourcePath: String,
        targetPath: String,
    ) {
        val target = File(targetPath)
        target.parentFile?.mkdirs()
        File(sourcePath).copyTo(target, overwrite = true)
    }
}

class JvmDownloadService : DownloadService {
    override fun downloadToPartFile(
        url: String,
        partPath: String,
        resumeEnabled: Boolean,
        headers: Map<String, String>,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadResult {
        val target = File(partPath)
        target.parentFile?.mkdirs()
        val existing = if (resumeEnabled && target.isFile) target.length() else 0L
        val connection =
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code for $url")
            val append = existing > 0 && code == 206
            val start = if (append) existing else 0L
            val total = if (connection.contentLengthLong >= 0) start + connection.contentLengthLong else -1L
            var downloaded = start
            connection.inputStream.use { input ->
                FileOutputStream(target, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
            return DownloadResult(
                filePath = partPath,
                contentType = connection.contentType,
                isResumed = append,
                bytesDownloaded = downloaded - start,
            )
        } finally {
            connection.disconnect()
        }
    }
}

class JvmDocumentIo : DocumentIo {
    override fun export(
        uri: String,
        settings: AppSettings,
    ) = Unit

    override fun import(
        uri: String,
        current: AppSettings,
    ): AppSettings = current

    override fun downloadToUri(
        url: String,
        headers: Map<String, String>,
        uri: String,
    ) {
        val target = File(uri)
        target.parentFile?.mkdirs()
        val connection =
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code for $url")
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }
    }
}

class JvmAppServices : AppServices {
    override fun setWallpaperPlaylistEnabled(enabled: Boolean) = Unit

    override fun refreshPrivacySensitiveWidgets() = Unit

    override suspend fun refreshRankingWidget() = Unit

    override fun notifyLiveWallpaperSettingsChanged() = Unit

    override fun reconcileAccounts(accounts: List<com.yunfie.illustia.models.StoredAccount>) = Unit

    override fun enqueueBookmarkToggle(
        illustId: Long,
        bookmarked: Boolean,
        restrict: com.yunfie.illustia.models.Restrict,
        followRestrict: com.yunfie.illustia.models.Restrict,
        bookmarkUserId: Long,
        artistId: Long,
        tags: List<String>,
        bookmarkTags: List<String>,
    ): Boolean = false

    override suspend fun recordFollowDeltaSnapshot(
        token: String,
        freshItems: List<Illust>,
        proxyBaseUrl: String,
    ) = Unit

    override suspend fun readStorageUsage(): AppStorageUsage = AppStorageUsage(appBytes = 0, dataBytes = 0, cacheBytes = 0)

    override fun acquireArtworkDownloadService(): AutoCloseable = AutoCloseable {}
}

class JvmAppUpdateService : com.yunfie.illustia.updater.AppUpdateService {
    override fun getCurrentVersionName(): String = "desktop"

    override fun cleanUpdateApks() = Unit

    override fun cancelDownload() = Unit

    override fun isNewerVersion(
        remoteVersion: String,
        currentVersion: String,
    ): Boolean =
        versionParts(remoteVersion).zip(versionParts(currentVersion)).any { (remote, current) -> remote > current } &&
            compareVersions(remoteVersion, currentVersion) > 0

    override fun requestShizukuPermission(requestCode: Int) = Unit

    override fun isShizukuAvailable(): Boolean = false

    override fun isShizukuPermissionGranted(): Boolean = false

    override suspend fun fetchLatestRelease(includePrerelease: Boolean): Result<AppReleaseInfo?> = Result.success(null)

    override suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<String> = Result.failure(UnsupportedOperationException("Self-update is not available on desktop"))

    override suspend fun installApk(
        apkPath: String,
        method: UpdateInstallMethod,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Self-update is not available on desktop"))

    private fun versionParts(version: String): List<Int> =
        version
            .trim()
            .removePrefix("v")
            .split('.', '-', '+')
            .map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    private fun compareVersions(
        a: String,
        b: String,
    ): Int {
        val left = versionParts(a)
        val right = versionParts(b)
        for (index in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrElse(index) { 0 }
            val r = right.getOrElse(index) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }
}
