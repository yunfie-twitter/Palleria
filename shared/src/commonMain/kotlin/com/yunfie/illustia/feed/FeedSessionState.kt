package com.yunfie.illustia.feed

import com.yunfie.illustia.models.Illust
import kotlin.math.ln

/*
 * セッション状態と、長期プロファイルを束ねたランキング用シグナル。
 */

/**
 * 長期プロファイルとセッション状態を束ね、ランカーが読む 1 つのビューにする。
 *
 * [nowEpochDay]/[timeBucket] は新しさ・時間帯評価に使う。null なら各項は 0。
 */
class FeedTasteSignals(
    val profile: FeedProfile,
    val session: FeedSessionState,
    val timeBucket: Int? = null,
) {
    /** 作品のタグ嗜好スコア（長期 × セッション直近分布）。 */
    fun tagAffinity(illust: Illust): Double {
        if (illust.tags.isEmpty()) return 0.0
        var sum = 0.0
        var hits = 0
        illust.tags.forEach { tag ->
            val key = tag.lowercase()
            val longTerm = profile.tagAffinity[key] ?: 0.0
            val recent = session.recentTagShare(key)
            if (longTerm != 0.0 || recent > 0.0) {
                sum += ln(1.0 + longTerm.coerceAtLeast(0.0)) + recent
                hits++
            }
        }
        return if (hits == 0) 0.0 else sum / hits
    }

    /** 作者の信頼スコア（長期 + 直近作者分布）。 */
    fun artistAffinity(illust: Illust): Double {
        val longTerm = profile.artistTrustScore(illust.artistId)
        val recent = if (illust.artistId in session.recentArtistList()) 1.0 else 0.0
        return longTerm + recent * 0.5
    }

    /** この時間帯で好まれているか（0..1）。 */
    fun timeSlotAffinity(): Double {
        val bucket = timeBucket ?: return 0.0
        val cells = profile.weekdayHourAffinity
        if (bucket !in cells.indices) return 0.0
        val cell = cells[bucket]
        if (cell.samples == 0) return 0.0
        return (cell.weight / cell.samples).coerceIn(0.0, 1.0)
    }

    /** 探索モードなら新規性（未閲覧・新作）を、濃いモードなら好み一致を重く見る。 */
    fun modeWeight(): Double =
        when {
            session.explorationMode -> -1.0
            session.heavyPreferenceMode -> 1.0
            else -> 0.0
        }
}

/**
 * 今まさに見ているフィードの文脈。プロセス内のみで保持し、永続化しない。
 *
 * - 直近タグ/作者分布: 多様性のためのスライディングウィンドウ
 * - スキップ連続数: 短い滞留で次へ送った連続回数。増えると探索モードへ寄せる
 * - 最後にブックマークした作品: 関連作を掘る種
 * - 探索モード/濃い嗜好モード: 探索は幅、濃いは深さを優先する
 * - スワイプ速度と滞留時間: 移動の速さと閲覧の深さ（EMA）
 */
class FeedSessionState {
    private val recentTags = ArrayDeque<String>(RECENT_TAG_WINDOW)
    private val recentArtists = ArrayDeque<Long>(RECENT_ARTIST_WINDOW)

    var skipStreak: Int = 0
        private set
    var lastBookmarkedIllustId: Long? = null
        private set

    /** 探索モード: 新しいジャンル/作者を積極的に混ぜる。 */
    var explorationMode: Boolean = false
        private set

    /** 濃い嗜好モード: 好みに近い作品へ集中する。 */
    var heavyPreferenceMode: Boolean = false
        private set

    /** 1 ページあたりの移動速度（page/秒）の移動平均。速いほど流し見。 */
    var swipeSpeedEma: Double = 0.0
        private set

    /** 1 作品あたりの滞留時間（ミリ秒）の移動平均。 */
    var dwellEmaMs: Double = 0.0
        private set

    fun recentTagList(): List<String> = recentTags.toList()

    fun recentArtistList(): List<Long> = recentArtists.toList()

    /** 直近タグの頻度（1.0 が満杯）。 */
    fun recentTagShare(tag: String): Double {
        if (recentTags.isEmpty()) return 0.0
        val key = tag.lowercase()
        return recentTags.count { it == key }.toDouble() / recentTags.size
    }

    fun recordShown(illust: Illust) {
        illust.tags.firstOrNull()?.let { addRecentTag(it) }
        addRecentArtist(illust.artistId)
    }

    /**
     * 1 作品ぶんの閲覧を記録し、モードとスキップ連続数を更新する。
     * [dwellMs] が短く [swipeSpeed] が速いほどスキップ扱い。
     */
    fun recordView(
        illust: Illust?,
        dwellMs: Long,
        swipeSpeed: Double,
        bookmarked: Boolean,
    ) {
        val dwell = dwellMs.coerceAtLeast(0L)
        dwellEmaMs = if (dwellEmaMs == 0.0) dwell.toDouble() else dwellEmaMs * 0.7 + dwell * 0.3
        swipeSpeedEma = swipeSpeedEma * 0.7 + swipeSpeed.coerceAtLeast(0.0) * 0.3

        illust?.let { recordShown(it) }
        if (bookmarked) {
            skipStreak = 0
            illust?.let { lastBookmarkedIllustId = it.id }
        } else if (illust != null && dwell < SKIP_DWELL_MS) {
            skipStreak++
        } else {
            skipStreak = 0
        }
        updateMode(illust, dwell, bookmarked)
    }

    private fun updateMode(
        illust: Illust?,
        dwellMs: Long,
        bookmarked: Boolean,
    ) {
        // スキップが続く／速く流しているほど探索モードへ。
        val restless = skipStreak >= EXPLORE_SKIP_STREAK || swipeSpeedEma >= EXPLORE_SWIPE_SPEED
        // 長く見て BM までするなら濃い嗜好モード。
        val engaged = bookmarked || dwellEmaMs >= HEAVY_DWELL_MS
        explorationMode = restless && !engaged
        heavyPreferenceMode = engaged && !explorationMode
    }

    fun recordBookmark(illust: Illust) {
        skipStreak = 0
        lastBookmarkedIllustId = illust.id
        recordShown(illust)
        heavyPreferenceMode = true
        explorationMode = false
    }

    private fun addRecentTag(tag: String) {
        recentTags.addLast(tag.lowercase())
        while (recentTags.size > RECENT_TAG_WINDOW) recentTags.removeFirst()
    }

    private fun addRecentArtist(artistId: Long) {
        recentArtists.addLast(artistId)
        while (recentArtists.size > RECENT_ARTIST_WINDOW) recentArtists.removeFirst()
    }

    companion object {
        const val RECENT_TAG_WINDOW = 10
        const val RECENT_ARTIST_WINDOW = 5

        /** これ未満の滞留はスキップ扱い。 */
        const val SKIP_DWELL_MS = 1_200L

        /** スキップ連続がこれを超えると探索モード。 */
        const val EXPLORE_SKIP_STREAK = 3
        const val EXPLORE_SWIPE_SPEED = 0.8

        /** 滞留 EMA がこれを超えると濃い嗜好モード。 */
        const val HEAVY_DWELL_MS = 8_000.0
    }
}
