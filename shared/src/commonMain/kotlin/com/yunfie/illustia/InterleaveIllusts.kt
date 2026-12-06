package com.yunfie.illustia

import com.yunfie.illustia.models.Illust
import kotlin.math.ln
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
 * ショートフィードの並び替えに使う興味シグナル。
 *
 * [favoriteTags] は小文字化済みのタグ、[likedArtistIds] はブックマーク済み作品の作家、
 * [seenIds] は既に一度でもフィードに出した作品、[historyIds] は閲覧履歴の作品。
 * すべて既存の設定・状態から作れるため、追加の通信は要らない。
 */
class ShortsFeedContext(
    val favoriteTags: Set<String>,
    val likedArtistIds: Set<Long>,
    val seenIds: Set<Long>,
    val historyIds: Set<Long>,
    /** 同じ作家を連続して何件まで許すか。 */
    val maxPerArtist: Int = 3,
    /** この件数以内に同じ作家・タグが再登場すると減点する。 */
    val diversityWindow: Int = 5,
)

private const val W_FAVORITE_TAG = 1.6
private const val W_LIKED_ARTIST = 2.2
private const val W_POPULARITY = 1.1
private const val W_HISTORY = 0.9
private const val W_SEEN_PENALTY = 1.6
private const val W_ARTIST_REPEAT = 4.0
private const val W_TAG_REPEAT = 1.6
private const val W_JITTER = 0.7

/** 直近すぎる同一作家への追加ペナルティ（直前ほど強い）。 */
private const val W_ARTIST_ADJACENT = 3.0

/** 人気度は対数で頭打ちにして、桁違いのバズ作品が並びを独占しないようにする。 */
private fun Illust.popularityScore(): Double = ln(1.0 + totalBookmarks.coerceAtLeast(0))

private fun Illust.score(context: ShortsFeedContext): Double {
    var score = 0.0
    if (tags.any { it.lowercase() in context.favoriteTags }) score += W_FAVORITE_TAG
    if (artistId in context.likedArtistIds) score += W_LIKED_ARTIST
    score += W_POPULARITY * popularityScore()
    if (id in context.historyIds) {
        // 履歴は「また見たい」シグナル。既読でも再登場させるため seen 減点は付けない。
        score += W_HISTORY
    } else if (id in context.seenIds) {
        score -= W_SEEN_PENALTY
    }
    return score
}

/** 先頭タグ（無ければ null）を多様性のキーにする。 */
private fun Illust.primaryTag(): String? = tags.firstOrNull()?.lowercase()

/**
 * 候補を興味シグナルで並べ替える。
 *
 * スコアの高い順に選びつつ、直近 [ShortsFeedContext.diversityWindow] 件と同じ作家・タグは
 * 減点し、同作家が [ShortsFeedContext.maxPerArtist] 件を超えたら後回しにする。
 * 全候補が作家上限に達したら一時的に上限を無視して残りを消化する。
 * ID は重複させず、既読でも履歴に入っていれば低確率で残る。
 */
fun buildShortsFeed(
    candidates: List<Illust>,
    context: ShortsFeedContext,
    random: Random = Random.Default,
): List<Illust> {
    if (candidates.isEmpty()) return emptyList()
    val unique = ArrayList<Illust>(candidates.size)
    val seen = HashSet<Long>(candidates.size)
    candidates.forEach { if (seen.add(it.id)) unique.add(it) }

    val baseScores = unique.associateWith { illust -> illust.score(context) + random.nextDouble() * W_JITTER }
    val remaining = unique.toMutableList()
    val result = ArrayList<Illust>(unique.size)
    val recentArtists = ArrayDeque<Long>(context.diversityWindow)
    val recentTags = ArrayDeque<String>(context.diversityWindow)
    val perArtistCounts = HashMap<Long, Int>()

    fun effectiveScore(illust: Illust): Double {
        var score = baseScores.getValue(illust)
        // 直近ほど強く減点する: 直前の作家は特に避け、窓の奥ほど弱くする。
        val recentIndex = recentArtists.indexOfLast { it == illust.artistId }
        if (recentIndex >= 0) {
            val age = recentArtists.size - recentIndex // 1 = 直前
            score -= W_ARTIST_REPEAT + W_ARTIST_ADJACENT / age
        }
        if (illust.primaryTag()?.let { it in recentTags } == true) score -= W_TAG_REPEAT
        return score
    }

    while (remaining.isNotEmpty()) {
        var bestIndex = -1
        var bestScore = Double.NEGATIVE_INFINITY
        for (index in remaining.indices) {
            val candidate = remaining[index]
            if ((perArtistCounts[candidate.artistId] ?: 0) >= context.maxPerArtist) continue
            val score = effectiveScore(candidate)
            if (score > bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        // 作家上限で全滅した場合は上限を一旦無視して残りを消化する。
        if (bestIndex < 0) {
            val index = remaining.indices.maxByOrNull { effectiveScore(remaining[it]) } ?: break
            bestIndex = index
        }

        val chosen = remaining.removeAt(bestIndex)
        result += chosen
        perArtistCounts[chosen.artistId] = (perArtistCounts[chosen.artistId] ?: 0) + 1
        recentArtists.addLast(chosen.artistId)
        if (recentArtists.size > context.diversityWindow) recentArtists.removeFirst()
        chosen.primaryTag()?.let { tag ->
            recentTags.addLast(tag)
            if (recentTags.size > context.diversityWindow) recentTags.removeFirst()
        }
    }
    return result
}

/**
 * 既存の並びの末尾を多様性の文脈として引き継ぎ、追加分だけを並べ替える。
 * 続き読み込み時に、直前と同じ作家が先頭に固まるのを避ける。
 */
fun rankShortsFeedAdditions(
    additions: List<Illust>,
    existing: List<Illust>,
    context: ShortsFeedContext,
    maxPrepend: Int = context.diversityWindow,
): List<Illust> {
    val ranked = buildShortsFeed(additions, context)
    if (ranked.size <= 1) return ranked
    val tail = existing.takeLast(maxPrepend)
    val tailArtists = tail.mapTo(HashSet()) { it.artistId }
    val tailTags = tail.mapNotNullTo(HashSet()) { it.primaryTag() }
    // 直前の並びと衝突する候補は先頭側から後ろへ送る（安定）。
    return ranked.sortedBy { illust ->
        (if (illust.artistId in tailArtists) 1 else 0) + (if (illust.primaryTag() in tailTags) 1 else 0)
    }
}
