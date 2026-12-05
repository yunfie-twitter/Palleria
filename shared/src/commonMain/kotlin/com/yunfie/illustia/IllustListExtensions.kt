@file:Suppress("TooManyFunctions")

package com.yunfie.illustia

import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.settings.AppSettings

fun List<Illust>.replaceIllustIfPresent(updated: Illust): List<Illust> {
    val index = indexOfFirst { it.id == updated.id }
    if (index < 0 || this[index] == updated) return this
    return toMutableList().also { it[index] = updated }
}

fun List<Illust>.replaceOrAppend(updated: Illust): List<Illust> {
    val index = indexOfFirst { it.id == updated.id }
    return when {
        index < 0 -> {
            buildList(size + 1) {
                add(updated)
                addAll(this@replaceOrAppend)
            }
        }

        this[index] == updated -> {
            this
        }

        else -> {
            toMutableList().also { it[index] = updated }
        }
    }
}

fun List<Illust>.removeIllustIfPresent(id: Long): List<Illust> {
    val index = indexOfFirst { it.id == id }
    if (index < 0) return this
    return toMutableList().also { it.removeAt(index) }
}

fun List<Illust>.appendIllusts(next: List<Illust>): List<Illust> {
    if (next.isEmpty()) return this
    val existingIds = HashSet<Long>(this.size + next.size)
    this.forEach { existingIds.add(it.id) }
    return buildList(this.size + next.size) {
        addAll(this@appendIllusts)
        next.forEach { illust ->
            if (existingIds.add(illust.id)) add(illust)
        }
    }
}

fun newHomeItemsToStage(
    refreshedItems: List<Illust>,
    currentItems: List<Illust>,
    pendingItems: List<Illust>,
): List<Illust> {
    val existingIds = HashSet<Long>(currentItems.size + pendingItems.size + refreshedItems.size)
    currentItems.forEach { existingIds.add(it.id) }
    val staged = ArrayList<Illust>(refreshedItems.size + pendingItems.size)
    refreshedItems.forEach { if (existingIds.add(it.id)) staged.add(it) }
    pendingItems.forEach { if (existingIds.add(it.id)) staged.add(it) }
    return staged
}

private fun Illust.isRestricted(
    filterR18: Boolean,
    filterR18G: Boolean,
    filterAi: Boolean,
): Boolean {
    var restricted = false
    if (filterR18 && isR18) restricted = true
    if (filterR18G && isR18G) restricted = true
    if (filterAi && isAi) restricted = true
    return restricted
}

private fun NovelPreview.isRestricted(
    filterR18: Boolean,
    filterR18G: Boolean,
): Boolean {
    var restricted = false
    if (filterR18 && isR18) restricted = true
    if (filterR18G && isR18G) restricted = true
    return restricted
}

private fun List<Illust>.filterRestricted(
    filterR18: Boolean,
    filterR18G: Boolean,
    filterAi: Boolean,
): List<Illust> {
    val hasFilter = filterR18 || filterR18G || filterAi
    if (isEmpty() || !hasFilter) return this
    val hasRestricted = any { it.isRestricted(filterR18, filterR18G, filterAi) }
    return if (hasRestricted) filterNot { it.isRestricted(filterR18, filterR18G, filterAi) } else this
}

private fun List<NovelPreview>.filterRestrictedNovels(
    filterR18: Boolean,
    filterR18G: Boolean,
): List<NovelPreview> {
    val hasFilter = filterR18 || filterR18G
    if (isEmpty() || !hasFilter) return this
    val hasRestricted = any { it.isRestricted(filterR18, filterR18G) }
    return if (hasRestricted) filterNot { it.isRestricted(filterR18, filterR18G) } else this
}

/** True when every setting that affects list filtering is unchanged, so [withSettings] work can be skipped. */
fun AppSettings.filtersMatch(other: AppSettings): Boolean =
    mutedIllusts == other.mutedIllusts &&
        mutedUsers == other.mutedUsers &&
        mutedTags == other.mutedTags &&
        mutedTagPatterns == other.mutedTagPatterns &&
        mutedTagCombos == other.mutedTagCombos &&
        allowR18 == other.allowR18 &&
        allowR18G == other.allowR18G &&
        hideAiWorks == other.hideAiWorks &&
        showR18Badge == other.showR18Badge &&
        showRelatedR18 == other.showRelatedR18

