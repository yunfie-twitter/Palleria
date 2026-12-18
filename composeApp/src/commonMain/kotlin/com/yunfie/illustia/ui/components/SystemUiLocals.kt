package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * アプリウィンドウが SystemUI / キーボードに覆われているか。
 * 端末側の insets / フォーカス監視が値を供給する。
 */
val LocalSystemUiCovered = compositionLocalOf<Boolean> { false }

/**
 * 表示中のタブページが「スワイプの落ち着いた先」かどうか。
 * まだ表に出ていない隣ページではブラー再録画/合成を止めるために使う。
 */
val LocalTabPageActive = compositionLocalOf<() -> Boolean> { { true } }

/** 端末がハードウェアぼかしをサポートするか。 */
val LocalHardwareBlurSupported = compositionLocalOf<Boolean> { false }

/**
 * 実験的機能フラグ「Miuix Glass」がユーザーによって有効化されているか。
 *
 * true のとき主要 UI を miuix-glass のガラス調コンポーネントへ切り替える。
 * 実際にガラスを描くには [LocalHardwareBlurSupported] も true である必要があり、
 * 非対応端末では各コンポーネント側で通常の Miuix 表示へフォールバックする。
 */
val LocalMiuixGlassEnabled = compositionLocalOf<Boolean> { false }

/**
 * アプリ全体で Miuix Glass を描画してよいか（フラグ ON かつハードウェアブラー対応）。
 */
val LocalMiuixGlassActive: Boolean
    @Composable get() = LocalMiuixGlassEnabled.current && LocalHardwareBlurSupported.current

/**
 * 実験的機能フラグ「GlassTopAppBar」がユーザーによって有効化されているか。
 *
 * トップバーだけをガラス調にする専用フラグ。他のガラス UI（ダイアログ等）とは独立して
 * 切り替えられるよう [LocalMiuixGlassEnabled] とは別に持つ。実際にガラスを描くには
 * [LocalHardwareBlurSupported] も true である必要がある。
 */
val LocalGlassTopAppBarEnabled = compositionLocalOf<Boolean> { false }

/** トップバーをガラス調で描画してよいか（フラグ ON かつハードウェアブラー対応）。 */
val LocalGlassTopAppBarActive: Boolean
    @Composable get() = LocalGlassTopAppBarEnabled.current && LocalHardwareBlurSupported.current

/**
 * ガラス UI がサンプリングするアプリ背面のバックドロップ。
 *
 * [com.yunfie.illustia.ui.app.MainSurface] がタブ画面のページ本体を唯一の録画レイヤーとして
 * 提供する。null のときガラス UI は各コンポーネント既定の不透明フォールバック色で描画される（ブラー無し）。
 */
val LocalAppBackdrop = compositionLocalOf<LayerBackdrop?> { null }
