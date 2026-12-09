package com.yunfie.illustia

import com.yunfie.illustia.feed.FeedProfile
import com.yunfie.illustia.feed.FeedSessionState
import com.yunfie.illustia.feed.FeedTasteSignals
import com.yunfie.illustia.feed.decayed
import com.yunfie.illustia.feed.observe
import com.yunfie.illustia.feed.timeBucketIndex
import com.yunfie.illustia.models.Illust
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedTasteProfileTest {
    private fun illust(
        id: Long,
        artistId: Long = id,
        tags: List<String> = emptyList(),
        bookmarks: Int = 0,
        r18: Boolean = false,
        createDate: String = "",
    ) = Illust(
        id = id,
        title = "t$id",
        type = "illust",
        caption = "",
        createDate = createDate,
        artistId = artistId,
        artistName = "a$artistId",
        artistAvatarUrl = null,
        squareImageUrl = "",
        mediumImageUrl = "https://example.com/$id.jpg",
        imageUrl = "https://example.com/$id.jpg",
        originalImageUrl = null,
        tags = tags,
        pageCount = 1,
        isBookmarked = false,
        totalBookmarks = bookmarks,
        xRestrict = if (r18) 1 else 0,
    )

    @Test
    fun `bookmarked work raises its tag affinity`() {
        val now = 1_000_000_000_000L
        val profile = FeedProfile.empty(now).observe(illust(1, tags = listOf("fantasy")), now, 0, bookmarked = true, skipped = false)
        assertTrue((profile.tagAffinity["fantasy"] ?: 0.0) > 0.0)
    }

    @Test
    fun `skipped work lowers its tag affinity`() {
        val now = 1_000_000_000_000L
        val profile = FeedProfile.empty(now).observe(illust(1, tags = listOf("mecha")), now, 300, bookmarked = false, skipped = true)
        assertTrue((profile.tagAffinity["mecha"] ?: 0.0) < 0.0)
    }

    @Test
    fun `profile decays over time`() {
        val start = 1_000_000_000_000L
        val profile = FeedProfile.empty(start).observe(illust(1, tags = listOf("anime")), start, 0, bookmarked = true, skipped = false)
        val before = profile.tagAffinity["anime"] ?: 0.0
        val later = profile.decayed(start + 60L * 86_400_000L)
        val after = later.tagAffinity["anime"] ?: 0.0
        assertTrue(after < before)
    }

    @Test
    fun `repeated short dwells enter exploration mode`() {
        val session = FeedSessionState()
        repeat(FeedSessionState.EXPLORE_SKIP_STREAK) {
            session.recordView(illust(it.toLong(), tags = listOf("x")), dwellMs = 200, swipeSpeed = 1.2, bookmarked = false)
        }
        assertTrue(session.explorationMode)
        assertEquals(FeedSessionState.EXPLORE_SKIP_STREAK, session.skipStreak)
    }

    @Test
    fun `long dwell then bookmark enters heavy preference mode`() {
        val session = FeedSessionState()
        repeat(3) {
            session.recordView(illust(it.toLong(), tags = listOf("x")), dwellMs = 20_000, swipeSpeed = 0.0, bookmarked = false)
        }
        session.recordBookmark(illust(99, tags = listOf("x")))
        assertTrue(session.heavyPreferenceMode)
        assertEquals(0, session.skipStreak)
        assertEquals(99L, session.lastBookmarkedIllustId)
    }

    @Test
    fun `recent tag distribution tracks shown works`() {
        val session = FeedSessionState()
        session.recordShown(illust(1, tags = listOf("landscape")))
        session.recordShown(illust(2, tags = listOf("landscape")))
        assertTrue(session.recentTagShare("landscape") > 0.5)
    }

    @Test
    fun `ranker prefers works matching long-term taste`() {
        val now = 1_000_000_000_000L
        val profile =
            FeedProfile
                .empty(now)
                .observe(illust(10, tags = listOf("anime")), now, 0, bookmarked = true, skipped = false)
        val signals = FeedTasteSignals(profile, FeedSessionState(), timeBucket = timeBucketIndex(now))
        val context = ShortsFeedContext(emptySet(), emptySet(), emptySet(), emptySet(), tasteSignals = signals)
        val pool = listOf(illust(1, tags = listOf("other")), illust(2, tags = listOf("anime")))
        val ranked = buildShortsFeed(pool, context, Random(1))
        assertEquals(2L, ranked.first().id)
    }
}
