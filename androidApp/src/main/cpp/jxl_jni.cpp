// JNI bridge between JxlNative.kt and libjxl.
//
// Kotlin: object JxlNative { private external fun nDecode(data: ByteArray, targetWidth: Int, targetHeight: Int): Bitmap? }
// JNI name for an instance method on a Kotlin `object` (singleton receiver):
//   Java_com_yunfie_illustia_data_JxlNative_nDecode
//
// The decoder decodes the full image to RGBA (uint8), then lets Android copy it into an
// ARGB_8888 Bitmap. targetWidth/targetHeight are accepted for future downscaling but the
// current implementation decodes at native resolution.

#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <cstdint>
#include <vector>

#include "jxl/decode.h"

#define LOG_TAG "jxl_jni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

jobject decode_to_bitmap(JNIEnv* env, const uint8_t* data, jsize len) {
    JxlDecoder* dec = JxlDecoderCreate(nullptr);
    if (dec == nullptr) {
        LOGE("JxlDecoderCreate failed");
        return nullptr;
    }

    jobject bitmap = nullptr;
    std::vector<uint8_t> pixels;

    const int events = JXL_DEC_BASIC_INFO | JXL_DEC_FULL_IMAGE;
    if (JxlDecoderSubscribeEvents(dec, events) != JXL_DEC_SUCCESS) {
        LOGE("JxlDecoderSubscribeEvents failed");
        JxlDecoderDestroy(dec);
        return nullptr;
    }

    if (JxlDecoderSetInput(dec, data, static_cast<size_t>(len)) != JXL_DEC_SUCCESS) {
        LOGE("JxlDecoderSetInput failed");
        JxlDecoderDestroy(dec);
        return nullptr;
    }
    JxlDecoderCloseInput(dec);

    JxlBasicInfo info{};
    bool have_info = false;
    bool have_pixels = false;

    for (;;) {
        const JxlDecoderStatus status = JxlDecoderProcessInput(dec);
        if (status == JXL_DEC_ERROR) {
            LOGE("JxlDecoderProcessInput: error");
            break;
        } else if (status == JXL_DEC_NEED_MORE_INPUT) {
            LOGE("JxlDecoderProcessInput: truncated input");
            break;
        } else if (status == JXL_DEC_BASIC_INFO) {
            if (JxlDecoderGetBasicInfo(dec, &info) != JXL_DEC_SUCCESS) {
                LOGE("JxlDecoderGetBasicInfo failed");
                break;
            }
            have_info = true;
        } else if (status == JXL_DEC_NEED_IMAGE_OUT_BUFFER) {
            if (!have_info) break;
            JxlPixelFormat format{4, JXL_TYPE_UINT8, JXL_NATIVE_ENDIAN, 0};
            size_t size = 0;
            if (JxlDecoderImageOutBufferSize(dec, &format, &size) != JXL_DEC_SUCCESS || size == 0) {
                LOGE("JxlDecoderImageOutBufferSize failed");
                break;
            }
            pixels.resize(size);
            if (JxlDecoderSetImageOutBuffer(dec, &format, pixels.data(), size) != JXL_DEC_SUCCESS) {
                LOGE("JxlDecoderSetImageOutBuffer failed");
                break;
            }
        } else if (status == JXL_DEC_FULL_IMAGE) {
            uint32_t w = info.xsize;
            uint32_t h = info.ysize;
            if (w == 0 || h == 0) break;

            jclass bitmap_class = env->FindClass("android/graphics/Bitmap");
            jmethodID create = env->GetStaticMethodID(
                bitmap_class, "createBitmap",
                "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
            jclass config_class = env->FindClass("android/graphics/Bitmap$Config");
            jfieldID argb8888 = env->GetStaticFieldID(
                config_class, "ARGB_8888", "Landroid/graphics/Bitmap$Config;");
            jobject config = env->GetStaticObjectField(config_class, argb8888);
            bitmap = env->CallStaticObjectMethod(bitmap_class, create,
                                                 static_cast<jint>(w), static_cast<jint>(h), config);
            if (env->ExceptionCheck() || bitmap == nullptr) {
                env->ExceptionClear();
                break;
            }

            AndroidBitmapInfo info_out{};
            if (AndroidBitmap_getInfo(env, bitmap, &info_out) != ANDROID_BITMAP_RESULT_SUCCESS) break;
            void* locked = nullptr;
            if (AndroidBitmap_lockPixels(env, bitmap, &locked) != ANDROID_BITMAP_RESULT_SUCCESS) break;

            // libjxl writes RGBA; Android expects ARGB_8888 in native byte order (BGRA on LE).
            const uint8_t* src = pixels.data();
            const size_t row_pixels = static_cast<size_t>(w) * 4;
            for (uint32_t y = 0; y < h; y++) {
                uint8_t* dst = static_cast<uint8_t*>(locked) + static_cast<size_t>(y) * info_out.stride;
                const uint8_t* s = src + y * row_pixels;
                for (uint32_t x = 0; x < w; x++) {
                    dst[x * 4 + 0] = s[x * 4 + 2];  // B
                    dst[x * 4 + 1] = s[x * 4 + 1];  // G
                    dst[x * 4 + 2] = s[x * 4 + 0];  // R
                    dst[x * 4 + 3] = s[x * 4 + 3];  // A
                }
            }
            AndroidBitmap_unlockPixels(env, bitmap);
            have_pixels = true;
            break;  // single frame
        } else if (status == JXL_DEC_SUCCESS) {
            break;
        }
    }

    JxlDecoderDestroy(dec);
    if (!have_pixels && bitmap != nullptr) {
        env->DeleteLocalRef(bitmap);
        return nullptr;
    }
    return bitmap;
}

}  // namespace

extern "C" JNIEXPORT jobject JNICALL
Java_com_yunfie_illustia_data_JxlNative_nDecode(
    JNIEnv* env,
    jobject /* this */,
    jbyteArray data,
    jint /* targetWidth */,
    jint /* targetHeight */) {
    if (data == nullptr) return nullptr;
    const jsize len = env->GetArrayLength(data);
    if (len <= 0) return nullptr;

    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (bytes == nullptr) return nullptr;
    jobject bitmap = decode_to_bitmap(env, reinterpret_cast<const uint8_t*>(bytes), len);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return bitmap;
}
