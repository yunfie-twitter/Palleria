package com.yunfie.illustia

import com.yunfie.illustia.platform.IosAppLogger
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene

/**
 * テキストを iOS の共有シート（`UIActivityViewController`）で開く。
 *
 * Android の `Intent.ACTION_SEND`（テキスト共有）に相当する。共有先は OS の共有シートが決める。
 * root ビューコントローラが取得できなければ何もせず false を返す。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun presentTextShare(text: String): Boolean {
    if (text.isBlank()) return false
    val root = topViewController()
    if (root == null) {
        IosAppLogger.warn("Share", "no root view controller; cannot present share sheet")
        return false
    }
    val controller =
        UIActivityViewController(
            activityItems = listOf(text),
            applicationActivities = null,
        )
    // iPad では popover のアンカーが望ましいが、cinterop の `popoverPresentationController`
    // がこのツールチェーンで公開されていないため、まずは view controller をそのまま提示する。
    root.presentViewController(controller, animated = true, completion = null)
    return true
}

/** 現在前面にある root ビューコントローラを、アクティブなシーンのキーウィンドウから解決する。 */
@OptIn(ExperimentalForeignApi::class)
internal fun topViewController(): UIViewController? =
    UIApplication.sharedApplication.connectedScenes
        .mapNotNull { (it as? UIWindowScene)?.keyWindow?.rootViewController }
        .firstOrNull()
