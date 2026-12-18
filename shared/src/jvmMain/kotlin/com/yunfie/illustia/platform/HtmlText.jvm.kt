package com.yunfie.illustia.platform

/**
 * デスクトップ(desktop)の HTML プレーン化。
 *
 * 専用 HTML パーサへ依存しない iOS 実装と同じ [stripHtmlTags] を使い、数値/名前付き実体の
 * 展開・改行保持を Android と揃える。以前はここに手書きの別実装があり、`&#8230;` や
 * `&mdash;` が展開されず改行も潰れていた（Android/iOS と挙動が分裂）。
 */
actual fun htmlToPlainText(html: String): String = stripHtmlTags(html)
