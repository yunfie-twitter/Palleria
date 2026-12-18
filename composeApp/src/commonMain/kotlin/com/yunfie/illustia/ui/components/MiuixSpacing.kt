package com.yunfie.illustia.ui.components

import androidx.compose.ui.unit.dp

/**
 * MIUI 的な高密度レイアウトのための余白トークン。
 *
 * 設定画面・実験的機能・コメント欄で個別に散らばっていた padding / spacing をここへ集約する。
 * 「余白が少ない方が見やすい」画面では広めの既定値（16dp / 12dp の二重パディングや 10dp の行間）
 * を詰め、情報密度を上げる。`miuix-glass` には依存しない。
 */
object MiuixSpacing {
    /** 画面左右の外側余白。 */
    val ScreenHorizontal = 16.dp

    /** リスト先頭の余白（Scaffold top padding に加算）。 */
    val ListTop = 12.dp

    /** パネル同士・リスト行同士のすき間。 */
    val ItemGap = 6.dp

    /** セクション見出しとその内容のすき間。 */
    val SectionTitleGap = 4.dp

    /** 設定行（[top.yukonga.miuix.kmp.basic.BasicComponent]）の左右内側余白。 */
    val RowHorizontal = 14.dp

    /** 設定行の上下内側余白。高密度化のため既定より詰める。 */
    val RowVertical = 8.dp

    /** [ElevatedPanel] の既定 content padding。 */
    val PanelContent = 10.dp

    /** [ElevatedPanel] 内部要素間のすき間。 */
    val PanelInnerGap = 8.dp

    /** パネル（カード）の角丸。 */
    val CardCorner = 16.dp

    /** パネル上下端の控えめな余白（項目が少ない一覧で行をカード端から少し離す）。 */
    val EdgePadding = 4.dp
}
