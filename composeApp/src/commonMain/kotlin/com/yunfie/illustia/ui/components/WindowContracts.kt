package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 長いリスト・詳細画面を OS の「スクロール キャプチャ」（長いスクリーンショット）に
 * 対応させる共通 Modifier。
 *
 * Android は `View.setScrollCaptureCallback`（API 31+）で画面ルートを 1 つの
 * スクロール範囲として提示する。iOS などキャプチャ API を持たないプラットフォームでは
 * 何もせず素通しする。
 */
@Composable
expect fun Modifier.scrollCaptureEnabled(): Modifier

/**
 * マウスホイールの回転速度に応じてスクロール量を増やす「加速度スクロール」を付与する
 * 共通 Modifier。デスクトップのみ実装し、それ以外では何もせず素通しする。
 * 画面ルートに 1 度付けると配下のスクロール可能コンテナ全体に効く。
 */
@Composable
expect fun Modifier.wheelAcceleration(): Modifier

/**
 * 分割画面・フリーフォームなど狭いウィンドウで `true` になる。
 *
 * レール表示の可否を決めるのに使う。Android はマルチウィンドウ状態も加味し、
 * iOS はウィンドウ幅だけで判定する。
 */
@Composable
expect fun rememberIsCompactWindow(): Boolean
