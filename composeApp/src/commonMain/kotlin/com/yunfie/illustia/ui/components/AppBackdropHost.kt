package com.yunfie.illustia.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/**
 * アプリ背面をガラス UI 用に録画し、[LocalAppBackdrop] で子孫へ提供する。
 *
 * Miuix Glass が有効な時だけ録画ノードを挿入する。無効時は素通しするので追加コストは無い。
 * [content] は録画対象（ページ本体）で、録画された [Backdrop] はこの内側で描かれる
 * ダイアログ・ボトムシート・ヘッダーアイコンなどのガラス表面がサンプリングする。
 *
 * ガラスオーバーレイ（ダイアログ・シート）は Scaffold のオーバーレイ層に描画され、
 * 録画対象のページ本体より前（=背面）を参照するため、サンプリング循環は起きない。
 */
@Composable
fun AppBackdropHost(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        CompositionLocalProvider(LocalAppBackdrop provides null, content = content)
        return
    }
    val backdrop = rememberLayerBackdrop()
    CompositionLocalProvider(LocalAppBackdrop provides (backdrop as Backdrop)) {
        Box(modifier = Modifier.layerBackdrop(backdrop)) {
            content()
        }
    }
}
