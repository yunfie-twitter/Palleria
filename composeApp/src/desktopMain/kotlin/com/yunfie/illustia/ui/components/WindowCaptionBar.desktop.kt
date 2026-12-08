package com.yunfie.illustia.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.window.WindowDraggableArea
import top.yukonga.miuix.kmp.window.defaultCaptionBarHeight

/** miuix-window のキャプションバー。帯全体をドラッグ領域にする。 */
@Composable
actual fun WindowCaptionBar(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(defaultCaptionBarHeight()),
    ) {
        content()
        WindowDraggableArea(modifier = Modifier.fillMaxSize())
    }
}
