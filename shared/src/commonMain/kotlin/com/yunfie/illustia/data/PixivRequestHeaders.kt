package com.yunfie.illustia.data

import com.yunfie.illustia.models.PixivSession

/**
 * Pixiv API 呼び出しに付与する認証ヘッダ。
 * デバイス情報や署名 (X-Client-*) は [PixivRequestSigner] が付ける。
 *
 * 未ログイン（匿名セッション）ではトークンが空なので Authorization を付けない。
 * [PixivRequestSigner] はこのヘッダの有無で Accept/Referer を切り替える。
 */
fun pixivApiHeaders(session: PixivSession): Map<String, String> =
    if (session.accessToken.isBlank()) {
        emptyMap()
    } else {
        mapOf("Authorization" to "Bearer ${session.accessToken}")
    }
