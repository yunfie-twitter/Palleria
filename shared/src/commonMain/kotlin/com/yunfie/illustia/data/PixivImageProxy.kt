package com.yunfie.illustia.data

import androidx.compose.runtime.Immutable

@Immutable
data class PixivImageProxy(
    val name: String,
    val baseUrl: String,
)

const val PALLERIA_IMAGE_PROXY_BASE_URL = "https://proxy.yunfie.date/pixiv/"

val PixivImageProxyOptions =
    listOf(
        PixivImageProxy("Palleria", PALLERIA_IMAGE_PROXY_BASE_URL),
        PixivImageProxy("suimoe.com", "https://i.suimoe.com/"),
        PixivImageProxy("pixiv.re", "https://i.pixiv.re/"),
    )

fun proxyPixivImageUrl(
    url: String,
    proxyBaseUrl: String,
): String {
    val secureUrl = url.replaceFirst("http://", "https://")
    if (secureUrl.isBlank() || proxyBaseUrl.isBlank()) return secureUrl

    val sourcePrefix = secureUrl.pixivImagePrefixOrNull() ?: return secureUrl
    val relativePath = secureUrl.removePrefix(sourcePrefix)

    val proxy = proxyBaseUrl.trim().trimEnd('/')
    if (!proxy.startsWith("https://")) return secureUrl

    return "$proxy/$relativePath"
}

fun normalizePixivImageProxyBaseUrl(url: String): String =
    when {
        url.trim().startsWith("https://proxy.yunfie.date/pixiv") -> PALLERIA_IMAGE_PROXY_BASE_URL

        // 旧 Palleria プロキシ（media.yunfi.f5.si / image.webp?url=）を新ホストへ寄せる。
        url.trim() == "https://media.yunfi.f5.si/image.webp?url=" ||
            url.trim() == "https://media.yunfi.f5.si/image.webp?url" ||
            url.trim().startsWith("https://media.yunfi.f5.si/") -> PALLERIA_IMAGE_PROXY_BASE_URL

        else -> url.trim().replaceFirst("http://", "https://")
    }

private fun String.pixivImagePrefixOrNull(): String? =
    when {
        startsWith("https://i.pximg.net/") -> "https://i.pximg.net/"
        startsWith("https://i-f.pximg.net/") -> "https://i-f.pximg.net/"
        else -> null
    }
