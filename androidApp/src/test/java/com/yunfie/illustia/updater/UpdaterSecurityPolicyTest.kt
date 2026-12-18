package com.yunfie.illustia.updater

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.security.MessageDigest

/**
 * H3: チェックサム検証は fail-closed でなければならない。
 * 期待値が null/空白なら「検証不能」として拒否する（従来は true で通過させていた）。
 * H4: ダウンロード URL は https かつ許可ホストのみ受け付ける。
 */
class UpdaterSecurityPolicyTest :
    StringSpec({
        fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun tempFileWith(bytes: ByteArray): File =
            File.createTempFile("updater-test", ".apk").apply {
                writeBytes(bytes)
                deleteOnExit()
            }

        "checksum verification rejects a null expected value (fail-closed)" {
            val file = tempFileWith("hello".toByteArray())
            AppUpdaterRepository.verifyFileChecksumStrict(file, null) shouldBe false
        }

        "checksum verification rejects a blank expected value (fail-closed)" {
            val file = tempFileWith("hello".toByteArray())
            AppUpdaterRepository.verifyFileChecksumStrict(file, "   ") shouldBe false
        }

        "checksum verification accepts a matching digest" {
            val bytes = "hello-palleria".toByteArray()
            val file = tempFileWith(bytes)
            AppUpdaterRepository.verifyFileChecksumStrict(file, sha256(bytes)) shouldBe true
        }

        "checksum verification rejects a mismatched digest" {
            val file = tempFileWith("hello-palleria".toByteArray())
            AppUpdaterRepository.verifyFileChecksumStrict(file, sha256("something-else".toByteArray())) shouldBe false
        }

        "checksum verification rejects a missing file" {
            val missing = File("definitely-does-not-exist-${System.nanoTime()}.apk")
            AppUpdaterRepository.verifyFileChecksumStrict(missing, sha256("x".toByteArray())) shouldBe false
        }

        "https download URLs on the allow-list are accepted" {
            AppUpdaterRepository.requireHttpsUrl("https://github.com/yunfie/palleria/releases/download/v1/app.apk")
            AppUpdaterRepository.requireHttpsUrl("https://objects.githubusercontent.com/foo/bar.apk")
        }

        "cleartext http download URLs are rejected" {
            shouldThrow<IllegalArgumentException> {
                AppUpdaterRepository.requireHttpsUrl("http://github.com/x.apk")
            }
        }

        "non-allow-listed hosts are rejected" {
            shouldThrow<IllegalArgumentException> {
                AppUpdaterRepository.requireHttpsUrl("https://evil.example.com/x.apk")
            }
        }

        "blank urls are rejected" {
            shouldThrow<IllegalArgumentException> {
                AppUpdaterRepository.requireHttpsUrl("")
            }
        }
    })
