package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

private val CompactWidth = 480.dp

/**
 * iOS ではマルチウィンドウの「狭いペイン」概念がないため、ウィンドウ幅だけで判定する。
 * iPad の Split View では `LocalWindowInfo.containerSize` がアプリのペイン幅を返す。
 */
@Composable
actual fun rememberIsCompactWindow(): Boolean {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val widthDp = with(density) { windowInfo.containerSize.width.toDp() }
    return widthDp < CompactWidth
}
