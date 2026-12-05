package com.yunfie.illustia.ui.app

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.yunfie.illustia.PermissionRationaleType
import com.yunfie.illustia.platform.AndroidAppInfo
import com.yunfie.illustia.platform.AppInfo
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.platform.ImageClipboardHelper
import com.yunfie.illustia.platform.PlatformCapabilities
import com.yunfie.illustia.ui.components.prefetchPixivThumbnail
import com.yunfie.illustia.ui.screens.androidUserProfilePlatform
import com.yunfie.illustia.ui.screens.profile.UserProfilePlatform
import com.yunfie.illustia.uiAppServices

/**
 * Android 実装の [AppHostServices]。
 *
 * `LocalContext` からアプリ情報・サービスを取り出し、クリップボード・生体認証など
 * Android API に依存する処理を引き受ける。権限要求は ActivityResult ランチャーが
 * Compose 側に必要なため [requestPermission] の実体をコールバックで受け取る。
 */
@Composable
fun rememberAndroidAppHostServices(
    requestPermission: (PermissionRationaleType) -> Unit,
    requestBiometricAuth: (onSuccess: () -> Unit) -> Unit,
    isBiometricAvailable: () -> Boolean,
    exitApplication: () -> Unit,
    prefetchImage: suspend (String) -> Unit,
): AppHostServices {
    val context = LocalContext.current.applicationContext
    return remember(context, requestPermission, requestBiometricAuth, isBiometricAvailable, exitApplication, prefetchImage) {
        AndroidAppHostServices(
            context = context,
            requestPermission = requestPermission,
            requestBiometricAuth = requestBiometricAuth,
            isBiometricAvailable = isBiometricAvailable,
            exitApplication = exitApplication,
            prefetchImage = prefetchImage,
        )
    }
}

@Suppress("TooManyFunctions")
class AndroidAppHostServices(
    private val context: Context,
    private val requestPermission: (PermissionRationaleType) -> Unit,
    private val requestBiometricAuth: (onSuccess: () -> Unit) -> Unit,
    private val isBiometricAvailable: () -> Boolean,
    private val exitApplication: () -> Unit,
    private val prefetchImage: suspend (String) -> Unit,
) : AppHostServices {
    override fun appInfo(): AppInfo = AndroidAppInfo(context)

    override fun appServices(): AppServices = context.uiAppServices()

    override fun supportsRichAnimations(): Boolean = PlatformCapabilities.supportsRichAnimations(context)

    override fun supportsBackgroundBlur(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && PlatformCapabilities.supportsHardwareBlur(context)

    override fun exitApplication() = exitApplication.invoke()

    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()

    override fun isBiometricAvailable(): Boolean = isBiometricAvailable.invoke()

    override fun requestBiometricAuth(onSuccess: () -> Unit) = requestBiometricAuth.invoke(onSuccess)

    override fun requestPermission(type: PermissionRationaleType) = requestPermission.invoke(type)

    override suspend fun copyImageToClipboard(url: String): Boolean = ImageClipboardHelper.copyImageToClipboard(context, url)

    override suspend fun prefetchImage(url: String) = prefetchImage.invoke(url)

    @Composable
    override fun userProfilePlatform(): UserProfilePlatform = androidUserProfilePlatform()
}

/** 通知権限の名前。API 33 未満・不要時は null。 */
internal fun notificationPermissionOrNull(): String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.POST_NOTIFICATIONS
    } else {
        null
    }

/** 旧来ストレージ権限の名前。不要時は null。 */
internal fun legacyStoragePermissionOrNull(): String? =
    if (PlatformCapabilities.requiresLegacyStoragePermission()) {
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    } else {
        null
    }

/** 生体認証の可否。 */
internal fun biometricAvailable(context: Context): Boolean =
    BiometricManager
        .from(context)
        .canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK,
        ) == BiometricManager.BIOMETRIC_SUCCESS

/** サムネイル先読みの実体。 */
internal suspend fun androidPrefetchImage(
    context: Context,
    url: String,
) {
    runCatching { prefetchPixivThumbnail(context, url) }
}
