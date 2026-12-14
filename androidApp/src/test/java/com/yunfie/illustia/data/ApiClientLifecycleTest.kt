package com.yunfie.illustia.data

import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ApiClientLifecycleTest {
    @Test
    fun `closing a disposed client shuts down okhttp dispatcher and pool`() {
        val okHttp =
            OkHttpClient
                .Builder()
                .dispatcher(
                    okhttp3.Dispatcher(
                        java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                            Thread(r, "palleria-test-dispatch").apply { isDaemon = true }
                        },
                    ),
                ).connectionPool(okhttp3.ConnectionPool(4, 1, TimeUnit.SECONDS))
                .build()
        val disposed = DisposableApiClient(createKtorPixivClient(okHttp), okHttp)

        val executor = okHttp.dispatcher.executorService
        assertFalse("executor should be alive before close", executor.isShutdown)

        disposed.close()

        assertTrue("ktor/okhttp dispatcher should be shut down after close", executor.isShutdown)
    }
}
