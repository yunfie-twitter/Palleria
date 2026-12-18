package com.yunfie.illustia.ui.screens.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import com.yunfie.illustia.models.pixiv.UgoiraPlayback
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/** 編集ペンなどの Android drawable を共有 UI へ渡すための境界。 */
val LocalProfileEditIcon = compositionLocalOf<Painter?> { null }

/** ユーザーページ画面が Android 固有実装を必要とする操作・値。 */
interface UserProfilePlatform {
    /** ステータスバー/ナビゲーションバーの明暗を切り替える。未対応環境では何もしない。 */
    @Composable
    fun SystemBarAppearance(
        lightStatusBars: Boolean,
        lightNavigationBars: Boolean,
        restoreLightStatusBars: Boolean,
        restoreLightNavigationBars: Boolean,
        transparentBarColors: Boolean = false,
    ) = Unit

    /** Liquid Glass ボタン用の背景。無効時は null。未対応環境では常に null。 */
    @Composable
    fun rememberBackdrop(
        enabled: Boolean,
        backgroundColor: Color,
    ): LayerBackdrop? = null

    /** サムネイル画像の明度からヘッダーのアイコン色を決める。未対応環境では false。 */
    suspend fun resolveDarkHeaderIcons(
        thumbnailUrl: String,
        proxyBaseUrl: String,
    ): Boolean = false

    /** うごイラのフレーム再生。デコード実装はプラットフォーム側が提供する。 */
    @Composable
    fun UgoiraPlayer(
        previewUrl: String,
        contentDescription: String?,
        loadPlayback: suspend () -> UgoiraPlayback,
        powerSaveEnabled: Boolean,
        isActive: Boolean,
        onTap: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        Box(modifier)
    }

    /** 全画面表示の切り替え。システムバーの表示制御はプラットフォーム側が持つ。 */
    @Composable
    fun FullscreenEffect(
        enabled: Boolean,
        darkTheme: Boolean,
        transparentNavigationBar: Boolean = true,
    ) = Unit

    /**
     * キーボードショートカットを解釈する。
     * ビューアは F の全画面切り替えと Ctrl+S の保存を扱い、未対応環境では null。
     */
    fun viewerShortcut(keyEvent: Any): ViewerShortcut? = null

    /** ビューアのページ送り方向 (-1/0/1) を解決する。未対応環境では 0。 */
    fun readerPageDirection(
        keyEvent: Any,
        volumeKeysEnabled: Boolean,
    ): Int = 0

    /**
     * リーダーのキーボードショートカットを解釈する。
     * F は全画面切り替え、J/K は段落送り。未対応環境では null。
     */
    fun readerShortcut(keyEvent: Any): ReaderShortcut? = null

    /** キーが押しっぱなし（オートリピート）によるものか。未対応環境では false。 */
    fun isKeyAutoRepeat(keyEvent: Any): Boolean = false

    /** リーダーがスクロール中に高リフレッシュレートを要求する。未対応環境では何もしない。 */
    @Composable
    fun ScrollRefreshRateBoost(enabled: Boolean) = Unit

    /** リーダーの全画面表示を切り替える（バー配色はアプリテーマに合わせて戻す）。 */
    @Composable
    fun ApplyReaderFullscreen(
        enabled: Boolean,
        isDarkTheme: Boolean,
    ) = Unit

    /** ビューア用のうごイラ再生（ズームとタップ連動）。未対応環境では静止画のみ。 */
    @Composable
    fun ViewerUgoira(
        previewUrl: String,
        contentDescription: String,
        loadPlayback: suspend () -> UgoiraPlayback,
        powerSaveEnabled: Boolean,
        onZoomChanged: (Boolean) -> Unit,
        onTap: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        Box(modifier)
    }

    /**
     * Chromecast の接続ボタン。レシーバーが検出できない環境では何も描かない。
     * 実験的フラグ OFF のときは呼び出し側がそもそも呼ばない。
     */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = Unit

    /** キャスト接続中かどうか（接続状態が変わると再コンポーズする）。未対応環境では常に false。 */
    @Composable
    fun rememberCastConnected(): Boolean = false

    /** キャスト中のレシーバーへ現在の画像を送る。未接続/未対応環境では false。 */
    fun castImage(
        title: String,
        url: String,
        contentType: String,
    ): Boolean = false
}

enum class ViewerShortcut { ToggleFullscreen, SaveCurrentPage }

enum class ReaderShortcut { ToggleFullscreen, ParagraphNext, ParagraphPrevious }
