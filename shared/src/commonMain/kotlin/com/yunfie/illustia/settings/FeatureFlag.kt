package com.yunfie.illustia.settings

import androidx.compose.runtime.Immutable

@Immutable
enum class FeatureFlag(
    val key: String,
    val defaultEnabled: Boolean = false,
) {
    FastScrollRendering(
        key = "flag_fast_scroll_rendering",
    ),
    NavigationCustomization(
        key = "flag_navigation_customization",
        defaultEnabled = true,
    ),
    TopScrollBlur(
        key = "flag_top_scroll_blur",
    ),
    NavigationIconsOnly(
        key = "flag_navigation_icons_only",
    ),
    ShortsFeed(
        key = "flag_shorts_feed",
        defaultEnabled = false,
    ),
    HideHomeNovelButton(
        key = "flag_hide_home_novel_button",
        defaultEnabled = false,
    ),
    ArtworkDynamicTheme(
        key = "flag_artwork_dynamic_theme",
        defaultEnabled = false,
    ),
    CustomDownloadPath(
        key = "flag_custom_download_path",
        defaultEnabled = false,
    ),
    VolumeKeyPageTurner(
        key = "flag_volume_key_page_turner",
        defaultEnabled = false,
    ),
    NovelTtsAudiobook(
        key = "flag_novel_tts_audiobook",
        defaultEnabled = false,
    ),
    UserProfileEdit(
        key = "flag_user_profile_edit",
        defaultEnabled = false,
    ),
    OfflineStaleCache(
        key = "flag_offline_stale_cache",
        defaultEnabled = true,
    ),
    BookmarkHapticBurst(
        key = "flag_bookmark_haptic_burst",
        defaultEnabled = true,
    ),
    ImageBlurPreview(
        key = "flag_image_blur_preview",
        defaultEnabled = true,
    ),
    TaskSnapshotBlur(
        key = "flag_task_snapshot_blur",
        defaultEnabled = false,
    ),
    DisableAdaptiveRefreshRate(
        key = "flag_disable_adaptive_refresh_rate",
        defaultEnabled = false,
    ),
    CourtesyAudioFade(
        key = "flag_courtesy_audio_fade",
        defaultEnabled = true,
    ),
    TrackingUrlCleaner(
        key = "flag_tracking_url_cleaner",
        defaultEnabled = true,
    ),
    SmartDownloadNaming(
        key = "flag_smart_download_naming",
        defaultEnabled = true,
    ),
    PrivacyExifStripper(
        key = "flag_privacy_exif_stripper",
        defaultEnabled = true,
    ),
    UgoiraPowerSave(
        key = "flag_ugoira_power_save",
        defaultEnabled = true,
    ),
    MangaAdaptivePreload(
        key = "flag_manga_adaptive_preload",
        defaultEnabled = true,
    ),
    VelocityLandingPrefetch(
        key = "flag_velocity_landing_prefetch",
        defaultEnabled = true,
    ),
    ByteRangeResume(
        key = "flag_byte_range_resume",
        defaultEnabled = true,
    ),
    PreDnsSocketWarming(
        key = "flag_predns_socket_warming",
        defaultEnabled = true,
    ),
    DeltaEtagSync(
        key = "flag_delta_etag_sync",
        defaultEnabled = true,
    ),
    SharedElementTransitions(
        key = "flag_shared_element_transitions",
        defaultEnabled = false,
    ),
    LiquidGlassButtons(
        key = "flag_liquid_glass_buttons",
        defaultEnabled = false,
    ),
    LiquidGlassFollowButton(
        key = "flag_liquid_glass_follow_button",
        defaultEnabled = false,
    ),
    ProgressiveImageQuality(
        key = "flag_progressive_image_quality",
        defaultEnabled = false,
    ),
    MiuixQuickPeek(
        key = "flag_miuix_quick_peek",
        defaultEnabled = false,
    ),
    TagMenuRedesign(
        key = "flag_tag_menu_redesign",
        defaultEnabled = false,
    ),
    HideEmptyCommentSendButton(
        key = "flag_hide_empty_comment_send_button",
        defaultEnabled = false,
    ),
    MiuixGlass(
        key = "flag_miuix_glass",
        defaultEnabled = false,
    ),
    GlassTopAppBar(
        key = "flag_glass_top_app_bar",
        defaultEnabled = false,
    ),
    Chromecast(
        key = "flag_chromecast",
        defaultEnabled = false,
    ),
    ;

    /** 設定値があればそれ、無ければ既定値を返す。 */
    fun resolve(settings: AppSettings): Boolean = settings.featureFlags[key] ?: defaultEnabled

    companion object {
        fun fromKey(key: String): FeatureFlag? = entries.firstOrNull { it.key == key }
    }
}
