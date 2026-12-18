package com.yunfie.illustia.data

import kotlin.test.Test
import kotlin.test.assertFailsWith

class UgoiraValidationSecurityTest {
    @Test
    fun rejectsUnknownNegativeEntrySize() {
        val extracted = HashSet<String>()
        assertFailsWith<PixivApiException> {
            UgoiraValidation.entry(
                count = 1,
                isDirectory = false,
                size = -1L,
                name = "000000.jpg",
                required = setOf("000000.jpg"),
                extracted = extracted,
            )
        }
    }

    @Test
    fun rejectsUnsigned32BitOverflowCompressedSize() {
        val extracted = HashSet<String>()
        assertFailsWith<PixivApiException> {
            UgoiraValidation.entry(
                count = 1,
                isDirectory = false,
                size = 1024L,
                compressedSize = 0xFFFFFFFFL,
                name = "000000.jpg",
                required = setOf("000000.jpg"),
                extracted = extracted,
            )
        }
    }

    @Test
    fun rejectsNegativeTotalBytes() {
        assertFailsWith<PixivApiException> {
            UgoiraValidation.totalBytes(-1L)
        }
    }
}
