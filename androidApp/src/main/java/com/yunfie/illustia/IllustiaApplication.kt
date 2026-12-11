package com.yunfie.illustia

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.yunfie.illustia.account.PalleriaAccount
import com.yunfie.illustia.data.IllustiaRepository
import com.yunfie.illustia.nativebridge.DynamicShortcutPublisher
import com.yunfie.illustia.platform.PlatformCapabilities
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.SettingsStore
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.ui.components.JxlBitmapDecoder
import com.yunfie.illustia.updater.AppUpdateNotificationHelper
import com.yunfie.illustia.updater.AppUpdateScheduler
import com.yunfie.illustia.widget.IllustWidgetProvider
import com.yunfie.illustia.widget.RankingWidgetProvider
import io.sentry.ITransaction
import io.sentry.SpanStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal fun imageCacheMaximumSizeBytes(cacheSizeMb: Int): Long? = cacheSizeMb.takeIf { it > 0 }?.toLong()?.times(BYTES_PER_MEBIBYTE)

private const val BYTES_PER_MEBIBYTE = 1024L * 1024L
private const val WIDGET_PREVIEW_DELAY_MILLIS = 6_000L
private const val BACKGROUND_SCHEDULER_STARTUP_DELAY_MILLIS = 4_000L

class IllustiaApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val postStartupWorkStarted = AtomicBoolean(false)
    private val _imageLoaderReady = MutableStateFlow(false)
    val imageLoaderReady: StateFlow<Boolean> = _imageLoaderReady.asStateFlow()

    /**
     * Tracks the cold-start performance transaction from [onCreate] through
     * [startPostStartupWork]. Remains `null` when telemetry is disabled or when
     * [GlitchTipTelemetry] has not yet been enabled (settings are read async).
     */
    @Volatile
    private var startupTransaction: ITransaction? = null

    val settingsStore: SettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SettingsStore(this)
    }

    val repository: IllustiaRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        IllustiaRepository(settingsStore)
    }

    val sharedHttpClient: OkHttpClient by lazy {
        val isLowRam = PlatformCapabilities.isLowRamDevice(this)
        val maxConcurrentRequests = if (isLowRam) 16 else 64
        val maxConcurrentPerHost = if (isLowRam) 6 else 16
        val connectionPoolSize = if (isLowRam) 8 else 16
        OkHttpClient
            .Builder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = maxConcurrentRequests
                    maxRequestsPerHost = maxConcurrentPerHost
                },
            ).connectionPool(okhttp3.ConnectionPool(connectionPoolSize, 5, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        CrashHandler.instance.init(this)
        // Coil のシングルトンは最初の get より前に setSafe する必要がある。他のコンポーネントや
        // バックグラウンド処理が先行して get すると例外になるため、onCreate 内で同期的に初期化する。
        val startupImageCacheSizeMb = settingsStore.readStartupImageCacheSizeMb()
        SingletonImageLoader.setSafe { createImageLoader(startupImageCacheSizeMb) }
        _imageLoaderReady.value = true
        val glassForceDisabled = GlassCrashGuard.onAppStart(this)
        appScope.launch {
            val startupSettings = repository.readStartupSettings()
            if (glassForceDisabled && startupSettings.isFeatureEnabled(FeatureFlag.MiuixGlass)) {
                // 連続クラッシュによりガラスを無効化したので、設定にも永続化しておく。
                runCatching {
                    val current = settingsStore.read()
                    settingsStore.write(
                        current.copy(
                            featureFlags = current.featureFlags + (FeatureFlag.MiuixGlass.key to false),
                        ),
                    )
                    // 永続化できたので、以降は settings のフラグだけで挙動が決まるように無効化フラグを解除。
                    GlassCrashGuard.clearDisabled(this@IllustiaApplication)
                }
            }
            if (startupSettings.isFeatureEnabled(FeatureFlag.PreDnsSocketWarming)) {
                com.yunfie.illustia.data.NetworkWarmer
                    .warmUp(sharedHttpClient, scope = appScope)
            }
        }
    }

    private fun createImageLoader(cacheSizeMb: Int): ImageLoader {
        val appContext = applicationContext
        val cacheDirectory = cacheDir.resolve("image_cache").toOkioPath()
        val isLowRam = PlatformCapabilities.isLowRamDevice(appContext)
        val memoryCachePercent = PlatformCapabilities.recommendedCoilMemoryCachePercent(appContext)
        return ImageLoader
            .Builder(appContext)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { sharedHttpClient }))
                // プロキシが JXL を返すため、libjxl_jni が使える環境では標準デコーダより先に試す。
                // 未読込・非 JXL のときは null を返して次のデコーダへ委ねる。
                add(JxlBitmapDecoder.Factory())
                if (!isLowRam) {
                    if (PlatformCapabilities.supportsAnimatedImageDecoder()) {
                        add(AnimatedImageDecoder.Factory())
                    }
                    add(GifDecoder.Factory())
                }
            }.memoryCache {
                MemoryCache
                    .Builder()
                    .maxSizePercent(appContext, memoryCachePercent)
                    .weakReferencesEnabled(!isLowRam)
                    .build()
            }.diskCache {
                DiskCache
                    .Builder()
                    .directory(cacheDirectory)
                    .apply {
                        imageCacheMaximumSizeBytes(cacheSizeMb)?.let(::maxSizeBytes)
                    }.build()
            }.build()
    }

    /** Starts non-critical process maintenance after the first app frame is available. */
    fun startPostStartupWork() {
        if (!postStartupWorkStarted.compareAndSet(false, true)) return

        appScope.launch {
            val appContext = applicationContext
            val settings = repository.readStartupMaintenanceSettings()
            setTelemetryEnabled(settings.sendTelemetry)
            val accounts = repository.readAccountsForStartupMaintenance()
            PalleriaAccount.reconcile(appContext, accounts)
            AppUpdateNotificationHelper.createNotificationChannel(appContext)
            delay(BACKGROUND_SCHEDULER_STARTUP_DELAY_MILLIS)
            val currentSettings = repository.readStartupMaintenanceSettings()
            if (currentSettings.checkUpdatesInBackground &&
                (currentSettings.notifyNewVersion || currentSettings.autoDownloadUpdates)
            ) {
                AppUpdateScheduler.schedulePeriodicCheck(appContext)
            } else {
                AppUpdateScheduler.cancelPeriodicCheck(appContext)
            }
            com.yunfie.illustia.data.FollowDeltaSyncScheduler
                .schedulePeriodicSync(appContext)
            publishDynamicShortcuts(appContext)
            launch {
                delay(WIDGET_PREVIEW_DELAY_MILLIS)
                RankingWidgetProvider.publishPreview(appContext)
                IllustWidgetProvider.publishPreview(appContext)
            }
            // Mark the end of the cold-start window. finish() is a no-op when
            // startupTransaction is null (telemetry disabled or not yet enabled).
            startupTransaction?.finish(SpanStatus.OK)
            startupTransaction = null
        }
    }

    private suspend fun publishDynamicShortcuts(appContext: android.content.Context) {
        val settings = repository.readSettings()
        if (settings.privacyModeEnabled) return
        DynamicShortcutPublisher.publish(appContext, settings.viewHistory)
    }

    fun setTelemetryEnabled(enabled: Boolean) {
        GlitchTipTelemetry.setEnabled(applicationContext, enabled)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // UI_HIDDEN is also delivered for the notification shade and recents; trimming
        // there evicts images during SystemUI animations and forces reloads on return.
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        runCatching {
            val imageLoader = SingletonImageLoader.get(this)
            val memoryCache = imageLoader.memoryCache ?: return@runCatching
            when (level) {
                android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
                android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
                -> memoryCache.trimToSize(memoryCache.size / 2)

                android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> memoryCache.clear()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching {
            SingletonImageLoader.get(this).memoryCache?.clear()
        }
    }
}
