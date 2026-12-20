package com.yunfie.illustia

import com.yunfie.illustia.platform.IosAppLogger
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

/**
 * 外部URLをシステムブラウザで開く iOS ヘルパ。
 *
 * `openURL:`（完了ハンドラ無し）は cinterop の解決が安定しているため、これを最短経路で使う。
 * `openURL:options:completionHandler:` は完了ハンドラの名前解決が揺れた前例があるので避ける。
 * 返り値は `UIApplication.openURL` の成否。
 *
 * @return 起動要求を OS が受け付けたら true。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun openExternalUrl(url: String): Boolean {
    val nsUrl = NSURL.URLWithString(url)
    if (nsUrl == null) {
        IosAppLogger.warn("UrlOpen", "invalid url: $url")
        return false
    }
    val opened = UIApplication.sharedApplication.openURL(nsUrl)
    IosAppLogger.warn("UrlOpen", "openExternalUrl: url=$url opened=$opened")
    return opened
}
