package com.yunfie.illustia.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yunfie.illustia.ui.components.collectAsStateWithLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ComposeLifecycleAndStateRegressionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun collectAsStateWithLifecycleStopsColdFlowWhenLifecycleMovesToCreated() {
        val activeCollectors = AtomicInteger(0)
        val coldFlow =
            flow {
                activeCollectors.incrementAndGet()
                try {
                    emit(1)
                    awaitCancellation()
                } finally {
                    activeCollectors.decrementAndGet()
                }
            }

        lateinit var registry: LifecycleRegistry
        val owner =
            object : LifecycleOwner {
                override val lifecycle: Lifecycle
                    get() = registry
            }
        compose.runOnUiThread {
            registry = LifecycleRegistry(owner).apply { currentState = Lifecycle.State.RESUMED }
        }

        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                val value = coldFlow.collectAsStateWithLifecycle(initialValue = 0)
                Box(Modifier) { value.value }
            }
        }
        compose.waitForIdle()
        assertEquals("flow should be collected while RESUMED", 1, activeCollectors.get())

        compose.runOnIdle {
            registry.currentState = Lifecycle.State.CREATED
        }
        compose.waitForIdle()
        assertEquals("flow must stop collecting when host lifecycle drops to CREATED (stopped)", 0, activeCollectors.get())

        compose.runOnIdle {
            registry.currentState = Lifecycle.State.RESUMED
        }
        compose.waitForIdle()
        assertEquals("flow should resume collecting when host returns to RESUMED", 1, activeCollectors.get())
    }
}
