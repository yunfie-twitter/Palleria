package com.yunfie.illustia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yunfie.illustia.PermissionRationaleType
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.NovelTextContent
import com.yunfie.illustia.platform.AppInfo
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.ui.app.AppHostServices
import com.yunfie.illustia.ui.app.AppPlatformScreens
import com.yunfie.illustia.ui.screens.AboutScreen
import com.yunfie.illustia.ui.screens.DataSettingsScreen
import com.yunfie.illustia.ui.screens.DownloadSettingsScreen
import com.yunfie.illustia.ui.screens.OnboardingScreen
import com.yunfie.illustia.ui.screens.UpdateSettingsScreen
import com.yunfie.illustia.ui.screens.discord.DiscordLoginScreen
import com.yunfie.illustia.ui.screens.discord.DiscordSettingsScreen
import com.yunfie.illustia.ui.screens.novel.reader.NovelReaderScreen
import com.yunfie.illustia.ui.screens.profile.UserProfilePlatform
import kotlinx.coroutines.runBlocking

/**
 * iOS 用 [AppHostServices]。
 *
 * iOS では通知・旧来ストレージ権限・生体認証（この段階では未実装）を要求しないため、
 * それらは何もしない。クリップボードへの画像コピーも未対応として `false` を返す。
 * アプリ情報とサービスは [IosViewModelDeps] の実装をそのまま使う。
 */
@Composable
fun rememberIosAppHostServices(deps: IosViewModelDeps): AppHostServices = remember(deps) { IosAppHostServices(deps) }

class IosAppHostServices(
    private val deps: IosViewModelDeps,
) : AppHostServices {
    override fun appInfo(): AppInfo = deps.appInfo

    override fun appServices(): AppServices = deps.appServices

    override fun supportsRichAnimations(): Boolean = true

    // iOS には Miuix のガラス backdrop 実装が無いため、ブラーは描けない。
    // `LocalHardwareBlurSupported`(false) と整合させ、ガラス UI を不透明フォールバックに落とす。
    override fun supportsBackgroundBlur(): Boolean = false

    override fun exitApplication() = Unit

    override fun elapsedRealtimeMillis(): Long = deps.clock.elapsedRealtimeMillis()

    override fun isBiometricAvailable(): Boolean = false

    override fun requestBiometricAuth(onSuccess: () -> Unit) = Unit

    override fun requestPermission(type: PermissionRationaleType) = Unit

    override suspend fun copyImageToClipboard(url: String): Boolean = false

    override suspend fun prefetchImage(url: String) {
        runCatching { deps.imageCache.prefetch(url) }
    }

    @Composable
    override fun userProfilePlatform(): UserProfilePlatform = rememberIosUserProfilePlatform()
}
