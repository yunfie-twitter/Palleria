package com.yunfie.illustia.platform

import com.yunfie.illustia.data.AppStorageUsage
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.StoredAccount
import com.yunfie.illustia.models.pixiv.UgoiraPlaybackFrame
import com.yunfie.illustia.models.pixiv.normalizedUgoiraDelayMillis
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.updater.AppReleaseInfo
import com.yunfie.illustia.updater.UpdateInstallMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.awt.image.BufferedImage
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.ImageWriter
import javax.imageio.metadata.IIOMetadataNode
import javax.imageio.stream.FileImageOutputStream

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
    override fun isMainThread(): Boolean = javax.swing.SwingUtilities.isEventDispatchThread()
}

class JvmAppPaths : AppPaths {
    private val base: File = File(System.getProperty("user.home"), ".palleria")

    override fun cacheDir(): String = File(base, "cache").apply { mkdirs() }.absolutePath
}

/**
 * デスクトップのアプリ情報。
 *
 * versionName/versionCode はビルド時に生成される `desktop-version.properties`
 * （androidApp/build.gradle と同じ値）から読む。読めない場合だけ "desktop" にフォールバックする。
 */
class JvmAppInfo : AppInfo {
    private val version: Properties by lazy {
        Properties().apply {
            runCatching {
                JvmAppInfo::class.java.getResourceAsStream("/desktop-version.properties")?.use { load(it) }
            }
        }
    }

    override fun packageName(): String = "com.yunfie.illustia"

    override fun versionCode(): Int? = version.getProperty("versionCode")?.toIntOrNull()

    override fun versionName(): String? = version.getProperty("versionName")?.takeIf { it.isNotBlank() }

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

/** デスクトップの画像キャッシュ。Coil のディスク・メモリキャッシュを直接破棄する。 */
class JvmImageCache : ImageCache {
    override fun prefetch(url: String) {
        JvmImageLoader.prefetch(url)
    }

    override fun clear() {
        JvmImageLoader.clear()
    }
}

/**
 * デスクトップ用の GIF / MP4 エンコーダ。
 *
 * GIF は ImageIO のアニメーション拡張で書き出す。デスクトップには H.264 エンコーダが
 * 無いため、MP4 指定でも GIF で代替する（再生命令を持たないプレイヤーでも開ける）。
 */
class JvmMediaEncoder : MediaEncoder {
    override fun encodeGif(
        frames: List<UgoiraPlaybackFrame>,
        outputPath: String,
    ) {
        require(frames.isNotEmpty()) { "frames must not be empty" }
        val images = frames.map { ImageIO.read(File(it.filePath)) ?: error("cannot decode ${it.filePath}") }
        writeAnimatedGif(images, frames.map { normalizedUgoiraDelayMillis(it.delayMillis) }, outputPath)
    }

    override fun encodeMp4(
        frames: List<UgoiraPlaybackFrame>,
        outputPath: String,
    ) {
        require(frames.isNotEmpty()) { "frames must not be empty" }
        encodeGif(frames, outputPath)
    }

    private fun writeAnimatedGif(
        images: List<BufferedImage>,
        delaysMillis: List<Long>,
        outputPath: String,
    ) {
        val writer: ImageWriter = ImageIO.getImageWritersByFormatName("gif").next()
        try {
            FileImageOutputStream(File(outputPath)).use { output ->
                writer.output = output
                val params = writer.defaultWriteParam
                // All frames must share one sequence, otherwise only the first one plays.
                writer.prepareWriteSequence(null)
                images.forEachIndexed { index, image ->
                    val metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), params)
                    val delayCentis = (delaysMillis.getOrElse(index) { 100L } / 10L).toInt().coerceAtLeast(2)
                    applyGifDelay(metadata, delayCentis)
                    writer.writeToSequence(IIOImage(image, null, metadata), params)
                }
                writer.endWriteSequence()
            }
        } finally {
            writer.dispose()
        }
    }

    /** `GraphicControlExtension.delayTime` を差し替える（ImageIO の既定メタデータには存在しない）。 */
    private fun applyGifDelay(
        metadata: javax.imageio.metadata.IIOMetadata,
        delayCentis: Int,
    ) {
        val root = metadata.getAsTree("javax_imageio_gif_image_1.0") as? IIOMetadataNode ?: return
        val children = root.childNodes
        var control: IIOMetadataNode? = null
        for (index in 0 until children.length) {
            val child = children.item(index) as? IIOMetadataNode
            if (child?.nodeName == "GraphicControlExtension") {
                control = child
                break
            }
        }
        val node =
            control ?: IIOMetadataNode("GraphicControlExtension").also { created ->
                created.setAttribute("disposalMethod", "none")
                created.setAttribute("userInputFlag", "FALSE")
                created.setAttribute("transparentColorFlag", "FALSE")
                created.setAttribute("transparentColorIndex", "0")
                root.appendChild(created)
            }
        node.setAttribute("delayTime", delayCentis.toString())
        metadata.setFromTree("javax_imageio_gif_image_1.0", root)
    }
}

