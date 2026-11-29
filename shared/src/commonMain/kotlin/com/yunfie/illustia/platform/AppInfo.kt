package com.yunfie.illustia.platform

/**
 * ViewModel 層が必要とするアプリ自身のメタ情報境界。
 *
 * `PackageManager` / `PackageInfoCompat` の直接利用をここに閉じ込める。
 */
interface AppInfo {
    /** アプリのパッケージ名。 */
    fun packageName(): String

    /** 現在の versionCode。取得できなければ null。 */
    fun versionCode(): Int?

    /** 表示用の versionName。取得できなければ null。 */
    fun versionName(): String?

    /**
     * アプリ内アップデーター（自己 APK 更新）に対応しているか。
     *
     * Android は `true`。iOS はストア外から APK を差し替えられないため `false`。
     * `false` のプラットフォームでは更新まわりの UI を表示しない。
     */
    fun supportsSelfUpdate(): Boolean = true
}
