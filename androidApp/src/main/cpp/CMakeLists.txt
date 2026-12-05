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
#   - libjxl built for Android (see https://github.com/libjxl/libjxl) exposing:
#       include/jxl/decode.h  and  libs/<abi>/libjxl.so (+ libjxl_threads.so)
#   - Set JXL_ROOT to that install prefix (contains include/ and libs/).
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

add_library(jxl_jni SHARED jxl_jni.cpp)

target_include_directories(jxl_jni PRIVATE "${JXL_ROOT}/include")

target_link_libraries(jxl_jni
    "${JXL_ROOT}/libs/${ANDROID_ABI}/libjxl.so"
    "${JXL_ROOT}/libs/${ANDROID_ABI}/libjxl_threads.so"
    jnigraphics
    log
    android)
