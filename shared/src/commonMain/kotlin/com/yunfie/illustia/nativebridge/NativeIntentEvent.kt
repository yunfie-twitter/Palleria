package com.yunfie.illustia.nativebridge

/**
 * 外部から渡された共有・リンクの意図。
 *
 * `Intent` の詳細は `androidApp` 側に残し、ViewModel 層はこの型だけを受け取る。
 */
sealed interface NativeIntentEvent {
    data class Artwork(
        val id: Long,
        val playRickroll: Boolean = false,
    ) : NativeIntentEvent

    data class User(
        val id: Long,
    ) : NativeIntentEvent

    data class Tag(
        val tag: String,
    ) : NativeIntentEvent

    /**
     * `palleria://search/<word>?...` の検索意図。
     * クエリ文字列でオプションを上書きできる（null の項目は現在の設定を維持）。
     */
    data class Search(
        val word: String,
        val options: SearchQueryOptions = SearchQueryOptions(),
    ) : NativeIntentEvent

    data class Text(
        val value: String,
    ) : NativeIntentEvent

    data class Image(
        val uri: String,
    ) : NativeIntentEvent
}
