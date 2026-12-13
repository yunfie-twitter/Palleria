package com.yunfie.illustia.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * H1: 一時接続エラーの再試行は冪等メソッドに限定する。
 * 非冪等 POST（コメント投稿・通報・フォロー等）は再送してはならない。
 */
class SessionRetryPolicyTest {
    @Test
    fun idempotentGetMayBeRetriedOnTransientError() {
        assertTrue(
            SessionRetryPolicy.shouldRetry(
                isAuthExpired = false,
                isTransient = true,
                isIdempotent = true,
                attempt = 0,
            ),
        )
    }

    @Test
    fun nonIdempotentPostIsNeverRetriedOnTransientError() {
        assertFalse(
            SessionRetryPolicy.shouldRetry(
                isAuthExpired = false,
                isTransient = true,
                isIdempotent = false,
                attempt = 0,
            ),
            "非冪等 POST は一時エラーでも再送してはならない（重複投稿の原因）",
        )
    }

    @Test
    fun authExpiredRetryIsAllowedForAnyMethod() {
        // 401 はリクエストが処理されていないことが保証されるため POST でも 1 回だけ再試行可。
        assertTrue(
            SessionRetryPolicy.shouldRetry(
                isAuthExpired = true,
                isTransient = false,
                isIdempotent = false,
                attempt = 0,
            ),
        )
        assertFalse(
            SessionRetryPolicy.shouldRetry(
                isAuthExpired = true,
                isTransient = false,
                isIdempotent = false,
                attempt = 1,
            ),
            "リフレッシュ後の再試行は 1 回まで",
        )
    }

    @Test
    fun noRetryAfterFirstAttempt() {
        assertFalse(
            SessionRetryPolicy.shouldRetry(
                isAuthExpired = false,
                isTransient = true,
                isIdempotent = true,
                attempt = 1,
            ),
        )
    }
}

/**
 * H2: 並行リフレッシュ時に、ロック内のセッションが「呼び出し元が実際に使った RT」と
 * 異なる場合のみ再ログインする。同じ RT のままなら他のコルーチンが更新済みなので再利用する。
 */
class SessionRefreshPolicyTest {
    @Test
    fun reusesSessionWhenAnotherCoroutineAlreadyRotatedToken() {
        // failed の RT と現在のセッションの RT が異なる = 既に更新済み → そのまま再利用。
        assertTrue(
            SessionRefreshPolicy.canReuseCurrent(
                currentAccessToken = "new-access",
                currentRefreshToken = "rotated-rt",
                failedAccessToken = "old-access",
                failedRefreshToken = "old-rt",
            ),
        )
    }

    @Test
    fun doesNotReuseWhenRefreshTokenUnchanged() {
        // RT が同じ = 誰もまだ更新していない → 自分でリフレッシュする必要がある。
        assertFalse(
            SessionRefreshPolicy.canReuseCurrent(
                currentAccessToken = "old-access",
                currentRefreshToken = "old-rt",
                failedAccessToken = "old-access",
                failedRefreshToken = "old-rt",
            ),
        )
    }

    @Test
    fun doesNotReuseWhenAccessTokenUnchanged() {
        assertFalse(
            SessionRefreshPolicy.canReuseCurrent(
                currentAccessToken = "same-access",
                currentRefreshToken = "rotated-rt",
                failedAccessToken = "same-access",
                failedRefreshToken = "old-rt",
            ),
        )
    }

    @Test
    fun expiryHonoursNegativeExpiresIn() {
        // expires_in が負値でも即時期限切れとして扱い、正の短い値に丸める（リフレッシュストーム防止）。
        assertEquals(0L, SessionRefreshPolicy.sanitizeExpiresInSeconds(-1L))
        assertEquals(3_600L, SessionRefreshPolicy.sanitizeExpiresInSeconds(3_600L))
        assertEquals(86_400L, SessionRefreshPolicy.sanitizeExpiresInSeconds(999_999L))
    }
}
