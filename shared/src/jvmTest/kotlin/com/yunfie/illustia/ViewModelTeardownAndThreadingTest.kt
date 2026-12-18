package com.yunfie.illustia

import com.yunfie.illustia.data.IllustiaRepositoryCore
import com.yunfie.illustia.models.NetworkMode
import com.yunfie.illustia.models.PixivSession
import com.yunfie.illustia.platform.JvmFileSystem
import com.yunfie.illustia.platform.JvmMainThreadChecker
import com.yunfie.illustia.platform.MainThreadChecker
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.platform.StringProvider
import com.yunfie.illustia.platform.ViewModelDepsApi
import com.yunfie.illustia.platform.currentTimeMillis
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.JvmSettingsStore
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewModelTeardownAndThreadingTest {
    private val stubStrings =
        object : StringProvider {
            override fun get(key: StringKey): String = key.name

            override fun get(
                key: StringKey,
                vararg args: Any,
            ): String = key.name
        }

    private class HarnessViewModel(
        deps: ViewModelDepsApi,
    ) : IllustiaViewModelCore(deps) {
        fun mutateTheme(mode: String) {
            updateSettings { it.copy(themeMode = mode) }
        }

        fun triggerImageViewer() {
            requestImageViewerNavigation()
        }

        fun shutdown() {
            onCleared()
        }
    }

    @Test
    fun jvmMainThreadCheckerDistinguishesEdtFromWorkerThread() =
        runBlocking {
            val onWorker = withContext(Dispatchers.Default) { JvmMainThreadChecker.isMainThread() }
            assertFalse(onWorker, "worker thread must not be reported as main thread")

            val onEdt = AtomicBoolean(false)
            SwingUtilities.invokeAndWait {
                onEdt.set(JvmMainThreadChecker.isMainThread())
            }
            assertTrue(onEdt.get(), "Swing EDT must be reported as main thread")
        }

    @Test
    fun updateSettingsAfterOnClearedDoesNotThrowIllegalStateException() {
        val tempDir = Files.createTempDirectory("vm-teardown").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val baseDeps = JvmViewModelDeps(applicationScope = scope, strings = stubStrings, storeDirectory = tempDir)
            val vm = HarnessViewModel(baseDeps)
            vm.shutdown()
            vm.mutateTheme("dark")
            assertEquals("dark", vm.uiState.value.settings.themeMode)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun requestImageViewerNavigationFallsBackToChannelOffMainThread() =
        runBlocking {
            val tempDir = Files.createTempDirectory("vm-viewer-nav").toFile()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val baseDeps = JvmViewModelDeps(applicationScope = scope, strings = stubStrings, storeDirectory = tempDir)
                val offMainDeps =
                    object : ViewModelDepsApi by baseDeps {
                        override val mainThread: MainThreadChecker =
                            object : MainThreadChecker {
                                override fun isMainThread(): Boolean = false
                            }
                    }
                val vm = HarnessViewModel(offMainDeps)
                vm.imageViewerNavigator = { error("must not invoke UI navigator off main thread") }
                vm.triggerImageViewer()
                val emitted = withTimeout(2_000L) { vm.imageViewerNavigationRequests.first() }
                assertEquals(Unit, emitted)
                vm.shutdown()
            } finally {
                scope.cancel()
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun repositoryCoreClosesPreviousHttpClientOnModeSwapAndReusesCachedSession() =
        runBlocking {
            val tempDir = Files.createTempDirectory("repo-core-leak").toFile()
            try {
                val fs = JvmFileSystem()
                val store = JvmSettingsStore(fs, tempDir.resolve("cache").absolutePath, tempDir)
                val validSession =
                    PixivSession(
                        accessToken = "cached-access",
                        refreshToken = "cached-refresh",
                        userId = 42L,
                        expiresAtMillis = currentTimeMillis() + 1_800_000L,
                    )
                store.writeSettings(AppSettings(refreshToken = "cached-refresh", pixivNetworkMode = "standard"))
                store.persistAuth(validSession)

                val createdEngines = mutableListOf<HttpClientEngine>()
                val closedEngines = mutableListOf<HttpClientEngine>()
                var oauthCalls = 0
                val repo =
                    object : IllustiaRepositoryCore(
                        persistence = store,
                        fileSystem = fs,
                        engineFactory = { _: NetworkMode ->
                            val delegate =
                                MockEngine { request ->
                                    if (request.url.encodedPath.contains("auth/token")) oauthCalls += 1
                                    respond(
                                        content = """{"illusts":[],"next_url":null}""",
                                        status = HttpStatusCode.OK,
                                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                    )
                                }
                            object : HttpClientEngine by delegate {
                                override fun close() {
                                    synchronized(closedEngines) { closedEngines += this }
                                    delegate.close()
                                }
                            }.also { createdEngines += it }
                        },
                    ) {
                        override suspend fun prepareUgoira(
                            url: String,
                            cacheDir: String,
                            frames: List<com.yunfie.illustia.models.pixiv.UgoiraFrame>,
                        ) = error("unused")
                    }

                repo.loadRanking("day", forceRefresh = true)
                assertEquals(0, oauthCalls, "valid cachedSession must be reused without oauth refresh")
                assertEquals(1, createdEngines.size)
                val firstEngine = createdEngines.first()

                repo.saveSettings(
                    AppSettings(refreshToken = "cached-refresh", pixivNetworkMode = "ech"),
                    AppSettings(refreshToken = "cached-refresh", pixivNetworkMode = "standard"),
                )
                assertEquals(2, createdEngines.size)
                // 旧エンジンの close は saveSettings 内で同期的に走る。Job の完了状態は
                // MockEngine の内部スケジューリングに左右されてフレーキーになるため、
                // close 呼び出しそのものを観測する。
                assertEquals(
                    listOf(firstEngine),
                    synchronized(closedEngines) { closedEngines.toList() },
                    "previous Ktor HttpClient engine must be closed on mode switch",
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
}
