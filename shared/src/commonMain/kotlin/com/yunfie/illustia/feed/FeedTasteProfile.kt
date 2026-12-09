package com.yunfie.illustia.feed

import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.platform.FileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.exp
import kotlin.math.ln

/*
 * ショートフィードの推薦に使う「嗜好」を 2 層で持つ。
 *
 * - [FeedProfile]: 数週間〜数か月スケールの安定した好み。専用ストア（JSON）に永続化し、
 *   読み込み時に時間減衰させて「最近の興味」を重く見る。
 * - [FeedSessionState]: 今このセッションで見ている文脈（直近タグ/作者・スキップ連続数・
 *   スワイプ速度・滞留時間・探索/濃いモード）。プロセス内のみで保持する。
 *
 * 両者を束ねた [FeedTasteSignals] をランカーが読む。追加の通信は要らない。
 */

/** 曜日×時間帯のうち 1 セルに貯める嗜好のまとめ。 */
@Serializable
data class TimeBucketAffinity(
    /** この時間帯での閲覧数。 */
    var samples: Int = 0,
    /** この時間帯で好まれた（滞留/BM）タグの擬似カウント。 */
    var weight: Double = 0.0,
)

/**
 * 長期プロファイル。タグ・作者・ジャンル・R-18 好み・時間帯傾向を集計する。
 *
 * 値はすべて「時間減衰済みの重み」で、[decayed] で常に新しい観測へ寄せる。
 */
@Serializable
data class FeedProfile(
    /** 小文字化タグ → 嗜好の重み。 */
    val tagAffinity: Map<String, Double> = emptyMap(),
    /** 作者 ID → 信頼スコア。 */
    val artistTrust: Map<Long, Double> = emptyMap(),
    /** ジャンル/テーマの粗いキー（タグの代表語）→ 重み。 */
    val genreAffinity: Map<String, Double> = emptyMap(),
    /** R-18 を好む傾向（-1..1）。滞留や BM で更新。 */
    val r18Affinity: Double = 0.0,
    /** 7×6（曜日×4時間）の時間帯傾向。 */
    val weekdayHourAffinity: List<TimeBucketAffinity> = emptyList(),
    /** 最後に更新した時刻（epoch millis）。減衰の基準。 */
    val updatedAtMillis: Long = 0L,
    /** このプロファイルを作った時刻。 */
    val createdAtMillis: Long = 0L,
) {
    companion object {
        /** タグ/作者スコアの半減期（14 日）。 */
        const val HALF_LIFE_DAYS: Double = 14.0
        const val MAX_TAG_ENTRIES: Int = 400
        const val MAX_ARTIST_ENTRIES: Int = 200
        const val MAX_GENRE_ENTRIES: Int = 120

        /** 時間帯バケット数（7 曜日 × 6 コマ）。 */
        const val TIME_BUCKETS: Int = 42

        fun empty(nowMillis: Long): FeedProfile =
            FeedProfile(
                weekdayHourAffinity = List(TIME_BUCKETS) { TimeBucketAffinity() },
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis,
            )
    }
}

private const val MILLIS_PER_DAY = 86_400_000.0

/**
 * 経過時間に応じて全スコアを減衰させる。減衰率はタグ/作者で半減期 [FeedProfile.HALF_LIFE_DAYS]。
 * 時間帯バケットのサンプル数は据え置き、重みだけ減衰させる。
 */
fun FeedProfile.decayed(nowMillis: Long): FeedProfile {
    if (updatedAtMillis <= 0L || nowMillis <= updatedAtMillis) return this
    val elapsedDays = (nowMillis - updatedAtMillis) / MILLIS_PER_DAY
    val factor = exp(-ln(2.0) * elapsedDays / FeedProfile.HALF_LIFE_DAYS)
    if (factor >= 0.999) return this
    return copy(
        tagAffinity = tagAffinity.mapValues { it.value * factor }.filterValues { it > 0.01 },
        artistTrust = artistTrust.mapValues { it.value * factor }.filterValues { it > 0.01 },
        genreAffinity = genreAffinity.mapValues { it.value * factor }.filterValues { it > 0.01 },
        r18Affinity = r18Affinity * factor,
        weekdayHourAffinity = weekdayHourAffinity.map { it.copy(weight = it.weight * factor) },
        updatedAtMillis = nowMillis,
    )
}

/** 作者信頼を -?..1 に正規化したうえでロジスティックする（急峻すぎない信頼度）。 */
fun FeedProfile.artistTrustScore(artistId: Long): Double {
    val raw = artistTrust[artistId] ?: return 0.0
    return ln(1.0 + raw.coerceAtLeast(0.0))
}

/**
 * 長期プロファイルの観測を 1 件ぶん畳み込む。
 *
 * [dwellMs] は閲覧滞留、[bookmarked]/[liked] は強い正のシグナル、[skipped] は弱い負のシグナル。
 * これらは「その作品のタグ・作者・R-18・時間帯」に分配される。
 */
