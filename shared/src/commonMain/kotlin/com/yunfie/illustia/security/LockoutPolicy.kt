package com.yunfie.illustia.security

/**
 * アプリロックの失敗回数・クールダウンに関する純粋ロジック。
 *
 * クールダウン期限は **epoch（壁時計）ミリ秒** で保持する。
 * 端末再起動で `elapsedRealtime` が 0 に戻っても期限が失われないようにするため
 * （以前は `elapsedRealtimeMillis` 基準だったため、再起動でロックアウトが消えていた）。
 */
object LockoutPolicy {
    /** 失敗回数に対するクールダウン秒。閾値の高い順に評価する。 */
    private val cooldownTable =
        listOf(
            9 to 5 * 60L, // 5 min
            6 to 2 * 60L, // 2 min
            3 to 30L, // 30 sec
        )

    /** 復旧ダイアログ（アカウント再ログイン導線）を出す失敗回数。 */
    const val RECOVERY_THRESHOLD = 12

    /**
     * [failCount] 回失敗した時点でのクールダウン期限（epoch ミリ秒）。
     * 閾値未満なら 0（= 実質クールダウンなし）を返す。
     */
    fun cooldownUntil(
        failCount: Int,
        nowEpochMillis: Long,
    ): Long {
        val cooldownSec = cooldownTable.firstOrNull { failCount >= it.first }?.second ?: return 0L
        return nowEpochMillis + cooldownSec * 1000L
    }

    /** 期限 [untilEpochMillis] までの残り秒。過去なら 0。 */
    fun remainingSeconds(
        untilEpochMillis: Long,
        nowEpochMillis: Long,
    ): Long {
        if (untilEpochMillis == 0L) return 0L
        return ((untilEpochMillis - nowEpochMillis) / 1000L).coerceAtLeast(0L)
    }

    fun shouldShowRecovery(failCount: Int): Boolean = failCount >= RECOVERY_THRESHOLD
}
