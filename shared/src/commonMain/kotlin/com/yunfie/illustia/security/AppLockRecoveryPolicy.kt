package com.yunfie.illustia.security

import com.yunfie.illustia.models.PixivSession
import com.yunfie.illustia.models.StoredAccount
import com.yunfie.illustia.platform.sha256Hex

object AppLockRecoveryPolicy {
    fun isAuthorizedRecoverySession(
        session: PixivSession,
        currentAccountId: Long?,
        resolvedAccountId: Long?,
        bookmarkUserId: Long?,
        accounts: List<StoredAccount>,
        startupAccountHash: String,
    ): Boolean {
        val expectedUserId =
            currentAccountId?.takeIf { it > 0L }
                ?: resolvedAccountId?.takeIf { it > 0L }
                ?: bookmarkUserId?.takeIf { it > 0L }
                ?: accounts.firstOrNull()?.userId?.takeIf { it > 0L }
        val sessionUserId = session.userId?.takeIf { it > 0L }
        return when {
            expectedUserId != null -> sessionUserId == expectedUserId
            accounts.isNotEmpty() -> sessionUserId != null && accounts.any { it.userId > 0L && it.userId == sessionUserId }
            startupAccountHash.isNotBlank() -> session.refreshToken.isNotBlank() && session.refreshToken.sha256Hex() == startupAccountHash
            else -> false
        }
    }
}
