@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yunfie.illustia.platform

import com.yunfie.illustia.data.IllustiaRepositoryCore
import com.yunfie.illustia.settings.IosSettingsStore
import com.yunfie.illustia.updater.AppReleaseInfo
import com.yunfie.illustia.updater.AppUpdateService
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSLog
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSURLCache
import platform.Foundation.NSUserDomainMask
import kotlin.time.TimeSource

private const val MAX_BOOKMARK_RETRIES = 3
private const val BOOKMARK_RETRY_BASE_DELAY_MS = 1_000L

/**
 * iOS 側のプラットフォーム境界の実装。
 *
 * Android では `Context` / `ConnectivityManager` / `WorkManager` などに分散している処理を、
 * iOS の対応 API（`NSBundle` / `NSFileManager` / `NSProcessInfo` / `NSUserDefaults`）へ
 * 最小限に写像する。iOS に存在しない概念（アプリ更新・アイコン切替・壁紙・フォアグラウンド
 * サービス）は何もしない実装にする。
 */

object IosAppLogger : AppLogger {
    override fun warn(
        tag: String,
        message: String,
        throwable: Throwable?,
    ) {
        // NSLog is a C variadic (log(?, ...)). Passing Kotlin `String`s to `%@` relies on them
        // being boxed as `id` in the va_list, which is NOT guaranteed on Kotlin/Native for
        // arm64e/simulator: the format machinery calls -respondsToSelector: on a bogus pointer
        // and the process dies with EXC_BAD_ACCESS (SIGSEGV) before the first log line — the
        // startup crash we were chasing. And passing raw UTF-8 bytes via `%s` leaks mojibake
        // because the console decodes as Latin-1. Build one Kotlin string, wrap it in a real
        // NSString (a genuine `id`), and hand that to `%@`. This is both ABI-safe and UTF-8-safe.
        val line =
            buildString {
                append(tag)
                append(": ")
                append(message)
                if (throwable != null) {
                    append(' ')
                    append(throwable.toString())
                }
            }
        NSLog("%@", line as NSString)
    }
}

object IosMonotonicClock : MonotonicClock {
    private val mark = TimeSource.Monotonic.markNow()

    override fun elapsedRealtimeMillis(): Long = mark.elapsedNow().inWholeMilliseconds
}

object IosMainThreadChecker : MainThreadChecker {
    override fun isMainThread(): Boolean = NSThread.isMainThread
}

object IosTelemetry : Telemetry {
    override fun recordException(
        throwable: Throwable,
        tag: String?,
        extras: Map<String, Any?>?,
    ) = IosAppLogger.warn(tag ?: "Telemetry", "exception", throwable)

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

object IosTelemetryControl : TelemetryControl {
    override fun setEnabled(enabled: Boolean) = Unit
}

class IosAppPaths : AppPaths {
    override fun cacheDir(): String {
        val caches =
            NSSearchPathForDirectoriesInDomains(NSCachesDirectory, 1u, true).firstOrNull() as? String
                ?: NSTemporaryDirectory()
        return caches
    }
}

class IosAppInfo(
    private val bundle: NSBundle = NSBundle.mainBundle,
) : AppInfo {
    override fun packageName(): String = bundle.bundleIdentifier ?: "com.yunfie.illustia"

    override fun versionCode(): Int? =
        (bundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)
            ?.substringBefore('.')
            ?.toIntOrNull()

    override fun versionName(): String? = bundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String

    override fun supportsSelfUpdate(): Boolean = false
}

class IosDeviceProfile : DeviceProfile {
    override val isLowRamDevice: Boolean get() = NSProcessInfo.processInfo.physicalMemory < 3u * 1024u * 1024u * 1024u

    override val dataStoreDebounceMs: Long get() = if (isLowRamDevice) 800L else 300L

