package com.yunfie.illustia.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import top.yukonga.miuix.kmp.basic.TabRowColors
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog

/**
 * アプリ共通のダイアログ。
 *
 * 実験的機能「Miuix Glass」が有効（かつハードウェアブラー対応）な時は
 * miuix-glass の [GlassDialog] でガラス調に表示し、それ以外は従来の [OverlayDialog] を使う。
 * ガラス表示は [LocalAppBackdrop] をサンプリングする。
 */
@Composable
fun AppDialog(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    backgroundColor: Color? = null,
    onDismissRequest: (() -> Unit)? = null,
    defaultWindowInsetsPadding: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalMiuixGlassActive) {
        val backdrop = LocalAppBackdrop.current
        GlassDialog(
            show = show,
            modifier = modifier,
            title = title,
            summary = summary,
            onDismissRequest = onDismissRequest ?: {},
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            backdrop = backdrop,
            content = content,
        )
        return
    }
    OverlayDialog(
        show = show,
        modifier = modifier,
        title = title,
        summary = summary,
        backgroundColor = backgroundColor ?: DialogDefaults.backgroundColor(),
        onDismissRequest = onDismissRequest,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        content = content,
    )
}

/**
 * アプリ共通のボトムシート。
 *
 * Miuix Glass が有効な時は [GlassBottomSheet] でガラス調に表示する。
 */
@Composable
fun AppBottomSheet(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    backgroundColor: Color? = null,
    onDismissRequest: (() -> Unit)? = null,
    insideMargin: DpSize? = null,
    defaultWindowInsetsPadding: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalMiuixGlassActive) {
        val backdrop = LocalAppBackdrop.current
        GlassBottomSheet(
            show = show,
            modifier = modifier,
            title = title,
            startAction = startAction,
            endAction = endAction,
            onDismissRequest = onDismissRequest ?: {},
            insideMargin = insideMargin ?: BottomSheetDefaults.insideMargin,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            backdrop = backdrop,
            content = content,
        )
        return
    }
    OverlayBottomSheet(
        show = show,
        modifier = modifier,
        title = title,
        startAction = startAction,
        endAction = endAction,
        backgroundColor = backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        onDismissRequest = onDismissRequest,
        insideMargin = insideMargin ?: BottomSheetDefaults.insideMargin,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        content = content,
    )
}

/**
 * アプリ共通のセグメント型タブ行。
 *
 * Miuix Glass が有効な時は [GlassSegmentedTabRow] でガラス調に表示し、それ以外は
 * [TabRowWithContour] を使う。ガラス時は幅指定や色指定を捨てて glass 既定のスタイルに任せる。
 */
@Composable
fun AppSegmentedTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") colors: TabRowColors? = null,
    @Suppress("UNUSED_PARAMETER") minWidth: Dp? = null,
    @Suppress("UNUSED_PARAMETER") maxWidth: Dp? = null,
    @Suppress("UNUSED_PARAMETER") listState: LazyListState? = null,
) {
    if (LocalMiuixGlassActive) {
        val backdrop = LocalAppBackdrop.current
        if (backdrop != null) {
            GlassSegmentedTabRow(
                tabs = tabs,
                selectedIndex = selectedTabIndex,
                onSelect = onTabSelected,
                backdrop = backdrop,
                modifier = modifier,
            )
            return
        }
    }
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier,
        colors = colors ?: TabRowDefaults.tabRowColors(),
    )
}
