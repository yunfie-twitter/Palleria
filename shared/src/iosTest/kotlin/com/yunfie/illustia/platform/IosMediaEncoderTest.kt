@file:OptIn(ExperimentalForeignApi::class)

package com.yunfie.illustia.platform

import com.yunfie.illustia.models.pixiv.UgoiraPlaybackFrame
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFURLCreateWithFileSystemPath
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFURLPOSIXPathStyle
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.dataWithContentsOfFile
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageDestinationFinalize
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IosMediaEncoderTest {
    @Test
    fun `encodes animated gif from png frames`() {
        val directory = NSTemporaryDirectory()
        val first = "${directory}ios-media-gif-a.png"
        val second = "${directory}ios-media-gif-b.png"
        val output = "${directory}ios-media-gif.gif"
        writePng(first, 0xFFFF0000.toInt())
        writePng(second, 0xFF00FF00.toInt())
        try {
            IosMediaEncoder.encodeGif(
                listOf(UgoiraPlaybackFrame(first, 100), UgoiraPlaybackFrame(second, 100)),
                output,
            )
            val data = NSData.dataWithContentsOfFile(output)
            assertNotNull(data, "GIF was not written")
            assertTrue(data.length.toInt() > 6, "GIF should contain data")
            val header = readAscii(data, 6)
            assertTrue(
                header == "GIF89a" || header == "GIF87a",
                "Unexpected GIF header: '$header' (length=${data.length})",
            )
        } finally {
            delete(first)
            delete(second)
            delete(output)
        }
    }

    @Test
    fun `encodes mp4 from png frames`() {
        val directory = NSTemporaryDirectory()
        val frame = "${directory}ios-media-mp4-frame.png"
        val output = "${directory}ios-media-mp4.mp4"
        writePng(frame, 0xFF3366CC.toInt(), size = 32)
        try {
            IosMediaEncoder.encodeMp4(
                listOf(UgoiraPlaybackFrame(frame, 120), UgoiraPlaybackFrame(frame, 120)),
                output,
            )
            val data = NSData.dataWithContentsOfFile(output)
            assertNotNull(data, "MP4 was not written")
            assertTrue(data.length.toInt() > 1_000, "MP4 should contain encoded video")
        } finally {
            delete(frame)
            delete(output)
        }
    }

    private fun writePng(
        path: String,
        argb: Int,
        size: Int = 4,
    ) {
        val pixels = IntArray(size * size) { argb }
        val url = createCfUrl(path)
        val type = createCfString("public.png")
        val colorSpace = CGColorSpaceCreateDeviceRGB()
        try {
            pixels.usePinned { pinned ->
                val context =
                    CGBitmapContextCreate(
                        pinned.addressOf(0),
                        size.toULong(),
                        size.toULong(),
                        8uL,
                        (size * 4).toULong(),
                        colorSpace,
                        CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little,
                    ) ?: error("Cannot create bitmap context")
                try {
                    val image = CGBitmapContextCreateImage(context) ?: error("Cannot create image")
                    try {
                        val destination =
                            CGImageDestinationCreateWithURL(url, type, 1uL, null)
                                ?: error("Cannot create PNG destination")
                        CGImageDestinationAddImage(destination, image, null)
                        check(CGImageDestinationFinalize(destination)) { "Cannot finalize PNG" }
                        CFRelease(destination)
                    } finally {
                        CGImageRelease(image)
                    }
                } finally {
                    CGContextRelease(context)
                }
            }
        } finally {
            releaseCf(url)
            releaseCf(type)
            CGColorSpaceRelease(colorSpace)
        }
    }

    private fun readAscii(
        data: NSData,
        count: Int,
    ): String {
        val pointer = data.bytes?.reinterpret<ByteVar>() ?: return ""
        return (0 until count).joinToString("") { pointer[it].toInt().toChar().toString() }
    }

    private fun createCfString(value: String): CFStringRef? = CFStringCreateWithCString(null, value, kCFStringEncodingUTF8)

    private fun createCfUrl(path: String): CFURLRef? {
        val string = createCfString(path) ?: return null
        try {
            return CFURLCreateWithFileSystemPath(null, string, kCFURLPOSIXPathStyle, false)
        } finally {
            releaseCf(string)
        }
    }

    private fun releaseCf(value: CFTypeRef?) {
        value?.let { CFRelease(it) }
    }

    private fun delete(path: String) {
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    }
}
