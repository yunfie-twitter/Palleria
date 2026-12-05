# Prebuilt JNI libraries

Drop the libjxl bridge here, one directory per ABI that the app ships:

```
jniLibs/
  arm64-v8a/libjxl_jni.so
  armeabi-v7a/libjxl_jni.so
  x86_64/libjxl_jni.so
```

`libjxl_jni.so` is built from `androidApp/src/main/cpp/` (see the CMakeLists.txt header
for the exact commands). The JNI symbol is
`Java_com_yunfie_illustia_data_JxlNative_nDecode`.

If this library is absent, `JxlNative.isAvailable` is false, the Coil JXL decoder is not
registered, and the app keeps working against non-JXL responses. The image proxy returns
JXL for every image, so JXL decoding requires these `.so` files to be present.
