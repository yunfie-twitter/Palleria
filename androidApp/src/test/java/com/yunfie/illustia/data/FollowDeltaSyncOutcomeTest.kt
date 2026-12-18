package com.yunfie.illustia.data

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException

/**
 * H5: デルタ同期 worker は失敗を握り潰さず、再試行可能な状態を返す必要がある。
 * 従来は `runCatching { ... }` の後に常に `Result.success()` を返していたため、
 * 恒久的な失敗が WorkManager に伝わらず可視化されなかった。
 */
class FollowDeltaSyncOutcomeTest :
    StringSpec({
        "success maps to Success" {
            FollowDeltaSyncOutcome.fromFailureOrNull(failure = null) shouldBe FollowDeltaSyncOutcome.Success
        }

        "generic failure maps to Failure not Success" {
            FollowDeltaSyncOutcome
                .fromFailureOrNull(failure = IllegalStateException("boom")) shouldBe FollowDeltaSyncOutcome.Failure
        }

        "cancellation is never swallowed" {
            FollowDeltaSyncOutcome
                .fromFailureOrNull(failure = CancellationException("cancel")) shouldBe FollowDeltaSyncOutcome.Cancelled
        }
    })
