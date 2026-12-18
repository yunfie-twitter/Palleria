package com.yunfie.illustia.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * C1: アプリロックのクールダウンは端末再起動で消えてはならない。
 *
 * epoch（壁時計）基準で保存することで elapsedRealtime のリセットに影響されないことを検証する。
 */
class LockoutPolicyTest {
    @Test
    fun cooldownIsMeasuredAgainstWallClockNotElapsedRealtime() {
        val nowEpoch = 1_700_000_000_000L
        val until = LockoutPolicy.cooldownUntil(failCount = 6, nowEpochMillis = nowEpoch)
        assertEquals(nowEpoch + 2 * 60L * 1000L, until)

        assertEquals(90L, LockoutPolicy.remainingSeconds(until, nowEpochMillis = nowEpoch + 30_000L))
        assertEquals(0L, LockoutPolicy.remainingSeconds(until, nowEpochMillis = nowEpoch + 3 * 60L * 1000L))
    }

    @Test
    fun rebootDoesNotClearCooldown() {
        val nowEpoch = 1_700_000_000_000L
        val until = LockoutPolicy.cooldownUntil(failCount = 9, nowEpochMillis = nowEpoch)
        assertEquals(nowEpoch + 5 * 60L * 1000L, until)

        val remainingAfterReboot = LockoutPolicy.remainingSeconds(until, nowEpochMillis = nowEpoch + 10_000L)
        assertTrue(remainingAfterReboot > 0L, "再起動でクールダウンが消えてはいけない")
        assertEquals(290L, remainingAfterReboot)
    }

    @Test
    fun belowThresholdHasNoCooldown() {
        assertEquals(0L, LockoutPolicy.cooldownUntil(failCount = 1, nowEpochMillis = 1_000L))
        assertEquals(0L, LockoutPolicy.cooldownUntil(failCount = 2, nowEpochMillis = 1_000L))
        assertEquals(1_000L + 30_000L, LockoutPolicy.cooldownUntil(failCount = 3, nowEpochMillis = 1_000L))
    }

    @Test
    fun clockJumpBackwardsDoesNotYieldNegativeRemaining() {
        assertEquals(0L, LockoutPolicy.remainingSeconds(untilEpochMillis = 2_000_000L, nowEpochMillis = 1_999_999_000L))
    }

    @Test
    fun recoveryDialogThresholdIsTwelve() {
        assertTrue(LockoutPolicy.shouldShowRecovery(failCount = 12))
        assertTrue(!LockoutPolicy.shouldShowRecovery(failCount = 11))
    }
}
