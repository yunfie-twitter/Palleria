package com.yunfie.illustia.ui.app

import androidx.compose.runtime.Composable
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.NovelTextContent
import com.yunfie.illustia.settings.AppSettings

/**
 * `AppNavHost` が描く画面のうち、プラットフォーム固有の糊を必要とするものの生成口。
 *
 * Android はファイル選択（SAF）・WebView ログイン・TTS・生体認証などを伴う画面を、
 * iOS は共有実装や簡易版を返す。共通の [AppNavHost] はここを通して組み立てる。
 */
interface AppPlatformScreens {
    /** データのエクスポート/インポート画面。 */
    @Composable
    fun DataSettings(
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )

    /** ダウンロード設定画面。 */
    @Composable
    fun DownloadSettings(
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )

    /** オンボーディング（アプリロゴ画像が必要）。 */
    @Composable
    fun Onboarding(
        viewModel: IllustiaViewModelCore,
        onRefreshTokenLogin: () -> Unit,
        showTokenLogin: Boolean,
        onTokenLoginDismiss: () -> Unit,
    )

    /** 小説リーダー（TTS など）。 */
    @Composable
    fun NovelReader(
        novel: NovelPreview?,
        text: NovelTextContent?,
        loadState: LoadState,
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
        onRetry: () -> Unit,
    )

    /** Discord ログイン（WebView）。 */
    @Composable
    fun DiscordLogin(
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )

    /** Discord 設定画面。 */
    @Composable
    fun DiscordSettings(
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
        onOpenDiscordLogin: () -> Unit,
    )

    /** このアプリについて（バージョン・ライセンス・更新確認）。 */
    @Composable
    fun About(
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )

    /** アップデート設定画面。 */
    @Composable
    fun UpdateSettings(
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )

    /** 壁紙プレイリスト設定（SAF フォルダ選択・ライブ壁紙）。 */
    @Composable
    fun WallpaperPlaylistSettings(
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )

    /** App Lock 設定（生体認証）。 */
    @Composable
    fun AppLockSetup(
        settings: AppSettings,
        viewModel: IllustiaViewModelCore,
        onBack: () -> Unit,
    )
}
