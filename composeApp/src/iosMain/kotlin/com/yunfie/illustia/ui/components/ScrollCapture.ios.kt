package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * iOS には `View.setScrollCaptureCallback` 相当のスクロールキャプチャ API がないため、
 * 何もせず素通しする。
 */
@Composable
actual fun Modifier.scrollCaptureEnabled(): Modifier = this

/** iOS はマウスホイール入力を使わないため加速度スクロールは適用しない。 */
@Composable
actual fun Modifier.wheelAcceleration(): Modifier = this
