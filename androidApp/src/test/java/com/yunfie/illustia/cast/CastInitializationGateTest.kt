package com.yunfie.illustia.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastInitializationGateTest {
    @Test
    fun `init attempt marks initialized on success`() {
        val gate = CastInitializationGate()
        assertFalse(gate.initialized)

        val first = gate.runInitialization { /* success */ }

        assertTrue(first)
        assertTrue(gate.initialized)
    }

    @Test
    fun `failure does not poison later attempts`() {
        val gate = CastInitializationGate()
        var attempts = 0

        val first =
            gate.runInitialization {
                attempts++
                throw IllegalStateException("media router not ready")
            }
        assertFalse("first attempt failed", first)
        assertFalse("must remain uninitialized after failure", gate.initialized)

        val second = gate.runInitialization { attempts++ }
        assertTrue("retry succeeds", second)
        assertTrue(gate.initialized)
        assertEquals(2, attempts)
    }

    @Test
    fun `success is attempted only once`() {
        val gate = CastInitializationGate()
        var attempts = 0

        gate.runInitialization { attempts++ }
        gate.runInitialization { attempts++ }
        gate.runInitialization { attempts++ }

        assertEquals(1, attempts)
    }
}