fun FeedProfile.observe(
    illust: Illust,
    nowMillis: Long,
    dwellMs: Long,
    bookmarked: Boolean,
    skipped: Boolean,
): FeedProfile {
    val base = decayed(nowMillis)
    // 観測の強さ: BM は最強、長い滞留は強め、スキップは弱い負。
    val dwellSeconds = (dwellMs / 1000.0).coerceIn(0.0, 60.0)
    val strength =
        when {
            bookmarked -> 1.0
            skipped -> -0.35
            else -> (dwellSeconds / 15.0).coerceIn(0.0, 1.0) * 0.6 - 0.05
        }
    if (strength == 0.0) return base

    val tagAffinity = base.tagAffinity.toMutableMap()
    illust.tags.forEach { tag ->
        val key = tag.lowercase()
        tagAffinity[key] = ((tagAffinity[key] ?: 0.0) + strength).coerceIn(-5.0, 20.0)
    }
    val genreKey = genreKeyOf(illust)
    val genreAffinity = base.genreAffinity.toMutableMap()
    if (genreKey != null) {
        genreAffinity[genreKey] = ((genreAffinity[genreKey] ?: 0.0) + strength).coerceIn(-5.0, 20.0)
    }
    val artistTrust = base.artistTrust.toMutableMap()
    artistTrust[illust.artistId] = ((artistTrust[illust.artistId] ?: 0.0) + strength).coerceIn(-5.0, 20.0)

    val r18Target = if (illust.isR18) 1.0 else 0.0
    val r18Affinity = (base.r18Affinity * 0.98 + (r18Target - 0.5) * strength * 0.1).coerceIn(-1.0, 1.0)

    val buckets = base.weekdayHourAffinity.toMutableList()
    if (buckets.size == FeedProfile.TIME_BUCKETS) {
        val idx = timeBucketIndex(nowMillis)
        val bucket = buckets[idx]
        buckets[idx] =
            bucket.copy(
                samples = bucket.samples + 1,
                weight = (bucket.weight + strength.coerceAtLeast(0.0)).coerceIn(0.0, 500.0),
            )
    }

    return base.copy(
        tagAffinity = tagAffinity.pruneTo(FeedProfile.MAX_TAG_ENTRIES),
        artistTrust = artistTrust.pruneTo(FeedProfile.MAX_ARTIST_ENTRIES),
        genreAffinity = genreAffinity.pruneTo(FeedProfile.MAX_GENRE_ENTRIES),
        r18Affinity = r18Affinity,
        weekdayHourAffinity = buckets,
        updatedAtMillis = nowMillis,
    )
}

/** 重要度の低いエントリを落として上限以内に畳む。 */
private fun <K> Map<K, Double>.pruneTo(max: Int): Map<K, Double> =
    if (size <= max) this else entries.sortedByDescending { kotlin.math.abs(it.value) }.take(max).associate { it.key to it.value }

/** ジャンル・テーマの粗いキー。先頭タグを採用（タグ順は Pixiv 由来で揺れるため補助的に使う）。 */
private fun genreKeyOf(illust: Illust): String? =
    illust.tags
        .firstOrNull { tag ->
            val t = tag.lowercase()
            t != "r-18" && t != "r18" && t != "r-18g" && t != "r18g" && t != "ai"
        }?.lowercase()

/** 7 曜日 × 6（4 時間）コマのバケット index。 */
fun timeBucketIndex(nowMillis: Long): Int {
    val dayOfWeek = ((nowMillis / MILLIS_PER_DAY).toLong() + 4) % 7 // 1970-01-01 は木曜(4)
    val hour = ((nowMillis % (24 * 3_600_000L)) / 3_600_000L).toInt()
    return (dayOfWeek.toInt().coerceIn(0, 6)) * 6 + (hour / 4).coerceIn(0, 5)
}

/**
 * 長期プロファイルの専用ストア。JSON をアトミックに書き換える。
 *
 * 置き場所はキャッシュ配下でも、欠損・破損時は「コールドスタート」として扱い、
 * 呼び出し側が `viewHistory`/`favoriteTags` から再構築できることを前提にする。
 */
class FeedProfileStore(
    private val fileSystem: FileSystem,
    private val directory: String,
    private val now: () -> Long,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val path = "${directory.trimEnd('/')}/profile.json"

    fun read(): FeedProfile? {
        val entry = fileSystem.stat(path) ?: return null
        if (entry.isDirectory || entry.size <= 0L || entry.size > MAX_BYTES) return null
        val text = fileSystem.readText(path) ?: return null
        return runCatching { json.decodeFromString(FeedProfile.serializer(), text).decayed(now()) }.getOrNull()
    }

    fun write(profile: FeedProfile) {
        runCatching {
            val payload = json.encodeToString(FeedProfile.serializer(), profile)
            if (payload.length > MAX_BYTES) return
            fileSystem.makeDirectories(directory)
            val staging = fileSystem.createTempFile(prefix = "feed-profile", suffix = ".tmp", directory = directory)
            fileSystem.openWrite(staging).use { it.write(payload.encodeToByteArray()) }
            fileSystem.copy(staging, path)
            fileSystem.delete(staging)
        }
    }

    fun clear() {
        runCatching { fileSystem.delete(path) }
    }

    private companion object {
        const val MAX_BYTES = 512 * 1024
    }
}
