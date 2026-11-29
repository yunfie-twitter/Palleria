@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yunfie.illustia.platform

import com.yunfie.illustia.models.pixiv.UgoiraPlaybackFrame
import com.yunfie.illustia.models.pixiv.normalizedUgoiraDelayMillis
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.AVFoundation.AVAssetWriter
import platform.AVFoundation.AVAssetWriterInput
import platform.AVFoundation.AVAssetWriterInputPixelBufferAdaptor
import platform.AVFoundation.AVAssetWriterStatusCompleted
import platform.AVFoundation.AVAssetWriterStatusWriting
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVVideoAverageBitRateKey
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeH264
import platform.AVFoundation.AVVideoCompressionPropertiesKey
import platform.AVFoundation.AVVideoHeightKey
import platform.AVFoundation.AVVideoWidthKey
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFURLCreateWithFileSystemPath
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberDoubleType
import platform.CoreFoundation.kCFNumberSInt32Type
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreFoundation.kCFURLPOSIXPathStyle
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRef
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGInterpolationHigh
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.CVPixelBufferCreate
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRefVar
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.Foundation.NSURL
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageDestinationRef
import platform.ImageIO.CGImageDestinationSetProperties
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceGetCount
import platform.ImageIO.kCGImagePropertyGIFDelayTime
import platform.ImageIO.kCGImagePropertyGIFDictionary
import platform.ImageIO.kCGImagePropertyGIFLoopCount
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.posix.usleep
import kotlin.math.roundToInt

/**
 * [MediaEncoder] の iOS 実装。
 *
 * GIF は ImageIO の `CGImageDestination`、MP4 は `AVAssetWriter` で書き出す。
 * Android の `AnimatedGifEncoder` / `UgoiraMp4Encoder` と同じ縮小上限・最小再生時間を踏襲する。
 */
object IosMediaEncoder : MediaEncoder {
    private const val GIF_UTI = "com.compuserve.gif"
    private const val GIF_MAX_DIMENSION = 1280
    private const val MP4_MAX_DIMENSION = 1920
    private const val MIN_VIDEO_DURATION_MS = 2_000L
    private const val TIMESCALE = 1_000
    private const val WAIT_SLICE_MICROS = 2_000u
    private const val MAX_WAIT_SLICES = 10_000

    override fun encodeGif(
        frames: List<UgoiraPlaybackFrame>,
        outputPath: String,
    ) {
        require(frames.isNotEmpty()) { "Frames must not be empty" }

        val destinationUrl = createCfUrl(outputPath) ?: error("Cannot create GIF destination URL: $outputPath")
        val type = createCfString(GIF_UTI) ?: error("Cannot create GIF type identifier")
        val destination =
            CGImageDestinationCreateWithURL(destinationUrl, type, frames.size.toULong(), null)
                ?: error("Cannot create GIF destination: $outputPath")
        destinationUrl.release()
        type.release()

        try {
            writeGifLoopCount(destination)
            for (frame in frames) {
                val image = loadImage(frame.filePath, GIF_MAX_DIMENSION) ?: continue
                try {
                    writeGifFrame(destination, image, frame)
                } finally {
                    CGImageRelease(image)
                }
            }
            check(CGImageDestinationFinalize(destination)) { "Failed to finalize GIF: $outputPath" }
        } finally {
            destination.release()
        }
    }

