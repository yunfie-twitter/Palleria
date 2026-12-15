package com.yunfie.illustia.lifecycle

import com.discord.oauth2rpc.Gateway
import com.yunfie.illustia.data.computeAccountKey
import com.yunfie.illustia.discord.DiscordRpcManager
import com.yunfie.illustia.platform.sha256Hex
import com.yunfie.illustia.widget.WidgetRefreshScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.MessageDigest

class WidgetAndDiscordLeakSafetyTest {
    @Test
    fun widgetRefreshLauncherCatchesFailuresWithoutBreakingSubsequentWork() =
        runBlocking {
            val firstAttempted = CompletableDeferred<Unit>()
            WidgetRefreshScope.launchSafe("TestWidget") {
                firstAttempted.complete(Unit)
                throw IOException("simulated Glance IPC failure")
            }
            withTimeout(2_000L) { firstAttempted.await() }

            val secondCompleted = CompletableDeferred<Boolean>()
            WidgetRefreshScope.launchSafe("TestWidget") {
                secondCompleted.complete(true)
            }
            assertTrue(withTimeout(2_000L) { secondCompleted.await() })
        }

    @Test(expected = CancellationException::class)
    fun widgetRefreshGuardRethrowsCancellation() =
        runBlocking {
            WidgetRefreshScope.runGuarded("TestWidget") {
                throw CancellationException("cancelled")
            }
        }

    @Test
    fun discordRpcManagerCloseCancelsScopeAndGatewayReleasesOwnedResources() {
        val manager = DiscordRpcManager()
        assertTrue(manager.isScopeActiveForTesting)
        manager.close()
        assertFalse("DiscordRpcManager.close() must cancel its CoroutineScope", manager.isScopeActiveForTesting)

        val ownedGateway = Gateway(token = "dummy")
        ownedGateway.close()
        assertTrue("Default Gateway must shut down its private OkHttp dispatcher", ownedGateway.isDispatcherShutdownForTesting)
        assertFalse("Default Gateway must cancel its private CoroutineScope", ownedGateway.isScopeActiveForTesting)

        val sharedClient = OkHttpClient()
        try {
            val borrowedGateway = Gateway(token = "dummy", okHttpClient = sharedClient, ownsHttpClient = false)
            borrowedGateway.close()
            assertFalse(
                "Borrowed OkHttpClient must remain alive when Gateway disconnects",
                sharedClient.dispatcher.executorService.isShutdown,
            )
        } finally {
            sharedClient.dispatcher.executorService.shutdown()
            sharedClient.connectionPool.evictAll()
        }
    }

    @Test
    fun sha256AndAccountKeyUseUtf8Encoding() {
        val sample = "初音ミク-token"
        val expected =
            MessageDigest
                .getInstance("SHA-256")
                .digest(sample.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        assertEquals(expected, sample.sha256Hex())
        assertEquals(expected, computeAccountKey(sample))
    }
}
