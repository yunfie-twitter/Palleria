package com.yunfie.illustia.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/**
 * 分割画面・フリーフォームなど狭いウィンドウで [true] になる。
 *
 * `Activity.isInMultiWindowMode()` とウィンドウ幅の両方で判定する。Activity 側だけだと
 * フリーフォームの超横長ウィンドウで「広い」と判定されてしまうため、幅も見る。
 *
 * 幅は `LocalConfiguration.screenWidthDp` ではなく
 * [LocalWindowInfo] の `containerSize` を使う。screenWidthDp は「画面」幅であり、
 * 分割やフリーフォームの「ウィンドウ」幅を反映しないことがあるため。
 */
@Composable
actual fun rememberIsCompactWindow(): Boolean {
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val activity = remember(context) { context.findActivity() }

    // containerSize は分割・フリーフォームのリサイズごとに新しい値へ変わる。Activity 側の
    // フラグも、ウィンドウが変わったときだけ取り直す（毎コンポーズでは呼ばない）。
    val inMultiWindow =
        remember(activity, windowInfo.containerSize) {
            activity?.isInMultiWindowMode == true
        }

    val widthDp = with(density) { windowInfo.containerSize.width.toDp() }
    return inMultiWindow || widthDp < COMPACT_WIDTH_DP
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private val COMPACT_WIDTH_DP = 480.dp
