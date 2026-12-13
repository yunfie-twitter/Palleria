package com.yunfie.illustia.data

import kotlin.test.Test
import kotlin.test.assertEquals

/** M1: expires_in の負値/上限外を安全な範囲へクランプする。 */
class ComputeExpiresAtMillisTest {
    @Test
    fun normalExpiresInIsAddedToNow() {
        assertEquals(1_000_000L + 3600_000L, computeExpiresAtMillis(nowMillis = 1_000_000L, expiresInSeconds = 3600L))
    }

    @Test
    fun negativeExpiresInClampsToNow() {
        assertEquals(1_000_000L, computeExpiresAtMillis(nowMillis = 1_000_000L, expiresInSeconds = -500L))
    }

    @Test
    fun zeroExpiresInStaysAtNow() {
        assertEquals(1_000_000L, computeExpiresAtMillis(nowMillis = 1_000_000L, expiresInSeconds = 0L))
    }

    @Test
    fun excessiveExpiresInIsCappedToMax() {
        val now = 0L
        val maxSeconds = 60L
        assertEquals(maxSeconds * 1000L, computeExpiresAtMillis(nowMillis = now, expiresInSeconds = 9_999_999L, maxSeconds = maxSeconds))
    }
}
