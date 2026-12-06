package com.yunfie.illustia

import com.yunfie.illustia.models.Illust
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShortsFeedRankingTest {
    private fun illust(
        id: Long,
        artistId: Long = id,
        tags: List<String> = emptyList(),
        bookmarks: Int = 0,
    ) = Illust(
        id = id,
        title = "t$id",
        type = "illust",
        caption = "",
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
    )

    private fun context(
        favoriteTags: Set<String> = emptySet(),
        likedArtists: Set<Long> = emptySet(),
        seen: Set<Long> = emptySet(),
        history: Set<Long> = emptySet(),
        maxPerArtist: Int = 3,
        diversityWindow: Int = 5,
    ) = ShortsFeedContext(favoriteTags, likedArtists, seen, history, maxPerArtist, diversityWindow)

    @Test
    fun `favorite tag ranks above plain candidate`() {
        val pool = listOf(illust(1, tags = listOf("other")), illust(2, tags = listOf("anime")))
        val ranked = buildShortsFeed(pool, context(favoriteTags = setOf("anime")), Random(1))
        assertEquals(2L, ranked.first().id)
    }

    @Test
    fun `liked artist ranks above plain candidate`() {
        val pool = listOf(illust(1, artistId = 100), illust(2, artistId = 200))
        val ranked = buildShortsFeed(pool, context(likedArtists = setOf(200)), Random(1))
        assertEquals(2L, ranked.first().id)
    }

    @Test
    fun `already seen ranks below unseen when otherwise equal`() {
        val pool = listOf(illust(1), illust(2))
        val ranked = buildShortsFeed(pool, context(seen = setOf(1)), Random(1))
        assertEquals(2L, ranked.first().id)
    }

    @Test
    fun `history reappears above seen-only candidate`() {
        val pool = listOf(illust(1), illust(2))
        val ranked = buildShortsFeed(pool, context(seen = setOf(1, 2), history = setOf(1)), Random(1))
        assertEquals(1L, ranked.first().id)
    }

    @Test
    fun `no duplicate ids`() {
        val pool = listOf(illust(1), illust(1), illust(2), illust(2))
        val ranked = buildShortsFeed(pool, context(), Random(3))
        assertEquals(listOf(1L, 2L).sorted(), ranked.map { it.id }.sorted())
    }

    @Test
    fun `same artist is spread out by the diversity window`() {
        // 作家 1 の 5 作品だけが並ぶより、別作家が間に挟まる方が望ましい。
        val pool =
            listOf(
                illust(1, artistId = 9, bookmarks = 500),
                illust(2, artistId = 9, bookmarks = 480),
                illust(3, artistId = 9, bookmarks = 460),
                illust(4, artistId = 8),
            )
        val ranked = buildShortsFeed(pool, context(diversityWindow = 3), Random(7))
        // 上位 3 件すべてが同じ作家にならない。
        assertTrue(
            ranked
                .take(3)
                .map { it.artistId }
                .distinct()
                .size > 1,
        )
    }

    @Test
    fun `artist cap is relaxed when every candidate exceeds it`() {
        val pool = (1L..5L).map { illust(it, artistId = 9) }
        val ranked = buildShortsFeed(pool, context(maxPerArtist = 2), Random(1))
        assertEquals(5, ranked.size)
    }

    @Test
    fun `popularity breaks ties toward the more popular work`() {
        val pool = listOf(illust(1, bookmarks = 10), illust(2, bookmarks = 9000))
        val ranked = buildShortsFeed(pool, context(), Random(1))
        assertEquals(2L, ranked.first().id)
    }

    @Test
    fun `empty pool yields empty feed`() {
        assertTrue(buildShortsFeed(emptyList(), context()).isEmpty())
    }

    @Test
    fun `additions matching the tail artists are pushed later`() {
        val existing = listOf(illust(100, artistId = 5))
        val additions = listOf(illust(1, artistId = 5), illust(2, artistId = 6))
        val ranked = rankShortsFeedAdditions(additions, existing, context())
        assertEquals(2L, ranked.first().id)
    }
}
