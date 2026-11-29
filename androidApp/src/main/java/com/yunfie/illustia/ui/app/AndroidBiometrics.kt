package com.yunfie.illustia.ui.app

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.yunfie.illustia.platform.AppStrings
import com.yunfie.illustia.platform.StringKey

/**
 * Android の生体認証プロンプトを出す。成功時に [onSuccess] を呼ぶ。
 *
 * Activity を見つけられない・生体認証を扱えない場合（PC 等）は何もしない。
 */
internal fun requestBiometric(
    context: Context,
    onSuccess: () -> Unit,
) {
    val activity = context.findFragmentActivity() ?: return
    if (!biometricAvailable(context)) return
    val prompt =
        BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            },
        )
    val promptInfo =
        BiometricPrompt.PromptInfo
            .Builder()
            .setTitle(AppStrings.get(StringKey.AppLockBiometricTitle))
            .setSubtitle(AppStrings.get(StringKey.AppLockBiometricSubtitle))
            .setNegativeButtonText(AppStrings.get(StringKey.ActionCancel))
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK,
            ).build()
    prompt.authenticate(promptInfo)
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? =
    when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }
