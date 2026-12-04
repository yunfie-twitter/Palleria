package com.yunfie.illustia.data

import java.net.URI

private const val PIXIV_API_HOST = "app-api.pixiv.net"
private const val HTTPS_PORT = 443

private fun URI.isSecureOrigin(expectedHost: String): Boolean =
    !isOpaque && scheme.equals("https", ignoreCase = true) &&
        host.equals(expectedHost, ignoreCase = true) &&
        (port == -1 || port == HTTPS_PORT) && rawUserInfo == null

/** Pixiv API の URL だけを許可する（ホスト・スキーム・ポート・userinfo を検証）。 */
actual fun trustedPixivApiUrl(url: String): String {
    val uri =
        runCatching { URI(url) }.getOrNull()
            ?: throw IllegalArgumentException("Untrusted Pixiv API URL")
    require(uri.isSecureOrigin(PIXIV_API_HOST)) { "Untrusted Pixiv API URL" }
    return url
}

actual fun Throwable.isPixivAuthExpired(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        if (current is PixivApiException) {
            when (current.statusCode) {
                401 -> {
                    return true
                }

                400 -> {
                    val message = current.apiMessage.lowercase()
                    if (message.contains("oauth") || message.contains("token") ||
                        message.contains("invalid_grant") || message.contains("invalid refresh")
                    ) {
                        return true
                    }
                }
            }
        }
        current = current.cause
    }
    return false
}

actual fun Throwable.isTransientConnectionIssue(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        if (current.message.orEmpty().contains("Connection closed before full header was received")) {
            return true
        }
        current = current.cause
    }
    return false
}