    override fun encodeMp4(
        frames: List<UgoiraPlaybackFrame>,
        outputPath: String,
    ) {
        require(frames.isNotEmpty()) { "Frames must not be empty" }

        val (originalWidth, originalHeight) =
            imageSize(frames.first().filePath) ?: error("Invalid frame dimensions")

        val scale =
            if (originalWidth > MP4_MAX_DIMENSION || originalHeight > MP4_MAX_DIMENSION) {
                MP4_MAX_DIMENSION.toDouble() / maxOf(originalWidth, originalHeight)
            } else {
                1.0
            }
        val targetWidth = ((originalWidth * scale).roundToInt() / 2 * 2).coerceAtLeast(16)
        val targetHeight = ((originalHeight * scale).roundToInt() / 2 * 2).coerceAtLeast(16)

        val totalCycleMs = frames.sumOf { normalizedUgoiraDelayMillis(it.delayMillis) }
        val loopCount =
            if (totalCycleMs in 1 until MIN_VIDEO_DURATION_MS) {
                (MIN_VIDEO_DURATION_MS / totalCycleMs).toInt() + 1
            } else {
                1
            }
        val bitRate = (targetWidth * targetHeight * 4).coerceIn(1_000_000, 12_000_000)

        val writer =
            AVAssetWriter.assetWriterWithURL(NSURL.fileURLWithPath(outputPath), AVFileTypeMPEG4, null)
                ?: error("Cannot create AVAssetWriter for $outputPath")

        val settings =
            mapOf<Any?, Any?>(
                AVVideoCodecKey to AVVideoCodecTypeH264,
                AVVideoWidthKey to targetWidth,
                AVVideoHeightKey to targetHeight,
                AVVideoCompressionPropertiesKey to mapOf<Any?, Any?>(AVVideoAverageBitRateKey to bitRate),
            )
        val input = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, settings)
        input.setExpectsMediaDataInRealTime(false)
        writer.addInput(input)

        val adaptor =
            AVAssetWriterInputPixelBufferAdaptor
                .assetWriterInputPixelBufferAdaptorWithAssetWriterInput(input, null)

        check(writer.startWriting()) { "AVAssetWriter failed to start (status=${writer.status()})" }
        writer.startSessionAtSourceTime(CMTimeMake(0L, TIMESCALE))

        val colorSpace = CGColorSpaceCreateDeviceRGB()
        var presentationMs = 0L
        try {
            for (loop in 0 until loopCount) {
                for (frame in frames) {
                    val image = loadImage(frame.filePath, null) ?: continue
                    try {
                        drawFrame(adaptor, input, image, targetWidth, targetHeight, colorSpace, presentationMs)
                    } finally {
                        CGImageRelease(image)
                    }
                    presentationMs += normalizedUgoiraDelayMillis(frame.delayMillis)
                }
            }
        } finally {
            colorSpace.release()
        }

