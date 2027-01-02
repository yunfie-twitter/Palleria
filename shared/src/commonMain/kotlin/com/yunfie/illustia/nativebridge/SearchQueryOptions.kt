package com.yunfie.illustia.nativebridge

import com.yunfie.illustia.models.SearchAgeRestriction
import com.yunfie.illustia.models.SearchBookmarkFilter
import com.yunfie.illustia.models.SearchDuration
import com.yunfie.illustia.models.SearchSort
import com.yunfie.illustia.models.SearchTarget
import com.yunfie.illustia.models.SearchWorkType

/**
 * `palleria://search/<word>?...` のクエリ文字列から読み取る検索オプション。
 *
 * null の項目は「現在の設定を変更しない」を意味する。
 * 検索対象・並び順・作品種別・期間・ブックマーク数・R-18 の可否・AI 作品の非表示を指定できる。
 */
data class SearchQueryOptions(
    val sort: SearchSort? = null,
    val target: SearchTarget? = null,
    val workType: SearchWorkType? = null,
    val duration: SearchDuration? = null,
    val bookmarkFilter: SearchBookmarkFilter? = null,
    val ageRestriction: SearchAgeRestriction? = null,
    val allowR18: Boolean? = null,
    val hideAiWorks: Boolean? = null,
) {
    val isEmpty: Boolean
        get() =
            sort == null &&
                target == null &&
                workType == null &&
                duration == null &&
                bookmarkFilter == null &&
                ageRestriction == null &&
                allowR18 == null &&
                hideAiWorks == null

    companion object {
        /** `&` 区切りのクエリ文字列（先頭の `?` は任意）を解釈する。 */
        fun parse(query: String): SearchQueryOptions {
            val params = parseParams(query)
            return SearchQueryOptions(
                sort = params.firstValue("sort", "order")?.let(::parseSort),
                target = params.firstValue("target")?.let(::parseTarget),
                workType = params.firstValue("type", "worktype", "work")?.let(::parseWorkType),
                duration = params.firstValue("duration", "period")?.let(::parseDuration),
                bookmarkFilter = params.firstValue("bookmarks", "bookmark")?.let(::parseBookmark),
                ageRestriction = params.firstValue("age", "rating")?.let(::parseAge),
                allowR18 = params.firstValue("r18", "allowr18", "include_r18")?.let(::parseBool),
                hideAiWorks = params.firstValue("ai", "hideai", "hide_ai", "hideaiworks")?.let(::parseHideAi),
            )
        }

        private fun parseParams(query: String): Map<String, List<String>> {
            val cleaned = query.substringAfter('?', query).substringBefore('#')
            if (cleaned.isBlank()) return emptyMap()
            return cleaned
                .split('&')
                .mapNotNull { pair ->
                    val rawKey = pair.substringBefore('=')
                    if (rawKey.isBlank()) return@mapNotNull null
                    val key = rawKey.lowercase()
                    val value = decodeUrlComponent(pair.substringAfter('=', "").replace('+', ' ')).trim()
                    key to value
                }.groupBy({ it.first }, { it.second })
        }

        private fun Map<String, List<String>>.firstValue(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { this[it]?.lastOrNull() }?.takeIf { it.isNotBlank() }

        private fun parseSort(value: String): SearchSort? =
            when (value.lowercase()) {
                "date_desc", "new", "newest", "desc", "latest" -> SearchSort.DateDesc
                "date_asc", "old", "oldest", "asc" -> SearchSort.DateAsc
                "popular", "popular_desc", "pop" -> SearchSort.PopularDesc
                else -> null
            }

        private fun parseTarget(value: String): SearchTarget? =
            when (value.lowercase()) {
                "tags", "partial", "partial_match", "partial_match_for_tags", "tag" -> SearchTarget.PartialTags
                "exact", "exact_match", "exact_match_for_tags" -> SearchTarget.ExactTags
                "title", "caption", "title_and_caption", "text" -> SearchTarget.TitleAndCaption
                else -> null
            }

        private fun parseWorkType(value: String): SearchWorkType? =
            when (value.lowercase()) {
                "all", "artworks", "any" -> SearchWorkType.Artworks
                "illust_and_ugoira", "illustrations_and_ugoira", "illust,ugoira" -> SearchWorkType.IllustrationsAndUgoira
                "illust", "illustration", "illustrations", "picture" -> SearchWorkType.Illustrations
                "ugoira", "animation" -> SearchWorkType.Ugoira
                "manga", "comic" -> SearchWorkType.Manga
                "novel", "novels", "book" -> SearchWorkType.Novels
                else -> null
            }

        private fun parseDuration(value: String): SearchDuration? =
            when (value.lowercase()) {
                "all", "any" -> SearchDuration.All
                "day", "24h", "within_last_day", "today" -> SearchDuration.Day
                "week", "within_last_week", "7d" -> SearchDuration.Week
                "month", "within_last_month", "30d" -> SearchDuration.Month
                else -> null
            }

        private fun parseBookmark(value: String): SearchBookmarkFilter? =
            when (value.lowercase()) {
                "none", "0", "off" -> SearchBookmarkFilter.None
                "100", "over100", "100users" -> SearchBookmarkFilter.Over100
                "500", "over500", "500users" -> SearchBookmarkFilter.Over500
                "1000", "over1000", "1000users" -> SearchBookmarkFilter.Over1000
                "5000", "over5000", "5000users" -> SearchBookmarkFilter.Over5000
                else -> null
            }

        private fun parseAge(value: String): SearchAgeRestriction? =
            when (value.lowercase()) {
                "all", "none", "off" -> SearchAgeRestriction.All
                "r18" -> SearchAgeRestriction.R18
                "r18g", "r18-g" -> SearchAgeRestriction.R18G
                else -> null
            }

        private fun parseHideAi(value: String): Boolean? =
            when (value.lowercase()) {
                "hide", "hidden", "yes", "true", "1", "on", "exclude" -> true
                "show", "no", "false", "0", "off", "include" -> false
                else -> null
            }

        private fun parseBool(value: String): Boolean? =
            when (value.lowercase()) {
                "yes", "true", "1", "on", "include" -> true
                "no", "false", "0", "off", "exclude" -> false
                else -> null
            }
    }
}
