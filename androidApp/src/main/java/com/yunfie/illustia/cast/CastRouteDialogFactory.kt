package com.yunfie.illustia.cast

import android.content.Context
import android.os.Bundle
import androidx.appcompat.view.ContextThemeWrapper
import androidx.mediarouter.app.MediaRouteChooserDialog
import androidx.mediarouter.app.MediaRouteChooserDialogFragment
import androidx.mediarouter.app.MediaRouteControllerDialog
import androidx.mediarouter.app.MediaRouteControllerDialogFragment
import androidx.mediarouter.app.MediaRouteDialogFactory
import com.yunfie.illustia.R

/**
 * MediaRouter のダイアログは Activity のテーマから背景色を解決し、不透明でないと
 * ColorUtils.calculateContrast が「background can not be translucent」で落ちる。
 * アプリテーマは Material 系で colorBackground が透過扱いになるため、
 * ダイアログ生成時にだけ AppCompat + 不透明背景のテーマに差し替える。
 */
class CastRouteChooserDialogFragment : MediaRouteChooserDialogFragment() {
    override fun onCreateChooserDialog(
        context: Context,
        savedInstanceState: Bundle?,
    ): MediaRouteChooserDialog {
        val themed = ContextThemeWrapper(context, R.style.CastMediaRouteButton)
        // セレクタは親 (onCreateDialog) がこの戻り値に setRouteSelector で設定する。
        // ここで独自に設定しない（渡せる値が無く、Cast 探索が始まらなくなる）。
        return MediaRouteChooserDialog(themed)
    }
}

/** 接続後のコントローラダイアログも同じ理由でテーマを差し替える。 */
class CastRouteControllerDialogFragment : MediaRouteControllerDialogFragment() {
    override fun onCreateControllerDialog(
        context: Context,
        savedInstanceState: Bundle?,
    ): MediaRouteControllerDialog {
        val themed = ContextThemeWrapper(context, R.style.CastMediaRouteButton)
        return MediaRouteControllerDialog(themed)
    }
}

/** Cast 用の MediaRouteDialogFactory。上記 Fragment を返すだけ。 */
class CastRouteDialogFactory : MediaRouteDialogFactory() {
    override fun onCreateChooserDialogFragment(): MediaRouteChooserDialogFragment = CastRouteChooserDialogFragment()

    override fun onCreateControllerDialogFragment(): MediaRouteControllerDialogFragment = CastRouteControllerDialogFragment()
}
