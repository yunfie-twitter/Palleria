package com.yunfie.illustia.platform

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlatformCapabilitiesTest {
    @After
    fun tearDown() {
        PlatformCapabilities.setPerformanceTierForTesting(null)
    }

    @Test
    fun `API 24 selects every required fallback`() {
        PlatformCapabilities.forSdk(24).apply {
            supportsStorageStats.shouldBeFalse()
            supportsDetailedStorageStats.shouldBeFalse()
            supportsAnimatedImageDecoder.shouldBeFalse()
            supportsClipboardClear.shouldBeFalse()
            supportsScopedMediaStore.shouldBeFalse()
            supportsDynamicColor.shouldBeFalse()
            supportsPlatformLocaleManager.shouldBeFalse()
            supportsRecentsScreenshotControl.shouldBeFalse()
            supportsPredictiveBack.shouldBeFalse()
            supportsRefreshRateHint.shouldBeFalse()
            supportsAdaptiveRefreshRate.shouldBeFalse()
            supportsActivityHandoff.shouldBeFalse()
            supportsWidgetPreview.shouldBeFalse()
            supportsRemoteViewsSharedElement.shouldBeFalse()
            supportsVibratorManager.shouldBeFalse()
            supportsVibrationComposition.shouldBeFalse()
            supportsPredefinedVibrationEffect.shouldBeFalse()
            supportsVibrationEffect.shouldBeFalse()
            requiresLegacyStoragePermission.shouldBeTrue()
        }
    }

    @Test
    fun `capabilities switch at their documented API boundaries`() {
        PlatformCapabilities.forSdk(25).supportsStorageStats.shouldBeFalse()
        PlatformCapabilities.forSdk(26).supportsStorageStats.shouldBeTrue()
        PlatformCapabilities.forSdk(27).supportsClipboardClear.shouldBeFalse()
        PlatformCapabilities.forSdk(28).supportsClipboardClear.shouldBeTrue()
        PlatformCapabilities.forSdk(28).supportsScopedMediaStore.shouldBeFalse()
        PlatformCapabilities.forSdk(29).supportsScopedMediaStore.shouldBeTrue()
        PlatformCapabilities.forSdk(30).supportsVibrationComposition.shouldBeTrue()
        PlatformCapabilities.forSdk(31).supportsDynamicColor.shouldBeTrue()
        PlatformCapabilities.forSdk(34).supportsAdaptiveRefreshRate.shouldBeFalse()
        PlatformCapabilities.forSdk(35).supportsAdaptiveRefreshRate.shouldBeTrue()
        PlatformCapabilities.forSdk(35).supportsWidgetPreview.shouldBeTrue()
        PlatformCapabilities.forSdk(37).supportsActivityHandoff.shouldBeTrue()
    }

    @Test
    fun `resolvePerformanceTier classifies Snapdragon 620 tier devices as LOW`() {
        // Snapdragon 620 profile: 3 GB RAM, 6 cores, 192 MB memory class, OpenGL ES 3.1, msm8956
        val profile =
            DeviceHardwareProfile(
                totalMemBytes = 3_221_225_472L,
                isLowRamDevice = false,
                memoryClassMb = 192,
                largeMemoryClassMb = 192,
                cores = 6,
                glEsVersion = 0x00030001, // ES 3.1
                is64Bit = true,
                socOrHardware = "qcom msm8956",
            )
        PlatformCapabilities.resolvePerformanceTier(profile) shouldBe DevicePerformanceTier.LOW
    }

    @Test
    fun `resolvePerformanceTier classifies 32bit or sub-ES32 devices as LOW`() {
        // 32-bit device even with 4 GB RAM and 8 cores
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 4_294_967_296L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                is64Bit = false,
            ),
        ) shouldBe DevicePerformanceTier.LOW

        // OpenGL ES 3.0 / 3.1 GPU
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 5_368_709_120L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                glEsVersion = 0x00030000,
            ),
        ) shouldBe DevicePerformanceTier.LOW
    }

    @Test
    fun `resolvePerformanceTier identifies known low tier SoCs even with 4GB RAM`() {
        // Snapdragon 625 (msm8953) with 4 GB RAM and 8 cores
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 4_500_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                socOrHardware = "qualcomm msm8953",
            ),
        ) shouldBe DevicePerformanceTier.LOW

        // Helio P35 (mt6765)
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 4_500_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                socOrHardware = "mediatek mt6765",
            ),
        ) shouldBe DevicePerformanceTier.LOW

        // Exynos 850 (exynos850 / s5e3830)
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 4_500_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                socOrHardware = "samsung exynos850",
            ),
        ) shouldBe DevicePerformanceTier.LOW

        // Snapdragon 460 (sm4250)
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 4_500_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                socOrHardware = "qcom sm4250",
            ),
        ) shouldBe DevicePerformanceTier.LOW

        // POCO C40 JLQ JR510
        PlatformCapabilities.resolvePerformanceTier(
            DeviceHardwareProfile(
                totalMemBytes = 4_500_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                socOrHardware = "jlq jr510",
            ),
        ) shouldBe DevicePerformanceTier.LOW
    }

    @Test
    fun `resolvePerformanceTier classifies lower mid range devices as MEDIUM_LOW`() {
        // 4 GB RAM, 8 cores, 256 MB large heap, ES 3.2, modern SoC
        val profile =
            DeviceHardwareProfile(
                totalMemBytes = 3_900_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 192,
                largeMemoryClassMb = 256,
                cores = 8,
                glEsVersion = PlatformCapabilities.GL_ES_VERSION_3_2,
                socOrHardware = "qcom sm7150",
            )
        PlatformCapabilities.resolvePerformanceTier(profile) shouldBe DevicePerformanceTier.MEDIUM_LOW

        PlatformCapabilities.resolvePerformanceTier(
            profile.copy(
                totalMemBytes = 5_000_000_000L,
                largeMemoryClassMb = 384,
            ),
        ) shouldBe DevicePerformanceTier.MEDIUM
    }

    @Test
    fun `resolvePerformanceTier distinguishes medium high devices from flagships`() {
        // 6 GB RAM, 8 cores, 384 MB large heap, ES 3.2, modern SoC (e.g. Pixel 6a)
        val pixel6aProfile =
            DeviceHardwareProfile(
                totalMemBytes = 6_000_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 256,
                largeMemoryClassMb = 384,
                cores = 8,
                glEsVersion = PlatformCapabilities.GL_ES_VERSION_3_2,
                socOrHardware = "google tensor gs101",
            )
        PlatformCapabilities.resolvePerformanceTier(pixel6aProfile) shouldBe DevicePerformanceTier.MEDIUM_HIGH

        // 8 GB RAM, 8 cores, 512 MB large heap is representative of an upper-midrange device.
        PlatformCapabilities.resolvePerformanceTier(
            pixel6aProfile.copy(
                totalMemBytes = 8_589_934_592L,
                largeMemoryClassMb = 512,
                socOrHardware = "mediatek mt6855",
            ),
        ) shouldBe DevicePerformanceTier.MEDIUM_HIGH

        // 12 GB RAM, 8 cores, 512 MB large memory class, ES 3.2
        val flagshipProfile =
            DeviceHardwareProfile(
                totalMemBytes = 12_884_901_888L,
                isLowRamDevice = false,
                memoryClassMb = 384,
                largeMemoryClassMb = 512,
                cores = 8,
                glEsVersion = PlatformCapabilities.GL_ES_VERSION_3_2,
                socOrHardware = "qcom sm8550",
            )
        PlatformCapabilities.resolvePerformanceTier(flagshipProfile) shouldBe DevicePerformanceTier.HIGH
    }

    @Test
    fun `low tier recommendations adapt correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PlatformCapabilities.setPerformanceTierForTesting(DevicePerformanceTier.LOW)

        PlatformCapabilities.isLowRamDevice(context).shouldBeTrue()
        PlatformCapabilities.isLowSpecDevice(context).shouldBeTrue()
        PlatformCapabilities.recommendedBitmapConfig(context) shouldBe Bitmap.Config.RGB_565
        PlatformCapabilities.maxImageDecodeDimension(context) shouldBe 1080
        PlatformCapabilities.recommendedThumbnailDecodeDimension(context) shouldBe 384
        PlatformCapabilities.recommendedPrefetchItemCount(context) shouldBe 2
        PlatformCapabilities.supportsRichAnimations(context).shouldBeFalse()
        PlatformCapabilities.supportsImageCrossfade(context).shouldBeFalse()
        PlatformCapabilities.recommendedCoilMemoryCachePercent(context) shouldBe 0.10
        PlatformCapabilities.recommendedUgoiraPrefetchAhead(context) shouldBe 6
        PlatformCapabilities.recommendedUgoiraKeepBehind(context) shouldBe 2
        PlatformCapabilities.recommendedDataStoreDebounceMs(context) shouldBe 1200L
        PlatformCapabilities.supportsHardwareBlur(context).shouldBeFalse()
    }

    @Test
    fun `medium low recommendations reduce visual and memory work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PlatformCapabilities.setPerformanceTierForTesting(DevicePerformanceTier.MEDIUM_LOW)

        PlatformCapabilities.isLowRamDevice(context).shouldBeFalse()
        PlatformCapabilities.isLowSpecDevice(context).shouldBeTrue()
        PlatformCapabilities.recommendedBitmapConfig(context) shouldBe Bitmap.Config.ARGB_8888
        PlatformCapabilities.maxImageDecodeDimension(context) shouldBe 1280
        PlatformCapabilities.recommendedThumbnailDecodeDimension(context) shouldBe 448
        PlatformCapabilities.recommendedPrefetchItemCount(context) shouldBe 3
        PlatformCapabilities.supportsRichAnimations(context).shouldBeFalse()
        PlatformCapabilities.supportsImageCrossfade(context).shouldBeFalse()
        PlatformCapabilities.recommendedCoilMemoryCachePercent(context) shouldBe 0.14
        PlatformCapabilities.recommendedUgoiraPrefetchAhead(context) shouldBe 10
        PlatformCapabilities.recommendedUgoiraKeepBehind(context) shouldBe 3
        PlatformCapabilities.recommendedUgoiraMaxCachedFrames(context) shouldBe 12
        PlatformCapabilities.recommendedDataStoreDebounceMs(context) shouldBe 800L
        PlatformCapabilities.supportsHardwareBlur(context).shouldBeFalse()
    }

    @Test
    fun `medium and higher tier recommendations adapt correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        PlatformCapabilities.setPerformanceTierForTesting(DevicePerformanceTier.MEDIUM)
        PlatformCapabilities.isLowRamDevice(context).shouldBeFalse()
        PlatformCapabilities.isLowSpecDevice(context).shouldBeFalse()
        PlatformCapabilities.recommendedBitmapConfig(context) shouldBe Bitmap.Config.ARGB_8888
        PlatformCapabilities.maxImageDecodeDimension(context) shouldBe 1536
        PlatformCapabilities.recommendedThumbnailDecodeDimension(context) shouldBe 512
        PlatformCapabilities.recommendedPrefetchItemCount(context) shouldBe 4
        PlatformCapabilities.supportsRichAnimations(context).shouldBeTrue()
        PlatformCapabilities.supportsImageCrossfade(context).shouldBeTrue()
        PlatformCapabilities.recommendedCoilMemoryCachePercent(context) shouldBe 0.20
        PlatformCapabilities.recommendedUgoiraPrefetchAhead(context) shouldBe 18
        PlatformCapabilities.recommendedUgoiraKeepBehind(context) shouldBe 4
        PlatformCapabilities.recommendedUgoiraMaxCachedFrames(context) shouldBe 24
        PlatformCapabilities.recommendedDataStoreDebounceMs(context) shouldBe 500L

        PlatformCapabilities.setPerformanceTierForTesting(DevicePerformanceTier.MEDIUM_HIGH)
        PlatformCapabilities.maxImageDecodeDimension(context) shouldBe 2048
        PlatformCapabilities.recommendedPrefetchItemCount(context) shouldBe 5
        PlatformCapabilities.supportsRichAnimations(context).shouldBeTrue()
        PlatformCapabilities.recommendedCoilMemoryCachePercent(context) shouldBe 0.22
        PlatformCapabilities.recommendedUgoiraPrefetchAhead(context) shouldBe 24
        PlatformCapabilities.recommendedUgoiraKeepBehind(context) shouldBe 5
        PlatformCapabilities.recommendedUgoiraMaxCachedFrames(context) shouldBe 36
        PlatformCapabilities.recommendedDataStoreDebounceMs(context) shouldBe 400L

        PlatformCapabilities.setPerformanceTierForTesting(DevicePerformanceTier.HIGH)
        PlatformCapabilities.recommendedBitmapConfig(context) shouldBe Bitmap.Config.ARGB_8888
        PlatformCapabilities.maxImageDecodeDimension(context) shouldBe 2560
        PlatformCapabilities.recommendedThumbnailDecodeDimension(context) shouldBe 512
        PlatformCapabilities.recommendedPrefetchItemCount(context) shouldBe 6
        PlatformCapabilities.supportsRichAnimations(context).shouldBeTrue()
        PlatformCapabilities.supportsImageCrossfade(context).shouldBeTrue()
        PlatformCapabilities.recommendedCoilMemoryCachePercent(context) shouldBe 0.25
        PlatformCapabilities.recommendedUgoiraPrefetchAhead(context) shouldBe 32
        PlatformCapabilities.recommendedUgoiraKeepBehind(context) shouldBe 6
        PlatformCapabilities.recommendedUgoiraMaxCachedFrames(context) shouldBe 48
        PlatformCapabilities.recommendedDataStoreDebounceMs(context) shouldBe 300L
    }

    @Test
    fun `resolvePerformanceTier classifies sub-2GB or dual-core devices as MINIMAL`() {
        val base =
            DeviceHardwareProfile(
                totalMemBytes = 2_000_000_000L,
                isLowRamDevice = false,
                memoryClassMb = 128,
                largeMemoryClassMb = 128,
                cores = 8,
                glEsVersion = PlatformCapabilities.GL_ES_VERSION_3_2,
                socOrHardware = "qcom",
            )
        // <= 2 GB RAM is below the 3 GB LOW threshold.
        PlatformCapabilities.resolvePerformanceTier(base) shouldBe DevicePerformanceTier.MINIMAL
        // Two cores is below the four-core LOW threshold.
        PlatformCapabilities.resolvePerformanceTier(
            base.copy(totalMemBytes = 3_000_000_000L, cores = 2),
        ) shouldBe DevicePerformanceTier.MINIMAL
        // 3 GB with 8 cores remains LOW, not MINIMAL.
        PlatformCapabilities.resolvePerformanceTier(
            base.copy(totalMemBytes = 3_000_000_000L, cores = 8),
        ) shouldBe DevicePerformanceTier.LOW
    }

    @Test
    fun `minimal tier recommendations are stricter than low`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PlatformCapabilities.setPerformanceTierForTesting(DevicePerformanceTier.MINIMAL)

        PlatformCapabilities.isLowRamDevice(context).shouldBeTrue()
        PlatformCapabilities.isLowSpecDevice(context).shouldBeTrue()
        PlatformCapabilities.recommendedBitmapConfig(context) shouldBe Bitmap.Config.RGB_565
        PlatformCapabilities.maxImageDecodeDimension(context) shouldBe 720
        PlatformCapabilities.recommendedThumbnailDecodeDimension(context) shouldBe 320
        PlatformCapabilities.recommendedPrefetchItemCount(context) shouldBe 1
        PlatformCapabilities.supportsRichAnimations(context).shouldBeFalse()
        PlatformCapabilities.supportsImageCrossfade(context).shouldBeFalse()
        PlatformCapabilities.recommendedCoilMemoryCachePercent(context) shouldBe 0.08
        PlatformCapabilities.recommendedUgoiraPrefetchAhead(context) shouldBe 4
        PlatformCapabilities.recommendedUgoiraKeepBehind(context) shouldBe 1
        PlatformCapabilities.recommendedUgoiraMaxCachedFrames(context) shouldBe 6
        PlatformCapabilities.recommendedDataStoreDebounceMs(context) shouldBe 1500L
        PlatformCapabilities.supportsHardwareBlur(context).shouldBeFalse()
    }
}
