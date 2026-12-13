package com.yunfie.illustia.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import androidx.core.net.toUri
import com.yunfie.illustia.IllustiaApplication
import com.yunfie.illustia.data.ResumableDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

private const val HTTP_NOT_FOUND = 404
private const val HTTP_NOT_MODIFIED = 304
private const val HTTP_FORBIDDEN = 403
private const val SHIZUKU_MIN_API_VERSION = 11
private const val SHIZUKU_DEFAULT_REQUEST_CODE = 1001
private const val THREAD_JOIN_TIMEOUT_MS = 5000L
private const val PROGRESS_THROTTLE_INTERVAL_MS = 500L
private const val PROGRESS_THROTTLE_DELTA = 0.02f
private const val DOWNLOAD_CONNECT_TIMEOUT_SECONDS = 30L
private const val DOWNLOAD_READ_TIMEOUT_SECONDS = 60L
private const val DOWNLOAD_WRITE_TIMEOUT_SECONDS = 60L

@Suppress("TooManyFunctions")
class AppUpdaterRepository(
    private val context: Context,
    private val httpClient: OkHttpClient =
        (context.applicationContext as? IllustiaApplication)?.sharedHttpClient ?: OkHttpClient(),
) : AppUpdateService {
    private val json = Json { ignoreUnknownKeys = true }
    private val updatesDir: File
        get() = File(context.filesDir, "updates").apply { if (!exists()) mkdirs() }
    private val downloadHttpClient: OkHttpClient by lazy {
        httpClient
            .newBuilder()
            .connectTimeout(DOWNLOAD_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(DOWNLOAD_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(DOWNLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    private var activeDownloadCall: Call? = null
    private val downloadLock = Any()

    override fun getCurrentVersionName(): String =
        runCatching {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            packageInfo.versionName.orEmpty()
        }.getOrNull()?.ifBlank { "" } ?: ""

    override fun cleanUpdateApks() {
        runCatching {
            updatesDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".apk", ignoreCase = true) || file.name.endsWith(".tmp", ignoreCase = true)) {
                    file.delete()
                }
            }
        }
    }

    override fun cancelDownload() {
        synchronized(downloadLock) {
            activeDownloadCall?.cancel()
            activeDownloadCall = null
        }
    }

    @Suppress("CyclomaticComplexMethod")
    override suspend fun fetchLatestRelease(includePrerelease: Boolean): Result<AppReleaseInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url =
                    if (includePrerelease) {
                        "https://api.github.com/repos/yunfie-twitter/Palleria/releases?per_page=10"
                    } else {
                        "https://api.github.com/repos/yunfie-twitter/Palleria/releases/latest"
                    }
                val prefs = context.getSharedPreferences("app_updater_cache", Context.MODE_PRIVATE)
                val etagKey = if (includePrerelease) "etag_prerelease" else "etag_latest"
                val bodyKey = if (includePrerelease) "body_prerelease" else "body_latest"
                val cachedEtag = prefs.getString(etagKey, null)

                val requestBuilder =
                    Request
                        .Builder()
                        .url(url)
                        .header("Accept", "application/vnd.github+json")

                if (!cachedEtag.isNullOrBlank()) {
                    requestBuilder.header("If-None-Match", cachedEtag)
                }

                val request = requestBuilder.build()

                val response = httpClient.newCall(request).execute()
                response.use { resp ->
                    if (resp.code == HTTP_NOT_MODIFIED) {
                        val cachedBody = prefs.getString(bodyKey, null)
                        if (!cachedBody.isNullOrBlank()) {
                            return@runCatching parseResponseBody(cachedBody)
                        }
                    }

                    if (!resp.isSuccessful) {
                        val body = resp.body.string()
                        if (resp.code == HTTP_NOT_FOUND) return@runCatching null
                        if (resp.code == HTTP_FORBIDDEN || resp.code == HTTP_NOT_MODIFIED) {
                            val cachedBody = prefs.getString(bodyKey, null)
                            if (!cachedBody.isNullOrBlank()) {
                                return@runCatching parseResponseBody(cachedBody)
                            }
                        }
                        throw IllegalStateException("GitHub API error (${resp.code}): $body")
                    }

                    val bodyString = resp.body.string()
                    val newEtag = resp.header("ETag")
                    prefs.edit {
                        if (!newEtag.isNullOrBlank()) putString(etagKey, newEtag)
                        putString(bodyKey, bodyString)
                    }

                    parseResponseBody(bodyString)
                }
            }
        }

    private fun parseResponseBody(bodyString: String): AppReleaseInfo? {
        val element = json.parseToJsonElement(bodyString)
        return when (element) {
            is JsonArray -> {
                element
                    .mapNotNull { item ->
                        val obj = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
                        parseReleaseObject(obj)
                    }.maxWithOrNull { r1, r2 -> compareVersions(r1.versionName, r2.versionName) }
            }

            is JsonObject -> {
                parseReleaseObject(element)
            }

            else -> {
                null
            }
        }
    }

    private fun parseReleaseObject(jsonObject: JsonObject): AppReleaseInfo? {
        val tagName = jsonObject["tag_name"]?.jsonPrimitive?.content.orEmpty()
        val versionName = tagName.removePrefix("v").trim()
        val title =
            jsonObject["name"]
                ?.jsonPrimitive
                ?.content
                .orEmpty()
                .ifBlank { tagName }
        val body = jsonObject["body"]?.jsonPrimitive?.content.orEmpty()
        val publishedAt = jsonObject["published_at"]?.jsonPrimitive?.content.orEmpty()
        val htmlUrl = jsonObject["html_url"]?.jsonPrimitive?.content.orEmpty()
        val isPrerelease = jsonObject["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false

        val assets = jsonObject["assets"]?.let { it as? JsonArray } ?: JsonArray(emptyList())
        val apkAssets =
            assets.mapNotNull { runCatching { it.jsonObject }.getOrNull() }.filter {
                val name = it["name"]?.jsonPrimitive?.content.orEmpty()
                name.endsWith(".apk", ignoreCase = true)
            }
        val chosenAsset = selectBestApkAsset(apkAssets)
        val apkUrl =
            chosenAsset
                ?.get("browser_download_url")
                ?.jsonPrimitive
                ?.content
                .orEmpty()
        val apkName =
            chosenAsset
                ?.get("name")
                ?.jsonPrimitive
                ?.content
                .orEmpty()
        val apkSize = chosenAsset?.get("size")?.jsonPrimitive?.longOrNull ?: 0L
        val sha256Checksum = chosenAsset?.let { extractSha256(it, body, apkName.orEmpty()) }

        if (versionName.isBlank() || apkUrl.isNullOrBlank()) {
            return null
        }

        return AppReleaseInfo(
            versionName = versionName,
            releaseTitle = title,
            releaseNotes = body,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkFileName = apkName.ifBlank { "Palleria-$versionName.apk" },
            apkSize = apkSize,
            sha256Checksum = sha256Checksum,
            isPrerelease = isPrerelease,
        )
    }

    override fun isNewerVersion(
        remoteVersion: String,
        currentVersion: String,
    ): Boolean = compareVersions(remoteVersion, currentVersion) > 0

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    override suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireHttpsUrl(release.apkDownloadUrl)
                val sanitizedFileName = File(release.apkFileName).name.ifBlank { "Palleria-update.apk" }
                val targetFile = File(updatesDir, sanitizedFileName)
                val expectedSize = release.apkSize
                if (targetFile.exists() && expectedSize > 0 && targetFile.length() == expectedSize) {
                    if (verifyFileChecksum(targetFile, release.sha256Checksum)) {
                        onProgress(1.0f, expectedSize, expectedSize)
                        return@runCatching targetFile.path
                    }
                    targetFile.delete()
                }

                val tempFile = File(updatesDir, "$sanitizedFileName.tmp")
                if (expectedSize > 0 && tempFile.exists() && tempFile.length() > expectedSize) {
                    tempFile.delete()
                }

                var activeCall: Call? = null
                try {
                    var lastProgressTime = 0L
                    var lastReportedProgress = -1f
                    ResumableDownloader.downloadToPartFile(
                        client = downloadHttpClient,
                        url = release.apkDownloadUrl,
                        partFile = tempFile,
                        resumeEnabled = true,
                        onProgress = { downloadedBytes, reportedTotalBytes ->
                            val totalBytes = if (expectedSize > 0) expectedSize else reportedTotalBytes
                            val progress =
                                if (totalBytes > 0) {
                                    (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                } else {
                                    0f
                                }
                            val now = System.currentTimeMillis()
                            if (
                                now - lastProgressTime >= PROGRESS_THROTTLE_INTERVAL_MS ||
                                progress - lastReportedProgress >= PROGRESS_THROTTLE_DELTA
                            ) {
                                lastProgressTime = now
                                lastReportedProgress = progress
                                onProgress(progress, downloadedBytes, totalBytes)
                            }
                        },
                        onCall = { call ->
                            synchronized(downloadLock) {
                                activeDownloadCall = call
                                activeCall = call
                            }
                        },
                    )

                    val downloadedSize = tempFile.length()
                    if (expectedSize > 0 && downloadedSize != expectedSize) {
                        throw IOException("Incomplete APK download: expected $expectedSize bytes, got $downloadedSize")
                    }
                    if (!verifyFileChecksum(tempFile, release.sha256Checksum)) {
                        tempFile.delete()
                        throw SecurityException("APK checksum verification failed")
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    val finalSize = targetFile.length()
                    onProgress(1.0f, finalSize, finalSize)
                    targetFile.path
                } finally {
                    synchronized(downloadLock) {
                        if (activeDownloadCall === activeCall) {
                            activeDownloadCall = null
                        }
                        activeCall = null
                    }
                }
            }
        }

    @Suppress("ReturnCount")
    fun verifyFileChecksum(
        file: File,
        expectedSha256: String?,
    ): Boolean = verifyFileChecksumStrict(file, expectedSha256)

    override fun isShizukuAvailable(): Boolean =
        runCatching {
            Shizuku.pingBinder()
        }.getOrDefault(false)

    override fun isShizukuPermissionGranted(): Boolean =
        runCatching {
            if (!isShizukuAvailable()) return false
            if (Shizuku.getVersion() < SHIZUKU_MIN_API_VERSION) {
                context.checkSelfPermission(ShizukuProvider.PERMISSION) == PackageManager.PERMISSION_GRANTED
            } else {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }
        }.getOrDefault(false)

    override fun requestShizukuPermission(requestCode: Int) {
        runCatching {
            if (isShizukuAvailable()) {
                if (!isShizukuPermissionGranted()) {
                    if (Shizuku.getVersion() >= SHIZUKU_MIN_API_VERSION) {
                        Shizuku.requestPermission(requestCode)
                    }
                }
            } else {
                val listener =
                    object : Shizuku.OnBinderReceivedListener {
                        override fun onBinderReceived() {
                            runCatching {
                                Shizuku.removeBinderReceivedListener(this)
                                if (!isShizukuPermissionGranted() && Shizuku.getVersion() >= SHIZUKU_MIN_API_VERSION) {
                                    Shizuku.requestPermission(requestCode)
                                }
                            }
                        }
                    }
                Shizuku.addBinderReceivedListenerSticky(listener)
            }
        }
    }

    suspend fun requestShizukuPermissionSuspending(requestCode: Int = 1001): Boolean =
        withContext(Dispatchers.Main) {
            if (!isShizukuAvailable()) {
                val bound =
                    withTimeoutOrNull(2000L) {
                        suspendCancellableCoroutine<Boolean> { continuation ->
                            val listener =
                                object : Shizuku.OnBinderReceivedListener {
                                    override fun onBinderReceived() {
                                        runCatching { Shizuku.removeBinderReceivedListener(this) }
                                        if (continuation.isActive) continuation.resume(true)
                                    }
                                }
                            Shizuku.addBinderReceivedListenerSticky(listener)
                            continuation.invokeOnCancellation {
                                runCatching { Shizuku.removeBinderReceivedListener(listener) }
                            }
                        }
                    } ?: false
                if (!bound || !isShizukuAvailable()) return@withContext false
            }

            if (isShizukuPermissionGranted()) return@withContext true
            if (Shizuku.getVersion() < SHIZUKU_MIN_API_VERSION) return@withContext false

            runCatching {
                suspendCancellableCoroutine { continuation ->
                    val listener =
                        object : Shizuku.OnRequestPermissionResultListener {
                            override fun onRequestPermissionResult(
                                reqCode: Int,
                                grantResult: Int,
                            ) {
                                if (reqCode == requestCode) {
                                    runCatching { Shizuku.removeRequestPermissionResultListener(this) }
                                    if (continuation.isActive) {
                                        continuation.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                                    }
                                }
                            }
                        }
                    Shizuku.addRequestPermissionResultListener(listener)
                    continuation.invokeOnCancellation {
                        runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
                    }
                    Shizuku.requestPermission(requestCode)
                }
            }.getOrDefault(false)
        }

    override suspend fun installApk(
        apkPath: String,
        method: UpdateInstallMethod,
    ): Result<Unit> = installApkFile(File(apkPath), method)

    private suspend fun installApkFile(
        apkFile: File,
        method: UpdateInstallMethod,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (method) {
                    UpdateInstallMethod.STANDARD_APK -> {
                        installViaStandardIntent(apkFile)
                    }

                    UpdateInstallMethod.SHIZUKU -> {
                        val hasPermission =
                            if (isShizukuPermissionGranted()) {
                                true
                            } else {
                                requestShizukuPermissionSuspending()
                            }

                        if (hasPermission) {
                            installViaShizuku(apkFile)
                        } else {
                            throw IllegalStateException("Shizuku permission denied")
                        }
                    }
                }
            }
        }

    internal fun validateApkFile(apkFile: File) {
        val canonicalApk = apkFile.canonicalFile
        val canonicalUpdates = updatesDir.canonicalFile
        require(canonicalApk.path.startsWith(canonicalUpdates.path + File.separator)) {
            "Unauthorized APK file location: ${apkFile.absolutePath}"
        }
        require(canonicalApk.exists() && canonicalApk.isFile && canonicalApk.length() > 0) {
            "Valid APK file required: ${apkFile.absolutePath}"
        }
        val flags =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
        val archiveInfo = context.packageManager.getPackageArchiveInfo(canonicalApk.absolutePath, flags)
        require(archiveInfo != null && archiveInfo.packageName == context.packageName) {
            "APK package (${archiveInfo?.packageName}) does not match app (${context.packageName})"
        }

        // Verify that the signing certificate of the downloaded APK matches the currently running app
        validateApkSignature(archiveInfo)
    }

    private fun validateApkSignature(archiveInfo: android.content.pm.PackageInfo) {
        val currentAppFlags =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
        val currentPackageInfo =
            runCatching { context.packageManager.getPackageInfo(context.packageName, currentAppFlags) }
                .getOrElse { throw IllegalArgumentException("Cannot read installed app signature", it) }

        val currentCerts: List<List<Byte>>
        val targetCerts: List<List<Byte>>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            currentCerts =
                currentPackageInfo.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }
                    ?: currentPackageInfo.signingInfo?.signingCertificateHistory?.map { it.toByteArray().toList() }
                    ?: emptyList()
            targetCerts =
                archiveInfo.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }
                    ?: archiveInfo.signingInfo?.signingCertificateHistory?.map { it.toByteArray().toList() }
                    ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            currentCerts = currentPackageInfo.signatures?.map { it.toByteArray().toList() } ?: emptyList()
            @Suppress("DEPRECATION")
            targetCerts = archiveInfo.signatures?.map { it.toByteArray().toList() } ?: emptyList()
        }

        // fail-closed: 署名者情報が空なら検証不能として拒否する（H3）。
        require(currentCerts.isNotEmpty()) { "Installed app exposes no signing certificates" }
        require(targetCerts.isNotEmpty()) { "Downloaded APK exposes no signing certificates" }
        val matches = targetCerts.any { target -> currentCerts.any { current -> current == target } }
        require(matches) { "APK signature mismatch with currently installed app" }
    }

    private fun installViaStandardIntent(apkFile: File) {
        validateApkFile(apkFile)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val manageIntent =
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        "package:${context.packageName}".toUri(),
                    ).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                context.startActivity(manageIntent)
                return
            }
        }

        context.startActivity(ApkInstallIntents.build(context, apkFile))
    }

    private fun installViaShizuku(apkFile: File) {
        validateApkFile(apkFile)
        val fileSize = apkFile.length()

        val sessionId = createInstallSession(fileSize)
        var committed = false
        try {
            writeApkToSession(sessionId, fileSize, apkFile)
            commitInstallSession(sessionId)
            committed = true
            // If the commit command succeeded and we reached here (before process was killed),
            // clean up the APK file to prevent duplicate installations on next boot.
            apkFile.delete()
        } finally {
            if (!committed) {
                abandonInstallSession(sessionId)
            }
        }
    }

    private fun createInstallSession(fileSize: Long): Int {
        // Attempt session creation with installer package attribution first
        val primaryCommand =
            arrayOf(
                "pm",
                "install-create",
                "-r",
                "-i",
                context.packageName,
                "-S",
                fileSize.toString(),
            )
        val (exitCode, output) = runShizukuCommand(primaryCommand)
        val parsedId = extractSessionId(output)
        if (exitCode == 0 && parsedId != null && !output.contains("Failure", ignoreCase = true)) {
            return parsedId
        }

        // Fallback without -i flag if restricted on vendor ROMs
        val fallbackCommand =
            arrayOf(
                "pm",
                "install-create",
                "-r",
                "-S",
                fileSize.toString(),
            )
        val (fallbackExitCode, fallbackOutput) = runShizukuCommand(fallbackCommand)
        val fallbackId = extractSessionId(fallbackOutput)
        if (fallbackExitCode == 0 && fallbackId != null && !fallbackOutput.contains("Failure", ignoreCase = true)) {
            return fallbackId
        }

        val errorDetails = fallbackOutput.ifBlank { output }.ifBlank { "Exit code $fallbackExitCode" }
        throw IllegalStateException("Failed to create PackageInstaller session via Shizuku ($fallbackExitCode): $errorDetails")
    }

    private fun writeApkToSession(
        sessionId: Int,
        fileSize: Long,
        apkFile: File,
    ) {
        val command =
            arrayOf(
                "pm",
                "install-write",
                "-S",
                fileSize.toString(),
                sessionId.toString(),
                "base.apk",
                "-",
            )
        val process = createShizukuProcess(command)

        var stdout = ""
        var stderr = ""
        val stdoutThread =
            Thread {
                stdout = runCatching { process.inputStream.bufferedReader().readText() }.getOrDefault("")
            }.apply { start() }
        val stderrThread =
            Thread {
                stderr = runCatching { process.errorStream.bufferedReader().readText() }.getOrDefault("")
            }.apply { start() }

        streamApkToProcess(process, apkFile)

        val exitCode = process.waitFor()
        runCatching { stdoutThread.join(THREAD_JOIN_TIMEOUT_MS) }
        runCatching { stderrThread.join(THREAD_JOIN_TIMEOUT_MS) }

        val combinedOutput = "$stdout\n$stderr".trim()
        val hasFailure =
            combinedOutput.contains("Failure", ignoreCase = true) ||
                combinedOutput.contains("Error:", ignoreCase = true)

        if (exitCode != 0 || hasFailure) {
            val errorDetails = combinedOutput.ifBlank { "Exit code $exitCode" }
            throw IllegalStateException("Failed to stream APK to session $sessionId: $errorDetails")
        }
    }

    private fun commitInstallSession(sessionId: Int) {
        val command = arrayOf("pm", "install-commit", sessionId.toString())
        val (exitCode, output) = runShizukuCommand(command)
        val hasFailure =
            output.contains("Failure", ignoreCase = true) ||
                output.contains("Error:", ignoreCase = true)
        val hasSuccess = output.contains("Success", ignoreCase = true)

        if (exitCode != 0 || hasFailure || !hasSuccess) {
            val errorDetails = output.ifBlank { "Exit code $exitCode" }
            throw IllegalStateException("Failed to commit Shizuku session $sessionId: $errorDetails")
        }
    }

    private fun abandonInstallSession(sessionId: Int) {
        runCatching {
            val command = arrayOf("pm", "install-abandon", sessionId.toString())
            runShizukuCommand(command)
        }
    }

    private fun runShizukuCommand(command: Array<String>): Pair<Int, String> {
        val process = createShizukuProcess(command)
        var stdout = ""
        var stderr = ""

        val stdoutThread =
            Thread {
                stdout = runCatching { process.inputStream.bufferedReader().readText() }.getOrDefault("")
            }.apply { start() }

        val stderrThread =
            Thread {
                stderr = runCatching { process.errorStream.bufferedReader().readText() }.getOrDefault("")
            }.apply { start() }

        val exitCode = process.waitFor()
        runCatching { stdoutThread.join(THREAD_JOIN_TIMEOUT_MS) }
        runCatching { stderrThread.join(THREAD_JOIN_TIMEOUT_MS) }

        return Pair(exitCode, "$stdout\n$stderr".trim())
    }

    private fun createShizukuProcess(command: Array<String>): Process {
        val newProcessMethod =
            Shizuku::class.java
                .getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java,
                ).apply { isAccessible = true }

        return runCatching {
            newProcessMethod.invoke(null, command, null, null) as Process
        }.getOrElse { error ->
            throw IllegalStateException("Failed to start Shizuku process: ${error.message}", error)
        }
    }

    private fun streamApkToProcess(
        process: Process,
        apkFile: File,
    ) {
        try {
            process.outputStream.use { outputStream ->
                apkFile.inputStream().use { inputStream ->
                    inputStream.copyTo(outputStream, bufferSize = 65536)
                }
                outputStream.flush()
            }
        } catch (e: IOException) {
            runCatching { process.destroy() }
            throw IllegalStateException("Failed to stream APK to Shizuku installer: ${e.message}", e)
        }
    }

    companion object {
        private val SESSION_ID_REGEX = Regex("""\[(\d+)\]|session\s+(\d+)""", RegexOption.IGNORE_CASE)
        private val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")

        /** APK ダウンロードで許可するホスト（サプライチェーン保護のため allow-list）。 */
        val ALLOWED_DOWNLOAD_HOSTS: Set<String> =
            setOf(
                "github.com",
                "objects.githubusercontent.com",
                "github-releases.githubusercontent.com",
            )

        /**
         * 期待 SHA-256 が無い場合は **fail-closed** で false を返す（H3）。
         * 以前は `isNullOrBlank()` で true を返し、チェックサム未記載の APK を素通ししていた。
         */
        @Suppress("ReturnCount")
        fun verifyFileChecksumStrict(
            file: File,
            expectedSha256: String?,
        ): Boolean {
            if (expectedSha256.isNullOrBlank()) return false
            if (!file.exists() || !file.isFile || file.length() == 0L) return false
            val actual =
                runCatching {
                    val digest = MessageDigest.getInstance("SHA-256")
                    file.inputStream().use { input ->
                        val buffer = ByteArray(8192)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            digest.update(buffer, 0, read)
                        }
                    }
                    digest.digest().joinToString("") { "%02x".format(it) }
                }.getOrNull() ?: return false
            return actual.equals(expectedSha256.trim(), ignoreCase = true)
        }

        /**
         * ダウンロード URL が https かつ許可ホストであることを要求する（H4）。
         * cleartext http や第三者ホストを弾く。違反時は [IllegalArgumentException]。
         */
        fun requireHttpsUrl(url: String) {
            require(url.isNotBlank()) { "Download URL is blank" }
            val uri =
                runCatching { java.net.URI(url) }.getOrNull()
                    ?: throw IllegalArgumentException("Malformed download URL: $url")
            require(uri.scheme.equals("https", ignoreCase = true)) {
                "Cleartext or non-https download URL rejected: $url"
            }
            val host = uri.host?.lowercase()
            require(host != null && host in ALLOWED_DOWNLOAD_HOSTS) {
                "Download host not allow-listed: $host"
            }
        }

        @Suppress("ReturnCount")
        fun extractSha256(
            assetObj: JsonObject,
            releaseBody: String = "",
            apkName: String = "",
        ): String? {
            val digest =
                assetObj["digest"]
                    ?.jsonPrimitive
                    ?.content
                    .orEmpty()
                    .trim()
            if (digest.isNotBlank()) {
                val candidate = if (digest.contains(':')) digest.substringAfter(':').trim() else digest
                if (candidate.matches(SHA256_REGEX)) {
                    return candidate.lowercase()
                }
            }

            if (apkName.isNotBlank() && releaseBody.isNotBlank()) {
                val patternFileSpecific =
                    Regex("""([a-fA-F0-9]{64})\s+[*]?${Regex.escape(apkName)}""", RegexOption.IGNORE_CASE)
                patternFileSpecific.find(releaseBody)?.groupValues?.get(1)?.let {
                    return it.lowercase()
                }

                val patternNameFirst =
                    Regex("""${Regex.escape(apkName)}\s*[:=\s]\s*([a-fA-F0-9]{64})""", RegexOption.IGNORE_CASE)
                patternNameFirst.find(releaseBody)?.groupValues?.get(1)?.let {
                    return it.lowercase()
                }
            }

            if (releaseBody.isNotBlank()) {
                val patternLabeled = Regex("""(?:sha256|SHA256)\s*[:=]?\s*([a-fA-F0-9]{64})""")
                patternLabeled.find(releaseBody)?.groupValues?.get(1)?.let {
                    return it.lowercase()
                }
            }

            return null
        }

        @Suppress("ReturnCount", "CyclomaticComplexMethod")
        fun selectBestApkAsset(
            apkAssets: List<JsonObject>,
            supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
        ): JsonObject? {
            if (apkAssets.isEmpty()) return null
            if (apkAssets.size == 1) return apkAssets.first()

            fun getAbiAliases(abi: String): List<String> {
                val normalized = abi.lowercase()
                return when {
                    normalized.contains("arm64") || normalized.contains("aarch64") || normalized.contains("v8a") -> {
                        listOf("arm64-v8a", "arm64", "aarch64", "v8a")
                    }

                    normalized.contains("armeabi-v7a") || normalized.contains("armv7") || normalized.contains("v7a") -> {
                        listOf("armeabi-v7a", "armv7", "armeabi", "v7a")
                    }

                    normalized.contains("x86_64") -> {
                        listOf("x86_64", "x64")
                    }

                    normalized.contains("x86") -> {
                        listOf("x86")
                    }

                    else -> {
                        listOf(normalized)
                    }
                }
            }

            for (abi in supportedAbis) {
                val aliases = getAbiAliases(abi)
                val match =
                    apkAssets.firstOrNull { asset ->
                        val name =
                            asset["name"]
                                ?.jsonPrimitive
                                ?.content
                                .orEmpty()
                                .lowercase()
                        aliases.any { alias -> name.contains(alias) }
                    }
                if (match != null) return match
            }

            val universalMatch =
                apkAssets.firstOrNull { asset ->
                    val name =
                        asset["name"]
                            ?.jsonPrimitive
                            ?.content
                            .orEmpty()
                            .lowercase()
                    name.contains("universal")
                }
            if (universalMatch != null) return universalMatch

            return apkAssets.first()
        }

        fun extractSessionId(output: String): Int? {
            val match = SESSION_ID_REGEX.find(output)
            val idString = match?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
            return idString?.toIntOrNull()
        }

        @Suppress("ReturnCount", "CyclomaticComplexMethod")
        fun compareVersions(
            v1: String,
            v2: String,
        ): Int {
            val cleanV1 = v1.trim().removePrefix("v").removePrefix("V")
            val cleanV2 = v2.trim().removePrefix("v").removePrefix("V")
            if (cleanV1 == cleanV2) return 0

            // Nightly builds use an ISO-week name such as 26w46a. It has no dots, so the
            // numeric comparison below would treat every nightly as equal.
            val isoWeek1 = parseIsoWeekVersion(cleanV1)
            val isoWeek2 = parseIsoWeekVersion(cleanV2)
            if (isoWeek1 != null && isoWeek2 != null) {
                return compareIsoWeekVersions(isoWeek1, isoWeek2)
            }

            val core1 = cleanV1.substringBefore("-").trim()
            val core2 = cleanV2.substringBefore("-").trim()

            val parts1 = core1.split(".").mapNotNull { it.toIntOrNull() }
            val parts2 = core2.split(".").mapNotNull { it.toIntOrNull() }
            val maxLen = maxOf(parts1.size, parts2.size)
            for (i in 0 until maxLen) {
                val num1 = parts1.getOrElse(i) { 0 }
                val num2 = parts2.getOrElse(i) { 0 }
                if (num1 != num2) return num1.compareTo(num2)
            }

            val hasPre1 = cleanV1.contains("-")
            val hasPre2 = cleanV2.contains("-")
            if (!hasPre1 && hasPre2) return 1
            if (hasPre1 && !hasPre2) return -1
            if (!hasPre1 && !hasPre2) return 0

            val pre1 = cleanV1.substringAfter("-").trim()
            val pre2 = cleanV2.substringAfter("-").trim()
            val segs1 = pre1.split(".")
            val segs2 = pre2.split(".")
            val maxPreLen = maxOf(segs1.size, segs2.size)
            for (i in 0 until maxPreLen) {
                val seg1 = segs1.getOrNull(i)
                val seg2 = segs2.getOrNull(i)
                if (seg1 == null) return -1
                if (seg2 == null) return 1
                val int1 = seg1.toIntOrNull()
                val int2 = seg2.toIntOrNull()
                if (int1 != null && int2 != null) {
                    if (int1 != int2) return int1.compareTo(int2)
                } else if (int1 != null) {
                    return -1
                } else if (int2 != null) {
                    return 1
                } else {
                    val comp = seg1.compareTo(seg2)
                    if (comp != 0) return comp.compareTo(0)
                }
            }
            return 0
        }

        // 26w46a -> (26, 46, 0). Returns null for anything that is not an ISO-week name, so
        // ordinary dotted versions keep using the comparison above.
        fun parseIsoWeekVersion(version: String): Triple<Int, Int, Int>? {
            val match = ISO_WEEK_VERSION_REGEX.matchEntire(version)
            val year = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            val week = match?.groupValues?.getOrNull(2)?.toIntOrNull()
            val revision =
                match
                    ?.groupValues
                    ?.getOrNull(3)
                    ?.lowercase()
                    ?.firstOrNull()
                    ?.minus('a')
            return if (year != null && week != null && revision != null) Triple(year, week, revision) else null
        }

        fun compareIsoWeekVersions(
            first: Triple<Int, Int, Int>,
            second: Triple<Int, Int, Int>,
        ): Int {
            val yearComparison = first.first.compareTo(second.first)
            val weekComparison = first.second.compareTo(second.second)
            return yearComparison.takeIf { it != 0 } ?: weekComparison.takeIf { it != 0 } ?: first.third.compareTo(second.third)
        }

        private val ISO_WEEK_VERSION_REGEX = Regex("""(\d{2})w(\d{2})([a-zA-Z])""")
    }
}