/**
 * デスクトップの保存先フォルダ。
 *
 * 既定は `~/Palleria/Downloads`。選び直したら `~/.palleria/download-dir.txt` に
 * 絶対パスを書き残し、次回起動でもそこへ保存する。
 */
object JvmDownloadFolder {
    private val base: File by lazy { File(System.getProperty("user.home"), ".palleria") }
    private val configFile: File by lazy { File(base, "download-dir.txt") }

    fun path(): String {
        val saved = runCatching { configFile.takeIf { it.isFile }?.readText()?.trim() }.getOrNull()
        return saved?.takeIf { it.isNotBlank() } ?: File(System.getProperty("user.home"), "Palleria/Downloads").absolutePath
    }

    fun set(dir: File) {
        base.mkdirs()
        configFile.writeText(dir.absolutePath)
    }
}

class JvmGallerySaver : GallerySaver {
    private val targetDir: File get() = File(JvmDownloadFolder.path())

    /** フォルダ未作成なら作ってから絶対パスを返す。 */
    fun ensureTargetDir(): String = targetDir.apply { mkdirs() }.absolutePath

    /** 保存先を切り替える。次の保存から [dir] に書き込む。 */
    fun setTargetDir(dir: File) = JvmDownloadFolder.set(dir)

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
        val target = File(dir, if (name.contains('.')) name else "$name.$extension")
        return runCatching {
            if (clearOld) target.delete()
            source.copyTo(target, overwrite = true)
            true
        }.getOrDefault(false)
    }

    override fun exists(
        name: String,
        sourceUrl: String,
    ): Boolean {
        if (File(targetDir, name).exists()) return true
        return targetDir.listFiles()?.any { it.name.substringBeforeLast('.') == name } == true
    }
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

/**
 * デスクトップのバックアップ入出力。
 *
 * URI は通常のファイルパスとして扱う。共通の [BackupCodec] で Android と同じ JSON を
 * 読み書きするため、Android で書き出したバックアップをそのまま取り込める。
 */
class JvmDocumentIo : DocumentIo {
    override fun export(
        uri: String,
        settings: AppSettings,
    ) {
        val target = File(uri)
        target.parentFile?.mkdirs()
        target.writeText(BackupCodec.encode(settings, exportedAt = currentTimeMillis()))
    }

    override fun import(
        uri: String,
        current: AppSettings,
    ): AppSettings = BackupCodec.decode(File(uri).readText(), current)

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

    override fun reconcileAccounts(accounts: List<StoredAccount>) = Unit

    /**
     * デスクトップは WorkManager を持たないため、ブックマーク切り替えを即時送信する。
     * 送信は [JvmBookmarkQueue] が裏で行い、ここでは受け付けたことだけを返す。
     */
    override fun enqueueBookmarkToggle(
        illustId: Long,
        bookmarked: Boolean,
        restrict: com.yunfie.illustia.models.Restrict,
        followRestrict: com.yunfie.illustia.models.Restrict,
        bookmarkUserId: Long,
        artistId: Long,
        tags: List<String>,
        bookmarkTags: List<String>,
    ): Boolean {
        JvmBookmarkQueue.enqueue(illustId, bookmarked, restrict, bookmarkTags.ifEmpty { tags })
        return true
    }

    override suspend fun recordFollowDeltaSnapshot(
        token: String,
        freshItems: List<Illust>,
        proxyBaseUrl: String,
    ) = Unit

    override suspend fun readStorageUsage(): AppStorageUsage {
        val base = File(System.getProperty("user.home"), ".palleria")

        fun sizeOf(file: File): Long = if (file.exists()) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
        val cacheBytes = sizeOf(File(base, "cache"))
        val dataBytes = sizeOf(base)
        return AppStorageUsage(appBytes = dataBytes - cacheBytes, dataBytes = cacheBytes, cacheBytes = cacheBytes)
    }

    override fun acquireArtworkDownloadService(): AutoCloseable = AutoCloseable {}
}

class JvmAppUpdateService : com.yunfie.illustia.updater.AppUpdateService {
    override fun getCurrentVersionName(): String = JvmAppInfo().versionName() ?: "desktop"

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