@Suppress("CyclomaticComplexMethod")
fun IllustiaUiState.withSettings(settings: AppSettings): IllustiaUiState {
    val filter = settings.toMuteFilter()
    val updated =
        copy(
            settings = settings,
            mutedIllustsSet = filter.illustIds,
            mutedUsersSet = filter.userIds,
            mutedTagsSet = filter.tags,
            mutedTagPatterns = filter.tagPatterns,
            mutedTagCombos = filter.tagCombos,
        )

    val filterR18 = !settings.allowR18
    val filterR18G = settings.allowR18 && !settings.allowR18G
    val filterAi = settings.hideAiWorks
    val filterRelatedR18 = filterR18 || !settings.showR18Badge || !settings.showRelatedR18
    val filterRelatedR18G = filterR18G || filterRelatedR18
    val hasFilter = filterR18 || filterR18G || filterAi || filterRelatedR18
    if (!hasFilter) return updated

    val updatedRankingMode =
        if (updated.rankingModeItems.isEmpty()) {
            updated.rankingModeItems
        } else {
            updated.rankingModeItems.mapValues { (_, list) ->
                list.filterRestricted(filterR18, filterR18G, filterAi)
            }
        }

    return updated.copy(
        homeItems = updated.homeItems.filterRestricted(filterR18, filterR18G, filterAi),
        pendingHomeItems = updated.pendingHomeItems.filterRestricted(filterR18, filterR18G, filterAi),
        searchItems = updated.searchItems.filterRestricted(filterR18, filterR18G, filterAi),
        timelineItems = updated.timelineItems.filterRestricted(filterR18, filterR18G, filterAi),
        shortsFeedItems = updated.shortsFeedItems.filterRestricted(filterR18, filterR18G, filterAi),
        watchlistItems = updated.watchlistItems.filterRestricted(filterR18, filterR18G, filterAi),
        rankingItems = updated.rankingItems.filterRestricted(filterR18, filterR18G, filterAi),
        rankingModeItems = updatedRankingMode,
        relatedIllusts = updated.relatedIllusts.filterRestricted(filterRelatedR18, filterRelatedR18G, filterAi),
        bookmarkItems = updated.bookmarkItems.filterRestricted(filterR18, filterR18G, filterAi),
        selectedUserIllusts = updated.selectedUserIllusts.filterRestricted(filterR18, filterR18G, filterAi),
        selectedUserBookmarks = updated.selectedUserBookmarks.filterRestricted(filterR18, filterR18G, filterAi),
        searchNovelItems = updated.searchNovelItems.filterRestrictedNovels(filterR18, filterR18G),
        novelItems = updated.novelItems.filterRestrictedNovels(filterR18, filterR18G),
    )
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
fun IllustiaUiState.withUpdatedIllust(updated: Illust): IllustiaUiState {
    val updatedHome = homeItems.replaceIllustIfPresent(updated)
    val updatedPendingHome = pendingHomeItems.replaceIllustIfPresent(updated)
    val updatedSearch = searchItems.replaceIllustIfPresent(updated)
    val updatedTimeline = timelineItems.replaceIllustIfPresent(updated)
    val updatedShortsFeed = shortsFeedItems.replaceIllustIfPresent(updated)
    val updatedWatchlist = watchlistItems.replaceIllustIfPresent(updated)
    val updatedRanking = rankingItems.replaceIllustIfPresent(updated)
    var rankingModeChanged = false
    val updatedRankingModeItems =
        if (rankingModeItems.isEmpty()) {
            rankingModeItems
        } else {
            val nextMap = LinkedHashMap<String, List<Illust>>(rankingModeItems.size)
            rankingModeItems.forEach { (key, list) ->
                val replaced = list.replaceIllustIfPresent(updated)
                if (replaced !== list) {
                    rankingModeChanged = true
                }
                nextMap[key] = replaced
            }
            if (rankingModeChanged) nextMap else rankingModeItems
        }
    val updatedRelated = relatedIllusts.replaceIllustIfPresent(updated)
    val updatedHistory = settings.viewHistory.replaceIllustIfPresent(updated)
    val updatedBookmarks =
        if (updated.isBookmarked) {
            bookmarkItems.replaceOrAppend(updated)
        } else {
            bookmarkItems.removeIllustIfPresent(updated.id)
        }
    val updatedUserIllusts = selectedUserIllusts.replaceIllustIfPresent(updated)
    val updatedUserBookmarks = selectedUserBookmarks.replaceIllustIfPresent(updated)
    val updatedSelected = if (selectedIllust?.id == updated.id) updated else selectedIllust
    val updatedImageViewer = if (imageViewerIllust?.id == updated.id) updated else imageViewerIllust

    val unchanged =
        updatedHome === homeItems &&
            updatedPendingHome === pendingHomeItems &&
            updatedSearch === searchItems &&
            updatedTimeline === timelineItems &&
            updatedShortsFeed === shortsFeedItems &&
            updatedWatchlist === watchlistItems &&
            updatedRanking === rankingItems &&
            !rankingModeChanged &&
            updatedRelated === relatedIllusts &&
            updatedHistory === settings.viewHistory &&
            updatedBookmarks === bookmarkItems &&
            updatedUserIllusts === selectedUserIllusts &&
            updatedUserBookmarks === selectedUserBookmarks &&
            updatedSelected === selectedIllust &&
            updatedImageViewer === imageViewerIllust

    if (unchanged) {
        return this
    }

    return copy(
        homeItems = updatedHome,
        pendingHomeItems = updatedPendingHome,
        searchItems = updatedSearch,
        timelineItems = updatedTimeline,
        shortsFeedItems = updatedShortsFeed,
        watchlistItems = updatedWatchlist,
        rankingItems = updatedRanking,
        rankingModeItems = updatedRankingModeItems,
        relatedIllusts = updatedRelated,
        settings = settings.copy(viewHistory = updatedHistory),
        bookmarkItems = updatedBookmarks,
        selectedUserIllusts = updatedUserIllusts,
        selectedUserBookmarks = updatedUserBookmarks,
        selectedIllust = updatedSelected,
        imageViewerIllust = updatedImageViewer,
    )
}

/**
 * タグのミュート判定をまとめて保持する。正規表現は生成時に一度だけコンパイルする。
 */
class TagMuteRules(
    private val tags: Set<String>,
    private val patterns: List<Regex>,
    private val combos: List<List<String>>,
) {
    val isEmpty: Boolean
        get() = tags.isEmpty() && patterns.isEmpty() && combos.isEmpty()

    fun matches(illustTags: List<String>): Boolean {
        if (isEmpty) return false
        if (tags.isNotEmpty() && illustTags.any { it in tags }) return true
        if (patterns.isNotEmpty() && illustTags.any { tag -> patterns.any { it.containsMatchIn(tag) } }) return true
        if (combos.isNotEmpty()) {
            val tagSet = illustTags.toHashSet()
            if (combos.any { combo -> combo.all { it in tagSet } }) return true
        }
        return false
    }
}

fun MuteFilter.toTagMuteRules(): TagMuteRules =
    TagMuteRules(
        tags = tags,
        patterns = tagPatterns.mapNotNull { pattern -> runCatching { Regex(pattern) }.getOrNull() },
        combos = tagCombos,
    )

fun AppSettings.toTagMuteRules(): TagMuteRules = toMuteFilter().toTagMuteRules()

fun List<Illust>.visibleWith(filter: MuteFilter): List<Illust> {
    if (filter.isEmpty) {
        return this
    }
    val tagRules = filter.toTagMuteRules()
    return filterNot { illust ->
        illust.id in filter.illustIds ||
            illust.artistId in filter.userIds ||
            tagRules.matches(illust.tags)
    }
}

fun List<Illust>.visibleWith(state: IllustiaUiState): List<Illust> =
    visibleWith(
        MuteFilter(
            illustIds = state.mutedIllustsSet,
            userIds = state.mutedUsersSet,
            tags = state.mutedTagsSet,
            tagPatterns = state.mutedTagPatterns,
            tagCombos = state.mutedTagCombos,
        ),
    )

fun List<Illust>.visibleWithSettings(settings: AppSettings): List<Illust> {
    val list = visibleWith(settings.toMuteFilter())
    val r18Filtered =
        if (!settings.allowR18) {
            list.filterNot { it.isR18 }
        } else if (!settings.allowR18G) {
            list.filterNot { it.isR18G }
        } else {
            list
        }
    return if (settings.hideAiWorks) r18Filtered.filterNot { it.isAi } else r18Filtered
}

fun List<Illust>.visibleRelatedWithSettings(settings: AppSettings): List<Illust> {
    val base = visibleWithSettings(settings)
    return if (settings.showR18Badge && settings.showRelatedR18) {
        base
    } else {
        base.filterNot { it.isR18 || it.isR18G }
    }
}

fun List<NovelPreview>.visibleNovelsWithSettings(settings: AppSettings): List<NovelPreview> {
    val filter = settings.toMuteFilter()
    val userFiltered = if (filter.userIds.isEmpty()) this else filterNot { it.userId in filter.userIds }
    return if (!settings.allowR18) {
        userFiltered.filterNot { it.isR18 }
    } else if (!settings.allowR18G) {
        userFiltered.filterNot { it.isR18G }
    } else {
        userFiltered
    }
}

fun List<Illust>.visibleWithMutedTagsVisible(settings: AppSettings): List<Illust> {
    val filter = settings.toMuteFilter()
    val list =
        if (filter.illustIds.isEmpty() && filter.userIds.isEmpty()) {
            this
        } else {
            filterNot { illust ->
                illust.id in filter.illustIds ||
                    illust.artistId in filter.userIds
            }
        }
    return list.applyR18AiFilters(settings)
}

/**
 * ミュート作品を（タグ・作家・作品すべて）残したまま R18 / AI フィルタだけを適用する。
 * プロフィール・ブックマーク・漫画シリーズなど、ミュート作品をマスクカードで見せたい一覧向け。
 */
fun List<Illust>.visibleKeepingMuted(settings: AppSettings): List<Illust> = applyR18AiFilters(settings)

private fun List<Illust>.applyR18AiFilters(settings: AppSettings): List<Illust> {
    val r18Filtered =
        when {
            !settings.allowR18 -> filterNot { it.isR18 }
            !settings.allowR18G -> filterNot { it.isR18G }
            else -> this
        }
    return if (settings.hideAiWorks) r18Filtered.filterNot { it.isAi } else r18Filtered
}

fun Illust.isMutedByTags(mutedTags: Set<String>): Boolean {
    if (mutedTags.isEmpty()) return false
    return tags.any { it in mutedTags }
}

fun Illust.isMutedByTags(rules: TagMuteRules): Boolean = rules.matches(tags)

fun Illust.isMutedByTags(settings: AppSettings): Boolean {
    if (settings.mutedTags.isEmpty() && settings.mutedTagPatterns.isEmpty() && settings.mutedTagCombos.isEmpty()) return false
    return settings.toTagMuteRules().matches(tags)
}

/** タグ・作家・作品のいずれかでミュートされているか（マスクカード表示の判定に使う）。 */
fun Illust.isMutedByAny(settings: AppSettings): Boolean {
    if (id in settings.mutedIllusts) return true
    if (artistId in settings.mutedUsers) return true
    return isMutedByTags(settings)
}

/** タグ・作家・作品いずれかのミュート判定を一度だけ構築して使い回す軽量述語。 */
class AnyMuteRules private constructor(
    private val illustIds: Set<Long>,
    private val userIds: Set<Long>,
    private val tagRules: TagMuteRules,
) {
    val isEmpty: Boolean
        get() = illustIds.isEmpty() && userIds.isEmpty() && tagRules.isEmpty

    fun matches(illust: Illust): Boolean {
        if (illustIds.isNotEmpty() && illust.id in illustIds) return true
        if (userIds.isNotEmpty() && illust.artistId in userIds) return true
        return tagRules.matches(illust.tags)
    }

    companion object {
        fun from(settings: AppSettings): AnyMuteRules {
            val filter = settings.toMuteFilter()
            return AnyMuteRules(
                illustIds = filter.illustIds,
                userIds = filter.userIds,
                tagRules = filter.toTagMuteRules(),
            )
        }
    }
}

/**
 * 検索結果のミュート扱い。
 *
 * `showMutedInSearch` が false（既定）なら全ミュート作品を取り除く。
 * true ならミュート作品も残し、カード側でテキスト＋アイコンのマスク表示にする。
 * R18 / AI のフィルタは設定どおり常に適用する。
 */
fun List<Illust>.visibleInSearch(settings: AppSettings): List<Illust> {
    val muteApplied = if (settings.showMutedInSearch) this else visibleWith(settings.toMuteFilter())
    val r18Filtered =
        when {
            !settings.allowR18 -> muteApplied.filterNot { it.isR18 }
            !settings.allowR18G -> muteApplied.filterNot { it.isR18G }
            else -> muteApplied
        }
    return if (settings.hideAiWorks) r18Filtered.filterNot { it.isAi } else r18Filtered
}
