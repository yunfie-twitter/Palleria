package com.yunfie.illustia.ui.screens

/** オンボーディング画面が ViewModel に要求する操作。 */
interface OnboardingActions {
    fun completeOnboardingSetup()

    /** ログインせずにゲストとして本編を閲覧する。 */
    fun continueAsGuest()

    fun updateAppLanguage(value: String)

    fun updatePixivImageProxyBaseUrl(url: String)

    fun updatePixivNetworkMode(mode: String)

    fun updateThemeMode(mode: String)

    fun updateAllowR18(value: Boolean)

    fun updateAllowR18G(value: Boolean)

    /** 現在のネットワーク設定で Pixiv に接続できるかテストする。 */
    fun testPixivConnection()
}
