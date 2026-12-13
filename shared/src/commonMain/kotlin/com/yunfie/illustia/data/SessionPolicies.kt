package com.yunfie.illustia.data

import com.yunfie.illustia.models.MAX_SESSION_LIFETIME_SECONDS

/**
 * セッション再試行の可否を決める純粋ロジック（H1）。
 *
 * 一時接続エラー（"Connection closed before full header was received" 等）は
 * リクエストボディ送信後に発生し得るため、**冪等メソッドに限り** 再試行する。
 * 非冪等 POST（コメント投稿・通報・フォロー等）を再送すると重複が発生する。
 */
object SessionRetryPolicy {
    fun shouldRetry(
        isAuthExpired: Boolean,
        isTransient: Boolean,
        isIdempotent: Boolean,
        attempt: Int,
    ): Boolean {
        if (attempt != 0) return false
        // 401 はサーバがリクエストを処理していないことが保証されるため、POST でも 1 回だけ再試行可。
        // 一時接続エラーはボディ送信後に起き得るので冪等メソッドに限る。
        return when {
            isAuthExpired -> true
            isTransient -> isIdempotent
            else -> false
        }
    }
}

/**
 * OAuth リフレッシュの競合制御に関する純粋ロジック（H2）。
 *
 * ロック内で得た現在のセッションが「呼び出し元が実際に使った RT」と異なれば、
 * 別コルーチンが既にトークンをローテート済みなので、そのセッションを再利用する。
 * 同じ RT のままなら自分でリフレッシュする必要がある。
 */
object SessionRefreshPolicy {
    fun canReuseCurrent(
        currentAccessToken: String,
        currentRefreshToken: String,
        failedAccessToken: String,
        failedRefreshToken: String,
    ): Boolean = currentAccessToken != failedAccessToken && currentRefreshToken != failedRefreshToken

    /**
     * サーバから来た `expires_in` 秒を安全な範囲に補正する（M1）。
     * 負値は 0（即時期限切れ）、上限は [MAX_SESSION_LIFETIME_SECONDS]（24h）。
     */
    fun sanitizeExpiresInSeconds(seconds: Long): Long = seconds.coerceIn(0L, MAX_SESSION_LIFETIME_SECONDS)
}