        input.markAsFinished()
        writer.finishWritingWithCompletionHandler { }
        waitWhileWriting(writer)
        check(writer.status() == AVAssetWriterStatusCompleted) {
            "MP4 write failed (status=${writer.status()}): ${writer.error()}"
        }
    }

    private fun writeGifLoopCount(destination: CGImageDestinationRef?) {
        val gifProperties = createMutableDictionary() ?: return
        val loopCount = createCfNumberInt(0)
        gifProperties.put(kCGImagePropertyGIFLoopCount, loopCount)
        val destinationProperties = createMutableDictionary()
        destinationProperties.put(kCGImagePropertyGIFDictionary, gifProperties)
        CGImageDestinationSetProperties(destination, destinationProperties)
        destinationProperties.release()
        gifProperties.release()
        loopCount.release()
    }

    private fun writeGifFrame(
        destination: CGImageDestinationRef?,
        image: CGImageRef,
        frame: UgoiraPlaybackFrame,
    ) {
        val delaySeconds = normalizedUgoiraDelayMillis(frame.delayMillis) / 1_000.0
        val delay = createCfNumberDouble(delaySeconds)
        val gifProperties = createMutableDictionary() ?: return
        gifProperties.put(kCGImagePropertyGIFDelayTime, delay)
        val frameProperties = createMutableDictionary()
        frameProperties.put(kCGImagePropertyGIFDictionary, gifProperties)
        CGImageDestinationAddImage(destination, image, frameProperties)
        frameProperties.release()
        gifProperties.release()
        delay.release()
    }

    private fun drawFrame(
        adaptor: AVAssetWriterInputPixelBufferAdaptor,
        input: AVAssetWriterInput,
        image: CGImageRef,
        width: Int,
        height: Int,
        colorSpace: CGColorSpaceRef?,
        presentationMs: Long,
    ) {
        memScoped {
            val output = alloc<CVPixelBufferRefVar>()
            val status =
                CVPixelBufferCreate(
                    null,
                    width.toULong(),
                    height.toULong(),
                    kCVPixelFormatType_32BGRA,
                    null,
                    output.ptr,
                )
            check(status == 0) { "CVPixelBufferCreate failed: $status" }
            val buffer: CVPixelBufferRef? = output.value
            if (buffer == null) return@memScoped
            try {
                CVPixelBufferLockBaseAddress(buffer, 0uL)
                try {
                    val base = CVPixelBufferGetBaseAddress(buffer)
                    val bytesPerRow = CVPixelBufferGetBytesPerRow(buffer)
                    val bitmapInfo =
                        CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little
                    val context =
                        CGBitmapContextCreate(
                            base,
                            width.toULong(),
                            height.toULong(),
                            8uL,
                            bytesPerRow,
                            colorSpace,
                            bitmapInfo,
                        )
                    if (context != null) {
                        CGContextSetInterpolationQuality(context, kCGInterpolationHigh)
                        CGContextDrawImage(
                            context,
                            CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()),
                            image,
                        )
                        CGContextRelease(context)
                    }
                } finally {
                    CVPixelBufferUnlockBaseAddress(buffer, 0uL)
                }
                waitUntilReady(input)
                check(adaptor.appendPixelBuffer(buffer, CMTimeMake(presentationMs, TIMESCALE))) {
                    "Failed to append frame at ${presentationMs}ms"
                }
            } finally {
                CVPixelBufferRelease(buffer)
            }
        }
    }

    private fun waitUntilReady(input: AVAssetWriterInput) {
        var slices = 0
        while (!input.isReadyForMoreMediaData()) {
            usleep(WAIT_SLICE_MICROS)
            check(++slices <= MAX_WAIT_SLICES) { "Timeout waiting for AVAssetWriterInput" }
        }
    }

    private fun waitWhileWriting(writer: AVAssetWriter) {
        var slices = 0
        while (writer.status() == AVAssetWriterStatusWriting) {
            usleep(WAIT_SLICE_MICROS)
            if (++slices > MAX_WAIT_SLICES) break
        }
    }

    private fun imageSize(path: String): Pair<Int, Int>? {
        val image = loadImage(path, null) ?: return null
        try {
            val width = CGImageGetWidth(image).toInt()
            val height = CGImageGetHeight(image).toInt()
            if (width <= 0 || height <= 0) return null
            return width to height
        } finally {
            CGImageRelease(image)
        }
    }

    private fun loadImage(
        path: String,
        maxDimension: Int?,
    ): CGImageRef? {
        val url = createCfUrl(path) ?: return null
        val source = CGImageSourceCreateWithURL(url, null)
        url.release()
        if (source == null) return null
        try {
            if (CGImageSourceGetCount(source) == 0uL) return null
            if (maxDimension == null) {
                return CGImageSourceCreateImageAtIndex(source, 0uL, null)
            }
            val options = createMutableDictionary() ?: return CGImageSourceCreateImageAtIndex(source, 0uL, null)
            val maxPixel = createCfNumberInt(maxDimension)
            options.put(kCGImageSourceThumbnailMaxPixelSize, maxPixel)
            options.put(kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
            options.put(kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
            val thumbnail = CGImageSourceCreateThumbnailAtIndex(source, 0uL, options)
            options.release()
            maxPixel.release()
            return thumbnail ?: CGImageSourceCreateImageAtIndex(source, 0uL, null)
        } finally {
            source.release()
        }
    }

    private fun createCfString(value: String): CFStringRef? = CFStringCreateWithCString(null, value, kCFStringEncodingUTF8)

    private fun createCfUrl(path: String): CFURLRef? {
        val string = createCfString(path) ?: return null
        try {
            return CFURLCreateWithFileSystemPath(null, string, kCFURLPOSIXPathStyle, false)
        } finally {
            string.release()
        }
    }

    private fun createCfNumberDouble(value: Double): CFNumberRef? =
        memScoped {
            val variable = alloc<DoubleVar>()
            variable.value = value
            CFNumberCreate(null, kCFNumberDoubleType, variable.ptr)
        }

    private fun createCfNumberInt(value: Int): CFNumberRef? =
        memScoped {
            val variable = alloc<IntVar>()
            variable.value = value
            CFNumberCreate(null, kCFNumberSInt32Type, variable.ptr)
        }

    private fun createMutableDictionary(): CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(
            null,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        )

    private fun CFMutableDictionaryRef?.put(
        key: COpaquePointer?,
        value: COpaquePointer?,
    ) {
        if (this == null || key == null || value == null) return
        CFDictionarySetValue(this, key, value)
    }

    private fun CFTypeRef?.release() {
        this?.let { CFRelease(it) }
    }
}
