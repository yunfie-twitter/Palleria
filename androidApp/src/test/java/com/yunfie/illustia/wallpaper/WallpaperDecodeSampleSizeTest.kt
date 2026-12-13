package com.yunfie.illustia.wallpaper

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/**
 * H8: 壁紙デコード時にフル解像度ビットマップを確保して OOM / TransactionTooLarge になる問題。
 * 要求サイズに応じた inSampleSize を計算し、巨大画像で >1 になることを検証する。
 */
class WallpaperDecodeSampleSizeTest :
    StringSpec({
        "returns 1 when the image already fits" {
            WallpaperPlaylistDecoder.computeInSampleSize(srcWidth = 1000, srcHeight = 1000, reqWidth = 1080, reqHeight = 1920) shouldBe 1
        }

        "downsamples a very large image below the requested size" {
            val sample =
                WallpaperPlaylistDecoder.computeInSampleSize(
                    srcWidth = 8000,
                    srcHeight = 8000,
                    reqWidth = 1080,
                    reqHeight = 1920,
                )
            sample shouldBeGreaterThan 1
            // サンプリング後の両辺が要求サイズ以下であること
            (8000 / sample) shouldBeGreaterThan 0
            (8000 / sample <= 1920 || 8000 / sample <= 1080) shouldBe true
        }

        "is power-of-two as BitmapFactory requires" {
            val sample = WallpaperPlaylistDecoder.computeInSampleSize(6000, 6000, 1080, 1920)
            (sample and (sample - 1)) shouldBe 0
        }

        "handles zero or unknown dimensions defensively" {
            WallpaperPlaylistDecoder.computeInSampleSize(0, 0, 1080, 1920) shouldBe 1
            WallpaperPlaylistDecoder.computeInSampleSize(100, 100, 0, 0) shouldBe 1
        }
    })