    override val supportsDynamicColor: Boolean get() = false
}

/**
 * iOS の画像キャッシュ境界。
 *
 * - `prefetch`: ディスクキャッシュ（[IosImageBytesFetcher]）を温める。デコードは
 *   composeApp の `IosImageLoader` が表示時に行う。
 * - `clear`: メモリ LRU（composeApp、[onClear] フック経由）・ディスクキャッシュ・
 *   `NSURLCache` をまとめて破棄する。
 */
class IosImageCache(
    private val scope: CoroutineScope? = null,
) : ImageCache {
    /** composeApp 側のメモリ LRU を空にするためのフック。起動時に設定される。 */
    var onClear: (() -> Unit)? = null

    override fun prefetch(url: String) {
        if (url.isBlank()) return
        val s = scope ?: return
        s.launch(Dispatchers.Default) { runCatching { fetchIosImageBytes(url) } }
    }

    override fun clear() {
        onClear?.invoke()
        runCatching { clearIosImageDiskCache() }
        NSURLCache.sharedURLCache().removeAllCachedResponses()
    }
}

/** iOS にはバックグラウンド更新ジョブが無いため、進捗は常に空。 */
class IosBackgroundWork : BackgroundWork {
    private val progress = MutableStateFlow<AppUpdateEvent?>(null)

    override fun appUpdateProgress(): Flow<AppUpdateEvent?> = progress

    override fun startAppUpdateDownload(release: AppReleaseInfo) = Unit

    override fun cancelAppUpdateWork() = Unit

    override fun schedulePeriodicUpdateCheck() = Unit

