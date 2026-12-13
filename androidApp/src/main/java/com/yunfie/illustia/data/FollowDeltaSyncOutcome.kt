package com.yunfie.illustia.data

import kotlinx.coroutines.CancellationException

/**
 * デルタ同期の 1 回分の結果（H5）。
 *
 * 以前は `runCatching { ... }` の結果を捨てて常に成功を返していたため、
 * 恒久的な失敗が WorkManager に伝わらず、同期が静かに壊れても気付けなかった。
 * 失敗は [Failure] として可視化する（リトライ方針は呼び出し側 worker が決める）。
 */
enum class FollowDeltaSyncOutcome {
    Success,
    Failure,
    Cancelled,
    ;

    companion object {
        /** 例外（無ければ null）から結果を決める。キャンセルは握り潰さない。 */
        fun fromFailureOrNull(failure: Throwable?): FollowDeltaSyncOutcome =
            when (failure) {
                null -> Success
                is CancellationException -> Cancelled
                else -> Failure
            }
    }
}
