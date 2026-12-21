package com.yunfie.illustia

import androidx.compose.runtime.Composable
import com.yunfie.illustia.ui.components.BackHandlerRegistrar

/**
 * iOS の戻る操作はハードウェアボタン/ジェスチャが無いため、常に何もしない。
 *
 * ただし `LocalBackHandler` に null を残すと `BackNavigationHandler` が no-op になり、
 * `doubleBackToExit` のような「戻る2度押し」フローが完全に停止する。契約自体は満たす
 * no-op 登録器を提供し、呼び出し側のロジック（トースト表示等）はそのまま走らせる。
 * iOS では `exitApplication()` も no-op なので、実際の終了はスワイプで OS に委ねる。
 */
internal val IosBackHandlerRegistrar: BackHandlerRegistrar =
    object : BackHandlerRegistrar {
        @Composable
        override fun Register(
            enabled: Boolean,
            onBack: () -> Unit,
        ) = Unit
    }
