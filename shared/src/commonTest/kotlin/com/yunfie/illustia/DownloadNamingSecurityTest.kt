package com.yunfie.illustia

import com.yunfie.illustia.models.Illust
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DownloadNamingSecurityTest {
    private val sampleIllust =
        Illust(
            id = 42L,
            title = "Sample",
            type = "illust",
            caption = "",
            artistId = 7L,
            artistName = "Artist",
            artistAvatarUrl = null,
            squareImageUrl = "",
            imageUrl = "",
            originalImageUrl = null,
            tags = listOf("tag1"),
            pageCount = 1,
            isBookmarked = false,
        )

    @Test
    fun customDownloadPathStripsParentTraversalInsideFilenameExtension() {
        val path = buildCustomDownloadPath("v1.0/../../evil", sampleIllust, "{filename}")
        assertFalse(path.contains(".."), "path must not contain traversal segments: $path")
        assertFalse(path.contains('/'), "single filename template must not inject slashes: $path")
    }

    @Test
    fun withImageExtensionDoesNotExtractHostDotAcrossSlash() {
        val resolved = "cover".withImageExtension("https://x.co/a", null)
        assertFalse(resolved.contains('/'), "extension must never contain path separator: $resolved")
        assertEquals("cover", resolved)
    }

    @Test
    fun sanitizeDownloadSegmentTrimsTrailingDotExposedAfterTruncation() {
        val input = "a".repeat(79) + ".b"
        val sanitized = input.sanitizeDownloadSegment(maxLength = 80)
        assertFalse(sanitized.endsWith('.'), "Windows NTFS forbids trailing dot: $sanitized")
        assertEquals("a".repeat(79), sanitized)
    }

    @Test
    fun encodeLocalPagePathsJsonEscapesQuotesAndBackslashes() {
        val trickyPath = """C:\Users\test\"quoted"\image.jpg"""
        val encoded = encodeLocalPagePathsJson(listOf(trickyPath))
        val decoded = Json.decodeFromString(ListSerializer(String.serializer()), encoded)
        assertEquals(listOf(trickyPath), decoded)
    }
}
