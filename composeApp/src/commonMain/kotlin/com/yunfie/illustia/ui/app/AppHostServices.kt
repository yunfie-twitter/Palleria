package com.yunfie.illustia.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.painter.Painter
import com.yunfie.illustia.PermissionRationaleType
import com.yunfie.illustia.platform.AppInfo
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.ui.screens.profile.UserProfilePlatform

/**
 * アプリシェル（[RootScaffold] / [AppNavHost] / [AppOverlayHost]）が
 * プラットフォーム固有の処理を必要とするときの受け口。
 *
 * Android 版は `LocalContext` から、iOS 版は自身が持つサービス群から実装を提供する。
 * Compose ツリーには [LocalAppHostServices] で配る。ここでは `Context` など Android 型を
 * 一切参照しないので、`composeApp` の共通ソースから両プラットフォームを組める。
 */
interface AppHostServices {
    /** 現在のアプリ情報（設定画面のバージョン表示など）。 */
    fun appInfo(): AppInfo

    /** ストレージ容量の読み取りなどの [AppServices]。 */
    fun appServices(): AppServices

    /** 端末性能に応じてリッチアニメーションを有効にしてよいか。 */
    fun supportsRichAnimations(): Boolean

    /** 背景ブラー（グラス調バー）を実際に描けるかどうか。 */
    fun supportsBackgroundBlur(): Boolean

    /** ユーザー操作でアプリを終了する（「戻る」二度押し終了など）。 */
    fun exitApplication()

    /** 単調増加する経過時間（ミリ秒）。二度押しの判定などに使う。 */
    fun elapsedRealtimeMillis(): Long

    /** 生体認証をこの端末で使えるかどうか。 */
    fun isBiometricAvailable(): Boolean

    /** 生体認証プロンプトを出す。成功時に [onSuccess] を呼ぶ。 */
    fun requestBiometricAuth(onSuccess: () -> Unit)

    /** 権限（通知・旧来ストレージ）の要求を開始する。 */
    fun requestPermission(type: PermissionRationaleType)

    /** 画像 URL をクリップボードへコピーする。成功時 `true`。 */
    suspend fun copyImageToClipboard(url: String): Boolean

    /**
     * URL の画像を先読みする。実装はプラットフォームの画像ローダを叩く。
     * 対応するローダがない環境では何もしない。
     */
    suspend fun prefetchImage(url: String) = Unit

    /**
     * 詳細・ビューア・ユーザーページ等が使うプラットフォーム実装。
     *
     * うごイラ再生やシステムバー制御、キーボードショートカットを提供する。
     * 未対応のホスト（iOS など）は既定の [NoOpUserProfilePlatform] のままでよい。
     */
    @Composable
    fun userProfilePlatform(): UserProfilePlatform = NoOpUserProfilePlatform
}

val LocalAppHostServices =
    staticCompositionLocalOf<AppHostServices> {
        error("AppHostServices not provided")
    }

/**
 * 何もしない [UserProfilePlatform]。
 *
 * すべてのメンバーが安全な既定値を持つので、システムバー制御・うごイラ再生・
 * キーボードショートカットを持たないホスト（iOS など）はこれを使える。
 */
val NoOpUserProfilePlatform = object : UserProfilePlatform {}

/**
 * 画像ビューアへ「画像を取り直せ」と伝えるためのトークン。
 *
 * 値が変わるたびに、現在開いている画像が再読み込みされる。
 */
val LocalImageRefreshRequest = compositionLocalOf { 0 }

/**
 * アプリのロゴ画像（オンボーディング画面用）。各プラットフォームのホストが用意する。
 * 未提供なら null で、画面側はフォールバックを描く。
 */
val LocalAppIconPainter = staticCompositionLocalOf<Painter?> { null }
