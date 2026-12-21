package com.yunfie.illustia

import com.yunfie.illustia.ui.components.ClipboardServices
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIPasteboard

/**
 * iOS のクリップボード実装。テキストのみ対応。
 *
 * 画像コピー（Pixiv 画像をクリップボードへ）は iOS 未対応のため false を返す
 * （Android の `ClipboardManager` 相当は別タスク）。テキストは `UIPasteboard.generalPasteboard` に入れる。
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosClipboard : ClipboardServices {
    override fun copyText(
        label: String,
        text: String,
    ) {
        if (text.isBlank()) return
        UIPasteboard.generalPasteboard.string = text
    }

    override fun copyImage(url: String): suspend () -> Boolean = { false }
}
