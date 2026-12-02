package com.yunfie.illustia

import com.yunfie.illustia.models.Illust
import kotlin.random.Random

fun interleaveIllusts(
    first: List<Illust>,
    second: List<Illust>,
): List<Illust> =
    buildList(first.size + second.size) {
        val seenIds = HashSet<Long>(first.size + second.size)
        repeat(maxOf(first.size, second.size)) { index ->
            first.getOrNull(index)?.takeIf { seenIds.add(it.id) }?.let(::add)
            second.getOrNull(index)?.takeIf { seenIds.add(it.id) }?.let(::add)
        }
    }

/**
 * ショートフィードの並びに、関連作品と「低確率の閲覧履歴」を混ぜる。
 * - 関連作品: [base] を4件進むごとに1件差し込む（最大 [maxRelated] 件）
 * - 閲覧履歴: 1件ごとに [historyChance] の確率で差し込む
 * 既に [base] に含まれる作品IDは重複追加しない。
 */
fun blendShortsFeed(
    base: List<Illust>,
    related: List<Illust>,
    history: List<Illust>,
    maxRelated: Int = 8,
    historyChance: Float = 0.12f,
    random: Random = Random.Default,
): List<Illust> {
    if (base.isEmpty() && related.isEmpty() && history.isEmpty()) return base
    val result = ArrayList<Illust>(base.size + maxRelated)
    val seen = HashSet<Long>(base.size + maxRelated + history.size)

    fun addIfNew(illust: Illust) {
        if (seen.add(illust.id)) result.add(illust)
    }

    var relatedIndex = 0
    var historyIndex = 0
    base.forEachIndexed { index, illust ->
        addIfNew(illust)
        if ((index + 1) % 4 == 0 && relatedIndex < related.size && relatedIndex < maxRelated) {
            addIfNew(related[relatedIndex++])
        }
        if (historyIndex < history.size && random.nextFloat() < historyChance) {
            addIfNew(history[historyIndex++])
        }
    }
    while (relatedIndex < related.size && relatedIndex < maxRelated) {
        addIfNew(related[relatedIndex++])
    }
    while (historyIndex < history.size && random.nextFloat() < 0.5f) {
        addIfNew(history[historyIndex++])
    }
    return result
}
