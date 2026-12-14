package com.yunfie.illustia.cast

/**
 * Cast 初期化のやり直しを許すゲート。
 *
 * Google Cast SDK の `CastContext.getSharedInstance` は MediaRouter サービスが未準備などの
 * 理由で初回に失敗することがある。失敗を「初期化済み」として確定してしまうと、アプリを
 * 再起動するまでキャストが二度と使えなくなる。ここでは *成功した時だけ* 完了とし、失敗時は
 * 次の呼び出しでやり直せるようにする。
 */
internal class CastInitializationGate {
    @Volatile
    var initialized: Boolean = false
        private set

    private val lock = Any()

    /**
     * [block] を初回のみ実行する。成功すれば true を返して以後は再実行しない。
     * 失敗（例外）なら false を返し、状態を確定させないので次回また試行できる。
     */
    fun runInitialization(block: () -> Unit): Boolean {
        if (initialized) return true
        synchronized(lock) {
            return if (initialized) true else attemptLocked(block)
        }
    }

    private fun attemptLocked(block: () -> Unit): Boolean {
        val succeeded = runCatching { block() }.isSuccess
        if (succeeded) initialized = true
        return succeeded
    }
}
