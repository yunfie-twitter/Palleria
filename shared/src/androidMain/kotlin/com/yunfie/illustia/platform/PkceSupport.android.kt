package com.yunfie.illustia.platform

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

private val base64UrlEncoder = Base64.getUrlEncoder().withoutPadding()

actual fun randomUrlSafeString(byteCount: Int): String {
    val bytes = ByteArray(byteCount)
    SecureRandom().nextBytes(bytes)
    return base64UrlEncoder.encodeToString(bytes)
}

actual fun String.sha256Base64Url(): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(encodeToByteArray())
    return base64UrlEncoder.encodeToString(digest)
}

actual fun String.sha256Hex(): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(encodeToByteArray())
        .joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
