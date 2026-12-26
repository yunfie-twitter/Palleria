package com.yunfie.illustia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.NovelTextContent
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.ui.app.AppPlatformScreens
import com.yunfie.illustia.ui.app.LocalAppIconPainter
import com.yunfie.illustia.ui.app.NoOpUserProfilePlatform
import com.yunfie.illustia.ui.screens.AboutActions
import com.yunfie.illustia.ui.screens.AboutScreen
import com.yunfie.illustia.ui.screens.DataSettingsScreen
import com.yunfie.illustia.ui.screens.DownloadSettingsScreen
import com.yunfie.illustia.ui.screens.OnboardingActions
import com.yunfie.illustia.ui.screens.OnboardingScreen
import com.yunfie.illustia.ui.screens.ThirdPartyLicenseItem
import com.yunfie.illustia.ui.screens.asDataSettingsActions
import com.yunfie.illustia.ui.screens.asDownloadSettingsActions
import com.yunfie.illustia.ui.screens.asLoginActions
import com.yunfie.illustia.ui.screens.discord.DiscordRpcPlatform
import com.yunfie.illustia.ui.screens.discord.DiscordSettingsScreen
import com.yunfie.illustia.ui.screens.novel.reader.NovelReaderScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** iOS では Discord Rich Presence を扱わない。診断ログは常に空。 */
private object IosDiscordRpcPlatform : DiscordRpcPlatform {
    override val defaultApplicationId: String = ""

    override val diagnostics: StateFlow<List<String>> = MutableStateFlow(emptyList())

    override fun isSupported(): Boolean = false

    override fun clearDiagnostics() = Unit
}

/**
 * iOS 用 [AppPlatformScreens]。
 *
 * Android 固有の糊（SAF・WebView・TTS・生体認証）が要る画面は、共有実装そのものか
 * 最小限の代替を返す。データ/ダウンロード設定は共有画面をそのまま描き、
 * 小説リーダーは TTS なし（`tts = null`）で動かす。Discord ログインと壁紙・App Lock 設定は
 * iOS では未対応なので何も描かない。
 */
@Composable
fun rememberIosAppPlatformScreens(deps: IosViewModelDeps): AppPlatformScreens =
    remember(deps) {
        object : AppPlatformScreens {
            @Composable
            override fun DataSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) {
                var pendingImportUri by remember { mutableStateOf<String?>(null) }
                val host = remember(deps) { IosBackupHost(deps.documentIo) }
                val actions = viewModel.asDataSettingsActions()
                DataSettingsScreen(
                    settings = settings,
                    viewModel = actions,
                    onBack = onBack,
                    onExportData = { host.export(settings) },
                    onImportData = { host.import { uri -> pendingImportUri = uri } },
                    importUri = pendingImportUri,
                    onImportConfirmed = { pendingImportUri = null },
                    onImportDismissed = { pendingImportUri = null },
                )
            }

            @Composable
            override fun DownloadSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = DownloadSettingsScreen(
                settings = settings,
                viewModel = viewModel.asDownloadSettingsActions(),
                onBack = onBack,
                saveLocation = "",
                onPickSaveLocation = {},
            )

            @Composable
            override fun Onboarding(
                viewModel: IllustiaViewModelCore,
                onRefreshTokenLogin: () -> Unit,
                showTokenLogin: Boolean,
                onTokenLoginDismiss: () -> Unit,
            ) {
                val state by viewModel.uiState.collectAsState()
                val logo =
                    LocalAppIconPainter.current
                        ?: ColorPainter(Color.Transparent)
                val actions =
                    remember(viewModel) {
                        object : OnboardingActions {
                            override fun completeOnboardingSetup() = viewModel.completeOnboardingSetup()

                            override fun continueAsGuest() = viewModel.continueAsGuest()

                            override fun updateAppLanguage(value: String) = viewModel.updateAppLanguage(value)

                            override fun updatePixivImageProxyBaseUrl(url: String) = viewModel.updatePixivImageProxyBaseUrl(url)

                            override fun updatePixivNetworkMode(mode: String) = viewModel.updatePixivNetworkMode(mode)

                            override fun updateThemeMode(mode: String) = viewModel.updateThemeMode(mode)

                            override fun updateAllowR18(value: Boolean) = viewModel.updateAllowR18(value)

                            override fun updateAllowR18G(value: Boolean) = viewModel.updateAllowR18G(value)

                            override fun testPixivConnection() = viewModel.testPixivConnection()
                        }
                    }
                OnboardingScreen(
                    state = state,
                    actions = actions,
                    loginActions = viewModel.asLoginActions(),
                    appLogo = logo,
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
                viewModel = viewModel,
                platform = NoOpUserProfilePlatform,
                tts = null,
                onBack = onBack,
                onRetry = onRetry,
            )

            @Composable
            override fun DiscordLogin(
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = Unit

            @Composable
            override fun DiscordSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
                onOpenDiscordLogin: () -> Unit,
            ) = DiscordSettingsScreen(
                settings = settings,
                viewModel = viewModel,
                platform = IosDiscordRpcPlatform,
                onBack = onBack,
                onOpenDiscordLogin = {},
                onShowMessage = {},
            )

            @Composable
            override fun About(
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) {
                val updateState by viewModel.updateCheckState.collectAsState()
                val actions =
                    remember(viewModel, deps) {
                        object : AboutActions {
                            override fun checkForUpdates(silent: Boolean) = viewModel.checkForUpdates(silent)

                            override fun downloadUpdate(release: com.yunfie.illustia.updater.AppReleaseInfo) =
                                viewModel.downloadUpdate(release)

                            override fun cancelDownloadUpdate() = viewModel.cancelDownloadUpdate()

                            override fun installUpdate(apkPath: String) = Unit

                            override fun appVersion(): String? = deps.appInfo.versionName()

                            override fun readThirdPartyLicenses(): List<ThirdPartyLicenseItem> = emptyList()
                        }
                    }
                AboutScreen(
                    updateState = updateState,
                    actions = actions,
                    appIcon = LocalAppIconPainter.current ?: ColorPainter(Color.Transparent),
                    onBack = onBack,
                    supportsSelfUpdate = deps.appInfo.supportsSelfUpdate(),
                )
            }

            @Composable
            override fun UpdateSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) {
                // iOS では自己更新（APK）が無いため、この画面は未提供。
            }

            @Composable
            override fun WallpaperPlaylistSettings(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = Unit

            @Composable
            override fun AppLockSetup(
                settings: AppSettings,
                viewModel: IllustiaViewModelCore,
                onBack: () -> Unit,
            ) = Unit
        }
    }
