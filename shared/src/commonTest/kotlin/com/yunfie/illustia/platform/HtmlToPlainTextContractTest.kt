package com.yunfie.illustia.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `htmlToPlainText` の各プラットフォーム実装が満たすべき共通契約。
 *
 * 通知・コメント本文の HTML 表示が Android/iOS/desktop で揃うことを要求する。
 * Android の `Html.fromHtml(FROM_HTML_MODE_LEGACY)` の観測結果を仕様として固定する。
 */
class HtmlToPlainTextContractTest {
    @Test
    fun stripsTags() {
        assertEquals("初音ミク かわいい", htmlToPlainText("<b>初音ミク</b> <i>かわいい</i>"))
    }

    @Test
    fun decodesNumericEntity() {
        assertEquals("…", htmlToPlainText("&#8230;"))
    }

    @Test
    fun decodesNamedEntity() {
        assertEquals("a — b", htmlToPlainText("a &mdash; b"))
    }

    @Test
    fun keepsLineBreakForBr() {
        assertTrue("\n" in htmlToPlainText("one<br>two"), "br should become a line break")
    }

    @Test
    fun collapsesBlankInput() {
        assertEquals("", htmlToPlainText(""))
    }
}
