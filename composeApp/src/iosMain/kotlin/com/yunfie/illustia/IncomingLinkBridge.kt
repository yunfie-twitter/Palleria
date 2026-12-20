package com.yunfie.illustia

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Swift から受け取ったディープリンク URL を Kotlin 側へ中継する。
 *
 * iOS の OAuth コールバック（`pixiv://account/login?code=...`）は、SwiftUI の
 * `onOpenURL` でしか受け取れない。ViewModel は Kotlin 側で生成されるため、Swift から
 * 直接参照しにくい。そこでこの object を窓口にし、Swift は [deliver] を呼ぶだけ、
 * `App()` 側の `LaunchedEffect` が [links] を購読して
 * `viewModel.handleIncomingIntent(IncomingLink(dataString = url))` に渡す。
 *
 * Swift からは `IncomingLinkBridge.shared.deliver(url:)` で呼べる。
 */
object IncomingLinkBridge {
    private val _links = MutableStateFlow<String?>(null)

    /** 直近に届いた URL。購読側で消費したら [clear] を呼ぶ。 */
    val links: StateFlow<String?> = _links.asStateFlow()

    /** Swift の `onOpenURL` から URL 文字列を受け取る。 */
    fun deliver(url: String) {
        if (url.isBlank()) return
        _links.value = url
    }

    /** 購読側で処理済みにする。 */
    fun clear() {
        _links.value = null
    }
}
