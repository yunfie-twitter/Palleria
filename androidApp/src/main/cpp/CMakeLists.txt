# libjxl_jni — JPEG XL decoder bridge for Palleria
#
# The Palleria image proxy (https://proxy.yunfie.date/pixiv/) returns every image as
# image/jxl. Android's BitmapFactory/ImageDecoder cannot decode JXL, so the app bundles
# a small JNI shim around libjxl and decodes into an ARGB_8888 Bitmap.
#
# This CMake project is NOT built by the normal Gradle build (no NDK requirement for
# contributors). Build the shared library once per ABI and drop the output into
#   androidApp/src/main/jniLibs/<abi>/libjxl_jni.so
#
# Prerequisites:
#   - libjxl built for Android as STATIC libraries (see https://github.com/libjxl/libjxl):
#       include/jxl/decode.h  and  libs/<abi>/libjxl.a (+ libjxl_threads.a)
#   - Set JXL_ROOT to a prefix with include/ and libs/<abi>/.
#
# The bridge links libjxl statically so a single self-contained libjxl_jni.so ships in
# the APK (no separate libjxl.so / SONAME juggling at runtime).
#
# Example build (arm64-v8a):
#   cmake -B build/arm64 \
#     -DCMAKE_TOOLCHAIN_FILE=$ANDROID_NDK/build/cmake/android.toolchain.cmake \
#     -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-24 \
#     -DJXL_ROOT=$PWD/third_party/libjxl-android
#   cmake --build build/arm64
#   cp build/arm64/libjxl_jni.so src/main/jniLibs/arm64-v8a/
#
# Repeat for armeabi-v7a and x86_64.

cmake_minimum_required(VERSION 3.22.1)
project(jxl_jni CXX)

set(JXL_ROOT "" CACHE PATH "Install prefix of the Android build of libjxl")

if(NOT EXISTS "${JXL_ROOT}/include/jxl/decode.h")
    message(FATAL_ERROR "JXL_ROOT is not set or missing include/jxl/decode.h (got '${JXL_ROOT}')")
endif()

# libjxl は静的リンクして libjxl_jni.so を自己完結させる。
# これにより APK には libjxl_jni.so 1 つを置くだけで済み、
# 共有 libjxl の SONAME 名を同梱する問題を避けられる。
set(JXL_LIB_DIR "${JXL_ROOT}/libs/${ANDROID_ABI}")
file(GLOB JXL_STATIC_LIBS "${JXL_LIB_DIR}/*.a")
if(NOT JXL_STATIC_LIBS)
    message(FATAL_ERROR "libjxl static archives (*.a) not found under ${JXL_LIB_DIR}")
endif()

add_library(jxl_jni SHARED jxl_jni.cpp)

target_include_directories(jxl_jni PRIVATE "${JXL_ROOT}/include")

# libjxl とその同梱依存 (brotli, highway など) の静的アーカイブをまとめてリンクする。
# 静的リンクでは解決順序が問題になるため --start-group で囲む。
target_link_libraries(jxl_jni
    -Wl,--start-group
    ${JXL_STATIC_LIBS}
    -Wl,--end-group
    jnigraphics
    log
    android
    z
    m)

# 静的 libjxl のシンボルを libjxl_jni.so の外向きシンボルに出さない。
target_link_options(jxl_jni PRIVATE
    -Wl,--exclude-libs,ALL
    -Wl,--gc-sections)
