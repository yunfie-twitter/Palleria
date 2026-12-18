package com.yunfie.illustia.ui.screens.settings

import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.feature_flags_category_input
import com.yunfie.illustia.resources.feature_flags_category_media
import com.yunfie.illustia.resources.feature_flags_category_network
import com.yunfie.illustia.resources.feature_flags_category_other
import com.yunfie.illustia.resources.feature_flags_category_performance
import com.yunfie.illustia.resources.feature_flags_category_ui
import com.yunfie.illustia.settings.FeatureFlag
import org.jetbrains.compose.resources.StringResource

/**
 * 機能フラグを画面表示用のカテゴリへ分類する。
 *
 * 34 個のフラグを 1 枚のパネルへ並べると目的の項目を探しにくいため、
 * 目的別のセクションに分割して Miuix の Section 見出しでグルーピングする。
 */
enum class FeatureFlagCategory(
    val titleRes: StringResource,
) {
    Ui(Res.string.feature_flags_category_ui),
    Performance(Res.string.feature_flags_category_performance),
    Media(Res.string.feature_flags_category_media),
    Network(Res.string.feature_flags_category_network),
    Input(Res.string.feature_flags_category_input),
    Other(Res.string.feature_flags_category_other),
}

/** このフラグが属するカテゴリ。 */
val FeatureFlag.category: FeatureFlagCategory
    get() =
        when (this) {
            FeatureFlag.NavigationCustomization,
            FeatureFlag.NavigationIconsOnly,
            FeatureFlag.ShortsFeed,
            FeatureFlag.HideHomeNovelButton,
            FeatureFlag.ArtworkDynamicTheme,
            FeatureFlag.SharedElementTransitions,
            FeatureFlag.TagMenuRedesign,
            FeatureFlag.MiuixQuickPeek,
            FeatureFlag.LiquidGlassButtons,
            FeatureFlag.LiquidGlassFollowButton,
            FeatureFlag.HideEmptyCommentSendButton,
            -> FeatureFlagCategory.Ui

            FeatureFlag.FastScrollRendering,
            FeatureFlag.TopScrollBlur,
            FeatureFlag.DisableAdaptiveRefreshRate,
            FeatureFlag.VelocityLandingPrefetch,
            -> FeatureFlagCategory.Performance

            FeatureFlag.ImageBlurPreview,
            FeatureFlag.UgoiraPowerSave,
            FeatureFlag.MangaAdaptivePreload,
            FeatureFlag.ProgressiveImageQuality,
            FeatureFlag.NovelTtsAudiobook,
            FeatureFlag.CourtesyAudioFade,
            -> FeatureFlagCategory.Media

            FeatureFlag.OfflineStaleCache,
            FeatureFlag.ByteRangeResume,
            FeatureFlag.PreDnsSocketWarming,
            FeatureFlag.DeltaEtagSync,
            FeatureFlag.TrackingUrlCleaner,
            FeatureFlag.SmartDownloadNaming,
            FeatureFlag.CustomDownloadPath,
            -> FeatureFlagCategory.Network

            FeatureFlag.VolumeKeyPageTurner,
            FeatureFlag.BookmarkHapticBurst,
            FeatureFlag.UserProfileEdit,
            -> FeatureFlagCategory.Input

            FeatureFlag.PrivacyExifStripper,
            FeatureFlag.TaskSnapshotBlur,
            FeatureFlag.MiuixGlass,
            FeatureFlag.GlassTopAppBar,
            FeatureFlag.Chromecast,
            -> FeatureFlagCategory.Other
        }

/**
 * カテゴリ順にフラグをまとめる。空のカテゴリは含めない。
 */
fun groupedFeatureFlags(): List<Pair<FeatureFlagCategory, List<FeatureFlag>>> {
    val byCategory = FeatureFlag.entries.groupBy { it.category }
    return FeatureFlagCategory.entries.mapNotNull { category ->
        byCategory[category]?.takeIf { it.isNotEmpty() }?.let { category to it }
    }
}
