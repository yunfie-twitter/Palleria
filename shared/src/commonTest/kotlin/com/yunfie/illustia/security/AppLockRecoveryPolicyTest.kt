package com.yunfie.illustia.security

import com.yunfie.illustia.models.PixivSession
import com.yunfie.illustia.models.StoredAccount
import com.yunfie.illustia.platform.sha256Hex
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLockRecoveryPolicyTest {
    @Test
    fun failsClosedWhenNoStoredAccountIdentityExists() {
        val attackerSession =
            PixivSession(
                accessToken = "atk-access",
                refreshToken = "atk-refresh",
                userId = 999_999L,
                expiresAtMillis = 1_800_000_000_000L,
            )
        assertFalse(
            AppLockRecoveryPolicy.isAuthorizedRecoverySession(
                session = attackerSession,
                currentAccountId = null,
                resolvedAccountId = null,
                bookmarkUserId = 0L,
                accounts = emptyList(),
                startupAccountHash = "",
            ),
        )
    }

    @Test
    fun matchesViaBookmarkUserIdWhenAccountsListIsEmpty() {
        val ownerSession =
            PixivSession(
                accessToken = "own-access",
                refreshToken = "own-refresh",
                userId = 123_456L,
                expiresAtMillis = 1_800_000_000_000L,
            )
        assertTrue(
            AppLockRecoveryPolicy.isAuthorizedRecoverySession(
                session = ownerSession,
                currentAccountId = null,
                resolvedAccountId = null,
                bookmarkUserId = 123_456L,
                accounts = emptyList(),
                startupAccountHash = "",
            ),
        )
    }

    @Test
    fun matchesViaStartupAccountHashWhenUserIdIsUnavailable() {
        val ownerRefresh = "owner-refresh-token"
        val ownerSession =
            PixivSession(
                accessToken = "own-access",
                refreshToken = ownerRefresh,
                userId = null,
                expiresAtMillis = 1_800_000_000_000L,
            )
        assertTrue(
            AppLockRecoveryPolicy.isAuthorizedRecoverySession(
                session = ownerSession,
                currentAccountId = null,
                resolvedAccountId = null,
                bookmarkUserId = 0L,
                accounts = emptyList(),
                startupAccountHash = ownerRefresh.sha256Hex(),
            ),
        )
    }

    @Test
    fun rejectsAttackerSessionMismatchingStoredIdentity() {
        val attackerSession =
            PixivSession(
                accessToken = "atk-access",
                refreshToken = "atk-refresh",
                userId = 999_999L,
                expiresAtMillis = 1_800_000_000_000L,
            )
        assertFalse(
            AppLockRecoveryPolicy.isAuthorizedRecoverySession(
                session = attackerSession,
                currentAccountId = null,
                resolvedAccountId = null,
                bookmarkUserId = 123_456L,
                accounts =
                    listOf(
                        StoredAccount(
                            account = "owner",
                            name = "Owner",
                            profileImageUrl = null,
                            refreshToken = "owner-refresh",
                            userId = 123_456L,
                        ),
                    ),
                startupAccountHash = "owner-refresh".sha256Hex(),
            ),
        )
    }
}
