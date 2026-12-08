package com.yunfie.illustia.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable

/**
 * OS ウィンドウのキャプションバー領域。デスクトップでは高さ 32dp の帯を描画し、
 * その全体をウィンドウのドラッグ領域にする。Android / iOS には OS ウィンドウの
 * キャプションバーが無いため何も描画しない。
 *
 * [content] にはレール色の帯など、キャプションバー内に重ねる内容を渡す。
 */
@Composable
expect fun WindowCaptionBar(content: @Composable BoxScope.() -> Unit)
