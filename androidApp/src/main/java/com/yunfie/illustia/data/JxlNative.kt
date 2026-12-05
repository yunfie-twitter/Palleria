package com.yunfie.illustia.data

import android.graphics.Bitmap

/**
 * JPEG XL (JXL) のネイティブデコーダ境界。
 *
 * Palleria の画像プロキシ (`https://proxy.yunfie.date/pixiv/`) はすべての画像を
 * JXL で返すため、Android の `BitmapFactory` / `ImageDecoder` ではデコードできない。
 * ここでは libjxl をラップした `libjxl_jni.so` を JNI 経由で呼ぶ。
 *
 * `.so` は `androidApp/src/main/jniLibs/<abi>/libjxl_jni.so` に配置する前提で、
 * ライブラリが読み込めない環境（未同梱ビルド・非対応 ABI）では [isAvailable] が false になり、
 * 呼び出し側は JXL を避けて従来の WebP 経路へフォールバックする。
 */
object JxlNative {
    private const val LIBRARY_NAME = "jxl_jni"

    /** libjxl_jni が読み込めたかどうか。初回アクセス時に一度だけ判定する。 */
    val isAvailable: Boolean by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        runCatching { System.loadLibrary(LIBRARY_NAME) }.isSuccess
    }

    /**
     * JXL バイト列を ARGB_8888 の [Bitmap] にデコードする。
     *
     * 失敗時は null を返す（呼び出し側はエラーではなくフォールバックとして扱う）。
     * [targetWidth] / [targetHeight] が 0 以下なら原寸でデコードする。
     */
    fun decode(
        data: ByteArray,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap? {
        if (!isAvailable) return null
        return runCatching { nDecode(data, targetWidth, targetHeight) }.getOrNull()
    }

    private external fun nDecode(
        data: ByteArray,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap?
}
