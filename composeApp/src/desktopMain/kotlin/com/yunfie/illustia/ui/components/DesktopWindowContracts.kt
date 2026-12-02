package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/** デスクトップではダイアログは OS ウィンドウで管理されるため、何もしない。 */
@Composable
actual fun ExpandDialogToContainer(
    widthPx: Int,
    heightPx: Int,
) = Unit

/** デスクトップにはスクロールキャプチャ API がないため素通しする。 */
@Composable
actual fun Modifier.scrollCaptureEnabled(): Modifier = this

@Composable
actual fun rememberIsCompactWindow(): Boolean {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    return with(density) { windowInfo.containerSize.width.toDp() } < 600.dp
}
