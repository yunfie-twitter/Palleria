package com.yunfie.illustia.ui.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yunfie.illustia.IllustiaViewModel
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.R
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.NovelTextContent
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.ui.screens.AboutActions
import com.yunfie.illustia.ui.screens.AboutScreen
import com.yunfie.illustia.ui.screens.AndroidDataSettingsScreen
import com.yunfie.illustia.ui.screens.AndroidDownloadSettingsScreen
import com.yunfie.illustia.ui.screens.AppLockSetupScreen
import com.yunfie.illustia.ui.screens.DiscordLoginScreen
import com.yunfie.illustia.ui.screens.DiscordSettingsScreen
import com.yunfie.illustia.ui.screens.NovelReaderScreen
import com.yunfie.illustia.ui.screens.OnboardingScreen
import com.yunfie.illustia.ui.screens.ThirdPartyLicenseItem
import com.yunfie.illustia.ui.screens.UpdateSettingsScreen
import com.yunfie.illustia.ui.screens.WallpaperPlaylistSettingsScreen
import com.yunfie.illustia.updater.AppReleaseInfo
import org.json.JSONArray

/**
 * Android 実装の [AppPlatformScreens]。
 *
 * ファイル選択（SAF）・WebView ログイン・TTS・生体認証・同梱ライセンス読み出しなど、
 * Android 固有 API が要る画面をここで組み立てる。中身は共通画面モジュールにある。
 */
@Composable
fun rememberAndroidAppPlatformScreens(): AppPlatformScreens {
    val context = LocalContext.current
    return remember(context) {
        object : AppPlatformScreens {
            @Composable
            override fun DataSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = AndroidDataSettingsScreen(settings = settings, viewModel = viewModel.concrete(), onBack = onBack)

            @Composable
            override fun DownloadSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = AndroidDownloadSettingsScreen(settings = settings, viewModel = viewModel.concrete(), onBack = onBack)

            @Composable
            override fun Onboarding(
                viewModel: IllustiaViewModelCore,
                onRefreshTokenLogin: () -> Unit,
                showTokenLogin: Boolean,
                onTokenLoginDismiss: () -> Unit,
            ) {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                OnboardingScreen(
                    state = state,
                    viewModel = viewModel.concrete(),
                    onRefreshTokenLogin = onRefreshTokenLogin,
                    showTokenLogin = showTokenLogin,
                    onTokenLoginDismiss = onTokenLoginDismiss,
                )
            }

            @Composable
            override fun NovelReader(
                novel: NovelPreview?,
                text: NovelTextContent?,
                loadState: LoadState,
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
                onRetry: () -> Unit,
            ) = NovelReaderScreen(
                novel = novel,
                text = text,
                loadState = loadState,
                settings = settings,
                viewModel = viewModel.concrete(),
                onBack = onBack,
                onRetry = onRetry,
            )

            @Composable
            override fun DiscordLogin(
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = DiscordLoginScreen(viewModel = viewModel.concrete(), onBack = onBack)

            @Composable
            override fun DiscordSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
                onOpenDiscordLogin: () -> Unit,
            ) = DiscordSettingsScreen(
                settings = settings,
                viewModel = viewModel.concrete(),
                onBack = onBack,
                onOpenDiscordLogin = onOpenDiscordLogin,
            )

            @Composable
            override fun About(
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = AndroidAboutScreen(context = context, viewModel = viewModel.concrete(), onBack = onBack)

            @Composable
            override fun UpdateSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = UpdateSettingsScreen(settings = settings, viewModel = viewModel.concrete(), onBack = onBack)

            @Composable
            override fun WallpaperPlaylistSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = WallpaperPlaylistSettingsScreen(settings = settings, viewModel = viewModel.concrete(), onBack = onBack)

            @Composable
            override fun AppLockSetup(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = AppLockSetupScreen(settings = settings, viewModel = viewModel.concrete(), onBack = onBack)
        }
    }
}

/**
 * 共通 UI から渡ってくる [IllustiaViewModelCore] を、Android 側の具体型へ戻す。
 * Android ホストは必ず具体型を組むので安全にキャストできる。
 */
private fun IllustiaViewModelCore.concrete(): IllustiaViewModel = this as IllustiaViewModel

/** アプリについて画面（バージョン・ライセンス・更新確認）。同梱 licenses.json は assets から読む。 */
@Composable
private fun AndroidAboutScreen(
    context: Context,
    viewModel: IllustiaViewModelCore,
    onBack: () -> Unit,
) {
    val updateState by viewModel.updateCheckState.collectAsStateWithLifecycle()
    val appVersion = remember(context) { readVersionName(context) }
    val licenses = remember(context) { readThirdPartyLicenses(context) }
    val actions =
        remember(viewModel, appVersion, licenses) {
            object : AboutActions {
                override fun checkForUpdates(silent: Boolean) = viewModel.checkForUpdates(silent)

                override fun downloadUpdate(release: AppReleaseInfo) = viewModel.downloadUpdate(release)

                override fun cancelDownloadUpdate() = viewModel.cancelDownloadUpdate()

                override fun installUpdate(apkPath: String) = viewModel.installUpdate(apkPath)

                override fun appVersion(): String? = appVersion

                override fun readThirdPartyLicenses(): List<ThirdPartyLicenseItem> = licenses
            }
        }
    AboutScreen(
        updateState = updateState,
        actions = actions,
        appIcon = painterResource(R.mipmap.ic_launcher_foreground),
        onBack = onBack,
    )
}

private fun readVersionName(context: Context): String? =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()

private fun readThirdPartyLicenses(context: Context): List<ThirdPartyLicenseItem> =
    runCatching {
        context.assets.open("licenses.json").bufferedReader().use { reader ->
            val array = JSONArray(reader.readText())
            List(array.length()) { index ->
                val obj = array.getJSONObject(index)
                ThirdPartyLicenseItem(
                    name = obj.optString("name"),
                    category = obj.optString("category"),
                    version = obj.optString("version"),
                    author = obj.optString("author"),
                    license = obj.optString("license"),
                    url = obj.optString("url"),
                )
            }
        }
    }.getOrElse { emptyList() }