    override fun cancelPeriodicUpdateCheck() = Unit
}

object IosAppIconSwitcher : AppIconSwitcher {
    override fun apply(
        privacyModeEnabled: Boolean,
        appIconVariant: String,
    ) = Unit
}

class IosAppServices(
    private val repository: IllustiaRepositoryCore,
    private val settingsStore: IosSettingsStore,
    private val scope: CoroutineScope,
) : AppServices {
    override fun setWallpaperPlaylistEnabled(enabled: Boolean) = Unit

    override fun refreshPrivacySensitiveWidgets() = Unit

    override suspend fun refreshRankingWidget() = Unit

    override fun notifyLiveWallpaperSettingsChanged() = Unit

    override fun reconcileAccounts(accounts: List<com.yunfie.illustia.models.StoredAccount>) = Unit

    /**
     * iOS には WorkManager が無いため、アプリスコープのコルーチンで即時反映＋簡易リトライする。
     *
     * Android の durable なジョブほど強くはないが、次の 2 点を守る:
     * 1. 未ログインなら `false` を返す。呼び出し側は楽観更新を巻き戻してエラーを表示できる
     *    （従来は常に true で握り潰していた）。
     * 2. 送信が失敗したら指数バックオフ（1s→2s→4s）で最大 [MAX_BOOKMARK_RETRIES] 回
     *    再試行し、最終失敗は警告ログに残す（無言で失わない）。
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
        // 未ログインなら送信できないので false を返す（UI 側で楽観更新をロールバック）。
        // アカウント一致の判定は送信コルーチン内の applyBookmarkToggle が改めて行う。
        if (!settingsStore.hasRefreshToken()) {
            IosAppLogger.warn("Bookmark", "skip toggle for $illustId: not logged in")
            return false
        }
        scope.launch(Dispatchers.Default) {
            var attempt = 0
            var succeeded = false
            while (!succeeded && attempt <= MAX_BOOKMARK_RETRIES) {
                if (attempt > 0) {
                    delay(BOOKMARK_RETRY_BASE_DELAY_MS shl (attempt - 1))
                }
                succeeded =
                    runCatching {
                        applyBookmarkToggle(
                            illustId = illustId,
                            bookmarked = bookmarked,
                            restrict = restrict,
                            followRestrict = followRestrict,
                            bookmarkUserId = bookmarkUserId,
                            artistId = artistId,
                            tags = tags,
                            bookmarkTags = bookmarkTags,
                        )
                    }.onFailure {
                        IosAppLogger.warn("Bookmark", "attempt ${attempt + 1} failed for $illustId", it)
                    }.isSuccess
                attempt++
            }
            if (!succeeded) {
                IosAppLogger.warn("Bookmark", "giving up toggle for $illustId after retries")
            }
        }
        return true
    }

    private suspend fun applyBookmarkToggle(
        illustId: Long,
        bookmarked: Boolean,
        restrict: com.yunfie.illustia.models.Restrict,
        followRestrict: com.yunfie.illustia.models.Restrict,
        bookmarkUserId: Long,
        artistId: Long,
        tags: List<String>,
        bookmarkTags: List<String>,
    ) {
        val settings = settingsStore.readSettings(null)
        // アカウント切替後に別アカウントへ書き込まない。
        if (bookmarkUserId > 0L && settings.bookmarkUserId != bookmarkUserId) return
        if (settings.refreshToken.isBlank()) return
        repository.setBookmarkState(illustId, bookmarked, restrict, bookmarkTags)
        if (!bookmarked) return
        if (settings.followOnLike && artistId > 0L) {
            runCatching { repository.followUser(artistId, followRestrict) }
        }
        if (settings.autoTagOnBookmark && tags.isNotEmpty()) {
            val latest = settingsStore.readSettings(null)
            val nextTags =
                (tags.take(MAX_AUTO_TAGS_PER_BOOKMARK) + latest.favoriteTags)
                    .distinct()
                    .take(MAX_FAVORITE_TAGS)
            if (nextTags != latest.favoriteTags) {
                repository.saveSettings(latest.copy(favoriteTags = nextTags), latest)
            }
        }
    }

    override suspend fun recordFollowDeltaSnapshot(
        token: String,
        freshItems: List<com.yunfie.illustia.models.Illust>,
        proxyBaseUrl: String,
    ) = Unit

    override suspend fun readStorageUsage(): com.yunfie.illustia.data.AppStorageUsage =
        withContext(Dispatchers.Default) {
            val cacheBytes = directorySize(IosAppPaths().cacheDir())
            val dataBytes =
                cacheBytes +
                    directorySize(searchPath(NSApplicationSupportDirectory)) +
                    directorySize(searchPath(NSDocumentDirectory))
            val appBytes = directorySize(NSBundle.mainBundle.bundlePath.orEmpty())
            com.yunfie.illustia.data.AppStorageUsage(
                appBytes = appBytes,
                dataBytes = dataBytes,
                cacheBytes = cacheBytes,
            )
        }

    private fun searchPath(directory: ULong): String =
        NSSearchPathForDirectoriesInDomains(directory, NSUserDomainMask, true).firstOrNull() as? String ?: ""

    private fun directorySize(path: String): Long {
        if (path.isBlank()) return 0L
        val manager = NSFileManager.defaultManager
        val subpaths = manager.subpathsOfDirectoryAtPath(path, null) ?: return 0L
        var total = 0L
        for (entry in subpaths) {
            val relative = entry as? String ?: continue
            val attributes = manager.attributesOfItemAtPath("$path/$relative", null) ?: continue
            if (attributes[NSFileType] as? String != NSFileTypeRegular) continue
            total += (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
        }
        return total
    }

    override fun acquireArtworkDownloadService(): AutoCloseable = AutoCloseable { }

    private companion object {
        private const val MAX_AUTO_TAGS_PER_BOOKMARK = 3
        private const val MAX_FAVORITE_TAGS = 24
    }
}

class IosAppUpdateService : AppUpdateService {
    override fun getCurrentVersionName(): String = IosAppInfo().versionName() ?: "0.0.0"

    override fun cleanUpdateApks() = Unit

    override fun cancelDownload() = Unit

    override fun isNewerVersion(
        remoteVersion: String,
        currentVersion: String,
    ): Boolean {
        val remote = remoteVersion.split('.').mapNotNull { it.toIntOrNull() }
        val current = currentVersion.split('.').mapNotNull { it.toIntOrNull() }
        for (index in 0 until maxOf(remote.size, current.size)) {
            val left = remote.getOrElse(index) { 0 }
            val right = current.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    override fun requestShizukuPermission(requestCode: Int) = Unit

    override fun isShizukuAvailable(): Boolean = false

    override fun isShizukuPermissionGranted(): Boolean = false

    override suspend fun fetchLatestRelease(includePrerelease: Boolean): Result<AppReleaseInfo?> = Result.success(null)

    override suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<String> = Result.failure(UnsupportedOperationException("iOS APK install is not applicable"))

    override suspend fun installApk(
        apkPath: String,
        method: com.yunfie.illustia.updater.UpdateInstallMethod,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("iOS APK install is not applicable"))
}
