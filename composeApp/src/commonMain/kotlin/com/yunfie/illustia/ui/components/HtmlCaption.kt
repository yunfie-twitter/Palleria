package com.yunfie.illustia.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration

/**
 * Pixiv の作品概要（キャプション）HTML を AnnotatedString に変換する。
 *
 * Android 専用の `AnnotatedString.fromHtml` を commonMain で使えなくなったため、
 * リンク・改行・実体参照だけを素朴に解釈する共通実装を用意する。Pixiv の概要は
 * `<a href>` / `<br>` / `<p>` と実体参照で構成されるため、これで十分。
 *
 * `<a href>` は [linkColor] で下線つきリンクにし、`URL` タグでクリック位置を引ける。
 * `<br>` と段落系タグは改行になる。
 */
fun htmlToAnnotatedString(
    html: String,
    linkColor: Color,
): AnnotatedString {
    if (html.isBlank()) return AnnotatedString("")

    val normalized = html.replace("\r\n", "\n")
    val builder =
        buildAnnotatedString {
            var cursor = 0
            var currentHref: String? = null
            for (token in NODE_PATTERN.findAll(normalized)) {
                appendCaptionText(normalized.substring(cursor, token.range.first), currentHref, linkColor)
                cursor = token.range.last + 1
                val tag = token.value
                when (val name = tagName(tag)) {
                    "a" -> currentHref = if (tag.startsWith("</")) null else extractHref(tag)
                    "br", "p", "div" -> append('\n')
                }
            }
            appendCaptionText(normalized.substring(cursor), currentHref, linkColor)
        }
    return builder
}

private fun AnnotatedString.Builder.appendCaptionText(
    raw: String,
    href: String?,
    linkColor: Color,
) {
    if (raw.isEmpty()) return
    val text = decodeEntities(raw)
    val start = length
    append(text)
    if (href != null) {
        addLink(
            LinkAnnotation.Url(
                url = href,
                styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            ),
            start = start,
            end = length,
        )
    }
}

private fun tagName(tag: String): String =
    tag
        .trim()
        .removePrefix("<")
        .removePrefix("/")
        .substringBefore(' ')
        .substringBefore("/")
        .substringBefore('>')
        .lowercase()

private fun extractHref(tag: String): String? {
    val match = HREF_PATTERN.find(tag) ?: return null
    val value = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: return null
    return decodeEntities(value).takeIf { it.isNotBlank() }
}

private val NODE_PATTERN = Regex("""<[^>]+>""")
private val HREF_PATTERN = Regex("""href\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
private val ENTITY_PATTERN = Regex("""&(#?[A-Za-z0-9]+);""")

private fun decodeEntities(text: String): String {
    if (text.indexOf('&') < 0) return text
    return ENTITY_PATTERN.replace(text) { match ->
        when (val name = match.groupValues[1].lowercase()) {
            "nbsp" -> " "
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos", "#39" -> "'"
            else -> decodeNumericEntity(name) ?: match.value
        }
    }
}

private fun decodeNumericEntity(name: String): String? {
    if (!name.startsWith("#")) return null
    val body = name.removePrefix("#")
    val codePoint =
        if (body.startsWith("x") || body.startsWith("X")) {
            body.drop(1).toIntOrNull(16)
        } else {
            body.toIntOrNull()
        } ?: return null
    if (codePoint !in 1..0x10FFFF) return null
    if (codePoint <= 0xFFFF) return codePoint.toChar().toString()
    val offset = codePoint - 0x10000
    val high = (0xD800 + (offset shr 10)).toChar()
    val low = (0xDC00 + (offset and 0x3FF)).toChar()
    return "$high$low"
}
