package com.yunfie.illustia.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable

/** Android には OS ウィンドウのキャプションバーが無いため何も描画しない。 */
@Composable
actual fun WindowCaptionBar(content: @Composable BoxScope.() -> Unit) {
}
