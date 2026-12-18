package com.yunfie.illustia.cast

import android.content.Context
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

/**
 * Chromecast 用の Cast オプション。
 *
 * Default Media Receiver（Google 標準、登録不要）を使う。画像や MP4 の URL を
 * そのまま送るだけで受信機側が再生する。実験的フラグ OFF の間も Framework の初期化は
 * されるが、UI 側にキャストボタンを出さないので実質無効。
 */
class PalleriaCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions
            .Builder()
            .setReceiverApplicationId(DEFAULT_MEDIA_RECEIVER_ID)
            // 接続後に自動で再生を始めない（ユーザーが画像を選んでから送る）。
            .setResumeSavedSession(false)
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null

    private companion object {
        /** Google Default Media Receiver の固定アプリ ID。 */
        const val DEFAULT_MEDIA_RECEIVER_ID = "CC1AD845"
    }
}
