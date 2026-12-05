package com.yunfie.illustia.ui.components

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.yunfie.illustia.data.JxlNative

/**
 * Coil 用の JPEG XL デコーダ。
 *
 * Palleria の画像プロキシは画像をすべて `image/jxl` で返すため、Coil の標準デコーダでは
 * 描画できない。libjxl をラップした [JxlNative] で ARGB_8888 にデコードして返す。
 *
 * libjxl_jni が使えない（[JxlNative.isAvailable] が false）場合は生成されず、Coil は
 * 次のデコーダへフォールバックする。
 */
class JxlBitmapDecoder private constructor(
    private val source: ImageSource,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        val bytes = source.source().use { it.readByteArray() }
        // targetWidth/targetHeight は将来の縮小デコード用。現状は原寸でデコードする。
        val bitmap =
            JxlNative.decode(bytes, 0, 0)
                ?: error("libjxl_jni could not decode the JPEG XL stream")
        return DecodeResult(bitmap.asImage(), isSampled = false)
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            val isJxl = result.mimeType == MIME_JXL || result.source.hasJxlSignature()
            return if (JxlNative.isAvailable && isJxl) JxlBitmapDecoder(result.source) else null
        }
    }

    companion object {
        const val MIME_JXL = "image/jxl"
        private val JXL_SIGNATURE =
            byteArrayOf(0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, 0x87.toByte(), 0x0A)

        /**
         * 先頭 12 バイトが JXL シグネチャ (`\0\0\0\x0CJXL \r\n\x87\n`) かを判定する。
         * `SourceFetchResult.mimeType` が空でも判定できるようにする。
         */
        private fun ImageSource.hasJxlSignature(): Boolean {
            val head = runCatching { source().peek().readByteArray(JXL_SIGNATURE.size.toLong()) }.getOrNull()
            if (head == null || head.size < JXL_SIGNATURE.size) return false
            return JXL_SIGNATURE.indices.all { head[it] == JXL_SIGNATURE[it] }
        }
    }
}
