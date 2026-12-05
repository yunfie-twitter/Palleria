# Prebuilt JNI libraries

Drop the libjxl bridge here, one directory per ABI that the app ships:

```
jniLibs/
  arm64-v8a/libjxl_jni.so
  armeabi-v7a/libjxl_jni.so
  x86_64/libjxl_jni.so
```

`libjxl_jni.so` is built from `androidApp/src/main/cpp/` and links libjxl **statically**,
so a single self-contained library per ABI is all that is needed. The JNI symbol is
`Java_com_yunfie_illustia_data_JxlNative_nDecode`.

The canonical way to produce these files is the GitHub Actions workflow
[`build-jxl-native.yml`](../../../../.github/workflows/build-jxl-native.yml): it cross-compiles
libjxl with the Android NDK for `arm64-v8a`, `armeabi-v7a`, and `x86_64`, builds the bridge,
and opens a PR that places the results here. Trigger it from the Actions tab
(`Run workflow`).

Manual build: see the header of `../cpp/CMakeLists.txt` for the exact CMake commands.

If these libraries are absent, `JxlNative.isAvailable` is false, the Coil JXL decoder is not
registered, and the app keeps working against non-JXL responses. The image proxy returns JXL
for every image, so JXL decoding requires these `.so` files to be present.
