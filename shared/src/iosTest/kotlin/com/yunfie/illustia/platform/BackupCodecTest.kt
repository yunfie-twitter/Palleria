package com.yunfie.illustia.platform

import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.settings.AppSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BackupCodecTest {
    private fun illust(id: Long) =
        Illust(
            id = id,
            title = "title-$id",
            type = "illust",
            caption = "",
            artistId = 10L + id,
            artistName = "artist-$id",
            artistAvatarUrl = null,
            squareImageUrl = "",
            mediumImageUrl = "https://example.com/$id.jpg",
            imageUrl = "https://example.com/$id.jpg",
            originalImageUrl = null,
            tags = listOf("tag-a", "tag-b"),
            pageCount = 2,
            isBookmarked = true,
            xRestrict = 1,
            illustAiType = 2,
        )

    @Test
    fun `round trip preserves every managed field`() {
        val original =
            AppSettings(
                viewHistory = listOf(illust(1L), illust(2L)),
                searchHistory = listOf("query"),
                favoriteTags = listOf("fav"),
                mutedIllusts = listOf(99L),
                mutedUsers = listOf(77L),
                mutedTags = listOf("muted"),
            )

        val restored = BackupCodec.decode(BackupCodec.encode(original, exportedAt = 0L), AppSettings())

        assertEquals(original.viewHistory.map(Illust::id), restored.viewHistory.map(Illust::id))
        assertEquals("title-1", restored.viewHistory.first().title)
        assertEquals("https://example.com/1.jpg", restored.viewHistory.first().imageUrl)
        assertEquals(listOf("tag-a", "tag-b"), restored.viewHistory.first().tags)
        assertEquals(2, restored.viewHistory.first().pageCount)
        assertEquals(true, restored.viewHistory.first().isBookmarked)
        assertEquals(1, restored.viewHistory.first().xRestrict)
        assertEquals(2, restored.viewHistory.first().illustAiType)
        assertEquals(original.searchHistory, restored.searchHistory)
        assertEquals(original.favoriteTags, restored.favoriteTags)
        assertEquals(original.mutedIllusts, restored.mutedIllusts)
        assertEquals(original.mutedUsers, restored.mutedUsers)
        assertEquals(original.mutedTags, restored.mutedTags)
    }

    @Test
    fun `encodes the Android backup envelope`() {
        val text = BackupCodec.encode(AppSettings(), exportedAt = 123L)

        assertTrue(text.contains("\"format\": \"illustia-data-backup\""), text)
        assertTrue(text.contains("\"version\": 1"), text)
        assertTrue(text.contains("\"exportedAt\": 123"), text)
    }

    @Test
    fun `reads a backup written by Android`() {
        // Shape produced by ManagedDataRepository (org.json) on Android.
        val androidBackup =
            """{"format":"illustia-data-backup","version":1,"exportedAt":5,
               "viewHistory":[{"id":42,"title":"from-android","type":"manga","artistId":7,
               "artistName":"dev","imageUrl":"https://example.com/42.png","pageCount":3,
               "isBookmarked":true,"xRestrict":0,"illustAiType":0,"tags":["x"]}],
               "searchHistory":["s"],"favoriteTags":["f"],"mutedIllusts":[1],"mutedUsers":[2],"mutedTags":["m"]}"""

        val restored = BackupCodec.decode(androidBackup, AppSettings())

        val item = restored.viewHistory.single()
        assertEquals(42L, item.id)
        assertEquals("from-android", item.title)
        assertEquals("manga", item.type)
        assertEquals(3, item.pageCount)
        assertEquals(listOf(1L), restored.mutedIllusts)
        assertEquals(listOf("m"), restored.mutedTags)
    }

    @Test
    fun `rejects a foreign format`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("""{"format":"something-else","version":1}""", AppSettings())
        }
    }

    @Test
    fun `rejects an unsupported version`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("""{"format":"illustia-data-backup","version":2}""", AppSettings())
        }
    }

    @Test
    fun `clamps to the same limits as Android`() {
        val history = (1L..60L).map(::illust)
        val backup =
            BackupCodec.encode(
                AppSettings(
                    viewHistory = history,
                    searchHistory = (1..10).map { "q$it" },
                    favoriteTags = (1..30).map { "t$it" },
                ),
                exportedAt = 0L,
            )

        val restored = BackupCodec.decode(backup, AppSettings())

        assertEquals(48, restored.viewHistory.size)
        assertEquals(6, restored.searchHistory.size)
        assertEquals(24, restored.favoriteTags.size)
    }
}
