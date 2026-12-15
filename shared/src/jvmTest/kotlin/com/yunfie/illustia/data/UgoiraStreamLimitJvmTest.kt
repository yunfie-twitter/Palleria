package com.yunfie.illustia.data

import com.yunfie.illustia.models.StoredAccount
import com.yunfie.illustia.platform.JvmFileSystem
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.JvmSettingsStore
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UgoiraStreamLimitJvmTest {
    private val fs = JvmFileSystem()

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun jvmUgoiraArchiveRejectsMissingRequiredFrames() {
        val tempDir = Files.createTempDirectory("ugoira-missing").toFile()
        try {
            val archiveFile = tempDir.resolve("test.zip")
            archiveFile.writeBytes(buildZip(listOf("000000.jpg" to byteArrayOf(1, 2, 3))))
            val staging = tempDir.resolve("staging")
            assertFailsWith<PixivApiException> {
                JvmUgoiraArchive(fs).extract(
                    archivePath = archiveFile.absolutePath,
                    stagingDir = staging.absolutePath,
                    requiredFiles = setOf("000000.jpg", "000001.jpg"),
                )
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun jvmUgoiraArchiveRejectsWindowsColonDrivePath() {
        val tempDir = Files.createTempDirectory("ugoira-colon").toFile()
        try {
            val archiveFile = tempDir.resolve("test.zip")
            archiveFile.writeBytes(buildZip(listOf("C:evil.jpg" to byteArrayOf(1, 2, 3))))
            val staging = tempDir.resolve("staging")
            assertFailsWith<PixivApiException> {
                JvmUgoiraArchive(fs).extract(
                    archivePath = archiveFile.absolutePath,
                    stagingDir = staging.absolutePath,
                    requiredFiles = setOf("000000.jpg"),
                )
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun jvmUgoiraArchiveRejectsEntryInflatingBeyondSingleFrameLimit() {
        val tempDir = Files.createTempDirectory("ugoira-bomb").toFile()
        try {
            val oversizedSingleFrame = ByteArray(33 * 1024 * 1024)
            val archiveFile = tempDir.resolve("bomb.zip")
            archiveFile.writeBytes(buildZip(listOf("000000.jpg" to oversizedSingleFrame)))
            val staging = tempDir.resolve("staging")
            assertFailsWith<PixivApiException> {
                JvmUgoiraArchive(fs).extract(
                    archivePath = archiveFile.absolutePath,
                    stagingDir = staging.absolutePath,
                    requiredFiles = setOf("000000.jpg"),
                )
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun jvmSettingsStoreScrubsAccountTokensAndDiscordTokenOnClearSensitive() =
        runTest {
            val tempDir = Files.createTempDirectory("jvm-settings-sec").toFile()
            try {
                val store = JvmSettingsStore(fs, tempDir.resolve("cache").absolutePath, tempDir)
                store.writeSettings(
                    AppSettings(
                        refreshToken = "primary-refresh",
                        discordToken = "discord-secret",
                        accounts =
                            listOf(
                                StoredAccount(
                                    account = "acc1",
                                    name = "User 1",
                                    profileImageUrl = null,
                                    refreshToken = "acc1-secret",
                                    userId = 100L,
                                ),
                            ),
                    ),
                )
                store.clearSensitive()
                val after = store.readSettings()
                assertEquals("", after.refreshToken)
                assertEquals("", after.discordToken)
                assertTrue(after.accounts.isEmpty())
            } finally {
                tempDir.deleteRecursively()
            }
        }
}
