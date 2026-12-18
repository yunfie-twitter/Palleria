package com.yunfie.illustia

import com.yunfie.illustia.data.IllustiaRepositoryApi
import com.yunfie.illustia.data.JvmIllustiaRepository
import com.yunfie.illustia.data.JvmUgoiraArchive
import com.yunfie.illustia.data.RepositoryPersistence
import com.yunfie.illustia.platform.AppIconSwitcher
import com.yunfie.illustia.platform.AppInfo
import com.yunfie.illustia.platform.AppLogger
import com.yunfie.illustia.platform.AppPaths
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.platform.BackgroundWork
import com.yunfie.illustia.platform.Connectivity
import com.yunfie.illustia.platform.DeviceProfile
import com.yunfie.illustia.platform.DocumentIo
import com.yunfie.illustia.platform.DownloadService
import com.yunfie.illustia.platform.FileSystem
import com.yunfie.illustia.platform.GallerySaver
import com.yunfie.illustia.platform.ImageCache
import com.yunfie.illustia.platform.JvmAppIconSwitcher
import com.yunfie.illustia.platform.JvmAppInfo
import com.yunfie.illustia.platform.JvmAppLogger
import com.yunfie.illustia.platform.JvmAppPaths
import com.yunfie.illustia.platform.JvmAppServices
import com.yunfie.illustia.platform.JvmAppUpdateService
import com.yunfie.illustia.platform.JvmBackgroundWork
import com.yunfie.illustia.platform.JvmBookmarkQueue
import com.yunfie.illustia.platform.JvmConnectivity
import com.yunfie.illustia.platform.JvmDeviceProfile
import com.yunfie.illustia.platform.JvmDocumentIo
import com.yunfie.illustia.platform.JvmDownloadService
import com.yunfie.illustia.platform.JvmFileSystem
import com.yunfie.illustia.platform.JvmGallerySaver
import com.yunfie.illustia.platform.JvmImageCache
import com.yunfie.illustia.platform.JvmImageLoader
import com.yunfie.illustia.platform.JvmMainThreadChecker
import com.yunfie.illustia.platform.JvmMediaEncoder
import com.yunfie.illustia.platform.JvmMonotonicClock
import com.yunfie.illustia.platform.JvmTelemetry
import com.yunfie.illustia.platform.JvmTelemetryControl
import com.yunfie.illustia.platform.MainThreadChecker
import com.yunfie.illustia.platform.MediaEncoder
import com.yunfie.illustia.platform.MonotonicClock
import com.yunfie.illustia.platform.StringProvider
import com.yunfie.illustia.platform.Telemetry
import com.yunfie.illustia.platform.TelemetryControl
import com.yunfie.illustia.platform.ViewModelDepsApi
import com.yunfie.illustia.settings.JvmSettingsStore
import com.yunfie.illustia.settings.SettingsFacade
import com.yunfie.illustia.updater.AppUpdateService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import java.io.File

/** JVM(デスクトップ) 側の [ViewModelDepsApi] 実装。 */
class JvmViewModelDeps(
    applicationScope: CoroutineScope,
    override val strings: StringProvider,
    storeDirectory: File = File(System.getProperty("user.home"), ".palleria"),
) : ViewModelDepsApi {
    override val scope: CoroutineScope = applicationScope

    private val appFileSystem: FileSystem = JvmFileSystem()
    private val jvmAppPaths: AppPaths = JvmAppPaths()
    private val settingsStore = JvmSettingsStore(appFileSystem, jvmAppPaths.cacheDir(), storeDirectory)
    private val repositoryImpl: JvmIllustiaRepository =
        JvmIllustiaRepository(
            persistence = settingsStore,
            fileSystem = appFileSystem,
            ugoiraArchive = JvmUgoiraArchive(appFileSystem),
        )

    override val logger: AppLogger = JvmAppLogger
    override val clock: MonotonicClock = JvmMonotonicClock
    override val mainThread: MainThreadChecker = JvmMainThreadChecker
    override val connectivity: Connectivity = JvmConnectivity()
    override val appPaths: AppPaths get() = jvmAppPaths
    override val appInfo: AppInfo = JvmAppInfo()
    override val backgroundWork: BackgroundWork = JvmBackgroundWork()
    override val imageCache: ImageCache = JvmImageCache()
    override val deviceProfile: DeviceProfile = JvmDeviceProfile()
    override val telemetry: Telemetry = JvmTelemetry
    override val telemetryControl: TelemetryControl = JvmTelemetryControl

    override val downloadService: DownloadService = JvmDownloadService()
    override val documentIo: DocumentIo = JvmDocumentIo()
    override val fileSystem: FileSystem get() = appFileSystem
    override val appServices: AppServices = JvmAppServices()
    override val appIconSwitcher: AppIconSwitcher = JvmAppIconSwitcher
    override val mediaEncoder: MediaEncoder = JvmMediaEncoder()
    override val imageStore: GallerySaver = JvmGallerySaver()
    override val appUpdateService: AppUpdateService = JvmAppUpdateService()

    override val settings: SettingsFacade = settingsStore

    override val repository: IllustiaRepositoryApi = repositoryImpl

    init {
        JvmBookmarkQueue.install(repositoryImpl)
    }
}

/** JVM(デスクトップ) 側の ViewModel 実装。 */
class JvmIllustiaViewModel(
    deps: ViewModelDepsApi,
) : IllustiaViewModelCore(deps) {
    private val ownedScope: CoroutineScope = deps.scope

    /** アプリ終了時にリソースを解放する。 */
    fun dispose() {
        onCleared()
        ownedScope.cancel()
    }
}
