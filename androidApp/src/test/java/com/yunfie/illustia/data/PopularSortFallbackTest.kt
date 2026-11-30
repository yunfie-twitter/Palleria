package com.yunfie.illustia.data

import com.yunfie.illustia.models.PixivSession
import com.yunfie.illustia.models.SearchBookmarkFilter
import com.yunfie.illustia.models.SearchDuration
import com.yunfie.illustia.models.SearchSort
import com.yunfie.illustia.models.SearchTarget
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopularSortFallbackTest {
    private val illust =
        """
        {
          "id": 1,
          "title": "t",
          "type": "illust",
          "image_urls": {
            "square_medium": "https://i.pximg.net/s.jpg",
            "medium": "https://i.pximg.net/m.jpg",
            "large": "https://i.pximg.net/l.jpg"
          },
          "caption": "",
          "user": {
            "id": 2,
            "name": "u",
            "account": "a",
            "profile_image_urls": { "medium": "https://i.pximg.net/p.jpg" }
          },
          "tags": [],
          "page_count": 1,
          "width": 10,
          "height": 10,
          "meta_single_page": { "original_image_url": "https://i.pximg.net/o.jpg" },
          "meta_pages": [],
          "total_bookmarks": 0,
          "is_bookmarked": false,
          "x_restrict": 0,
          "sanity_level": 2,
          "illust_ai_type": 1
        }
        """.trimIndent()

    private fun session() = PixivSession(accessToken = "token", refreshToken = "refresh", userId = 1L)

    @Test
    fun popularSortFallsBackToPopularPreviewWhenNonPremiumReturnsEmpty() {
        val engine =
            MockEngine { request ->
                val body =
                    if (request.url.toString().contains("popular-preview")) {
                        """{"illusts":[$illust],"next_url":null}"""
                    } else {
                        """{"illusts":[],"next_url":null}"""
                    }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        val api = PixivApiClient(createPixivKtorClient(engine))
        val page =
            runBlocking {
                api.search(
                    session = session(),
                    word = "cat",
                    sort = SearchSort.PopularDesc,
                    target = SearchTarget.PartialTags,
                    duration = SearchDuration.All,
                    bookmarkFilter = SearchBookmarkFilter.None,
                    includeR18 = true,
                )
            }
        assertEquals(1, page.items.size)
    }

    @Test
    fun searchPercentEncodesMultibyteWord() {
        var capturedQuery: String? = null
        val engine =
            MockEngine { request ->
                capturedQuery = request.url.encodedQuery
                respond("""{"illusts":[],"next_url":null}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        val api = PixivApiClient(createPixivKtorClient(engine))
        runBlocking {
            api.search(
                session = session(),
                word = "猫",
                sort = SearchSort.DateDesc,
                target = SearchTarget.PartialTags,
                duration = SearchDuration.All,
                bookmarkFilter = SearchBookmarkFilter.None,
                includeR18 = false,
            )
        }
        val query = capturedQuery ?: error("search did not issue a request")
        assertTrue("word should be UTF-8 percent-encoded: $query", query.contains("word=%E7%8C%AB"))
        assertFalse("word must not be double-encoded: $query", query.contains("%25"))
    }
}
