package com.yunfie.illustia

import android.content.Context

/**
 * 起動直後のクラッシュが繰り返されたときに「Miuix Glass」を自動的に無効化する安全装置。
 *
 * ガラス調 UI は RenderThread のネイティブクラッシュ（[android.os.Debug] の stack overflow など）
 * を誘発することがあり、その場合 [CrashHandler]（Java 例外）では捕捉できない。そこで
 * 「起動試行回数」を軽量な [android.content.SharedPreferences] に記録し、
 * 正常起動（初回フレーム描画後）に到達した時点でリセットする。
 * 一定回数連続で正常起動に届かなければ、ガラス機能を恒久的に無効化して起動不能を防ぐ。
 */
object GlassCrashGuard {
    private const val PREFS_NAME = "glass_crash_guard"
    private const val KEY_STARTUP_ATTEMPTS = "startup_attempts"
    private const val KEY_GLASS_DISABLED = "glass_disabled"

    /** この回数だけ連続で正常起動に届かなければガラスを無効化する。 */
    const val MAX_STARTUP_ATTEMPTS = 3

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * プロセス起動時に呼ぶ。起動試行回数を 1 増やし、閾値に達したらガラスを無効化して true を返す
     * （= ガラスが無効化されている状態）。
     */
    fun onAppStart(context: Context): Boolean {
        val prefs = prefs(context)
        val attempts = prefs.getInt(KEY_STARTUP_ATTEMPTS, 0) + 1
        val shouldDisable =
            prefs.getBoolean(KEY_GLASS_DISABLED, false) || attempts >= MAX_STARTUP_ATTEMPTS
        prefs
            .edit()
            .putInt(KEY_STARTUP_ATTEMPTS, attempts)
            .putBoolean(KEY_GLASS_DISABLED, shouldDisable)
            .apply()
        return shouldDisable
    }

    /** 正常起動（初回フレーム描画後）に到達したら呼ぶ。連続クラッシュ判定をリセットする。 */
    fun markHealthy(context: Context) {
        val prefs = prefs(context)
        if (prefs.getInt(KEY_STARTUP_ATTEMPTS, 0) == 0 && !prefs.getBoolean(KEY_GLASS_DISABLED, false)) {
            return
        }
        // 正常起動に到達したら、試行回数だけでなく無効化フラグも解除する。
        // これを消さないと、一度でも安全装置が働いた後は glass_disabled が true のまま残り、
        // ユーザーが設定からガラスを再び有効化しても効かなくなってしまう。
        prefs
            .edit()
            .putInt(KEY_STARTUP_ATTEMPTS, 0)
            .putBoolean(KEY_GLASS_DISABLED, false)
            .apply()
    }

    /** ガラスが安全装置により無効化されているか。 */
    fun isGlassDisabled(context: Context): Boolean = prefs(context).getBoolean(KEY_GLASS_DISABLED, false)

    /**
     * 無効化フラグを解除する。設定側への「ガラス OFF」永続化が完了したタイミングで呼ぶことで、
     * 以降は settings のフラグだけで挙動が決まり、ユーザーが設定画面から再度有効化できる。
     */
    fun clearDisabled(context: Context) {
        prefs(context).edit().putBoolean(KEY_GLASS_DISABLED, false).apply()
    }
}
