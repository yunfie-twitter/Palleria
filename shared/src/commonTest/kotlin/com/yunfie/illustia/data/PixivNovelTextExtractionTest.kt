package com.yunfie.illustia.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * 小説ビューアの本文抽出。pixez の parseNovelJsonFromHtml と同等に、
 * HTML の script 内 `novel:` マーカー以降の「釣り合った JSON オブジェクト」だけを
 * 切り出す必要がある。末尾に JS が続いても壊れないことを検証する。
 */
class PixivNovelTextExtractionTest {
    @Test
    fun extractsBalancedObjectWhenTrailingScriptFollows() {
        val html =
            """
            <html><head><script>
            window.__NEXT_DATA__ = {novel:{"id":"123","title":"T","text":"本文","seriesNavigation":{"prevNovel":{"id":9,"title":"前"},"nextNovel":{"id":11,"title":"次"}}}};
            window.other = {a:1};
            </script></head><body></body></html>
            """.trimIndent()

        val element = extractNovelJson(html)
        assertNotNull(element, "埋め込み JSON を抽出できること")
        val novel = element as JsonObject
        assertEquals("本文", novel["text"]?.jsonPrimitive?.content)
        val nav = (novel["seriesNavigation"] as JsonObject)
        val next = nav["nextNovel"] as JsonObject
        assertEquals("11", next["id"]?.jsonPrimitive?.content)
    }

    @Test
    fun toleratesWhitespaceAfterMarker() {
        val html = """<script>var x = {novel:  {"id":"1","title":"t","text":"a b"}}; mustOverride();</script>"""
        val element = extractNovelJson(html)
        assertNotNull(element)
        assertEquals("a b", (element as JsonObject)["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun extractsRawJsonBody() {
        val body = """{"id":"7","title":"t","text":"raw","seriesNavigation":null}"""
        val element = extractNovelJson(body)
        assertNotNull(element)
        assertEquals("raw", (element as JsonObject)["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun keepsBracesAndQuotesInsideStrings() {
        val html = """<script>{novel:{"id":"1","title":"t","text":"括弧 } と \"引用\" を本文に含む"}};</script>"""
        val element = extractNovelJson(html)
        assertNotNull(element)
        assertEquals("括弧 } と \"引用\" を本文に含む", (element as JsonObject)["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun returnsNullWhenMarkerMissing() {
        assertEquals(null, extractNovelJson("<html><body>no marker here</body></html>"))
    }
}
