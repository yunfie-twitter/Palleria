@file:Suppress("TooManyFunctions")

package com.yunfie.illustia.settings.store

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.yunfie.illustia.data.normalizePixivImageProxyBaseUrl
import com.yunfie.illustia.models.StoredAccount
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.DEFAULT_DETAIL_SECTION_ORDER
import com.yunfie.illustia.settings.DEFAULT_NAVIGATION_ORDER
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException

private const val DEFAULT_RELATED_ILLUST_COLUMN_COUNT = 3

internal fun readFromDataStore(
    preferences: Preferences,
    roomData: RoomSettingsData,
    sensitivePreferences: SharedPreferences? = null,
    isStartup: Boolean = false,
    isStartupLoggedIn: Boolean = false,
): AppSettings {
    // Storage selection belongs to SettingsStore; migrations also read legacy preferences.
    val tokenByUserId =
        sensitivePreferences?.getString(KEY_ACCOUNT_TOKENS, null)?.let(::decodeAccountTokens).orEmpty()
    val fallbackAccounts =
        sensitivePreferences?.getString(KEY_ACCOUNTS, null)?.let(::decodeAccounts).orEmpty()
    val fallbackTokenByUserId = fallbackAccounts.associate { it.userId to it.refreshToken }
    val accounts =
        if (roomData.accounts.isNotEmpty()) {
            roomData.accounts.mapNotNull { account ->
                val token = tokenByUserId[account.userId] ?: fallbackTokenByUserId[account.userId]
                if (token.isNullOrBlank()) return@mapNotNull null
                StoredAccount(
                    name = account.name.orEmpty(),
                    account = account.account.orEmpty(),
                    profileImageUrl = account.profileImageUrl,
                    refreshToken = token,
                    userId = account.userId,
                )
            }
        } else {
            fallbackAccounts
        }
    val resolvedRefreshToken =
        when {
            sensitivePreferences != null -> sensitivePreferences.getString(KEY_REFRESH_TOKEN, "").orEmpty()
            isStartup && isStartupLoggedIn -> STARTUP_LOGGED_IN_TOKEN
            else -> ""
        }
    return AppSettings(
        refreshToken = resolvedRefreshToken,
        discordToken = sensitivePreferences?.getString(KEY_DISCORD_TOKEN, "").orEmpty(),
        bookmarkUserId = preferences[BOOKMARK_USER_ID].takeIf { it != null && it > 0L },
        appLanguage = preferences[APP_LANGUAGE] ?: "system",
        appFont = preferences[APP_FONT] ?: "system",
        themeMode = preferences[THEME_MODE] ?: "system",
        useDynamicColor = preferences[USE_DYNAMIC_COLOR] ?: true,
        seedColor = preferences[SEED_COLOR] ?: 0xFF42A5F5L,
        onboardingSetupCompleted = preferences[ONBOARDING_SETUP_COMPLETED] ?: false,
        browseAsGuest = preferences[BROWSE_AS_GUEST] ?: false,
        allowR18 = preferences[ALLOW_R18] ?: true,
        allowR18G = preferences[ALLOW_R18G] ?: true,
        highQualityImages = preferences[HIGH_QUALITY_IMAGES] ?: true,
        bookmarkRestrict = enumValueOrDefault(preferences[BOOKMARK_RESTRICT], com.yunfie.illustia.models.Restrict.Public),
        followRestrict =
            enumValueOrDefault(
                preferences[FOLLOW_RESTRICT],
                enumValueOrDefault(preferences[BOOKMARK_RESTRICT], com.yunfie.illustia.models.Restrict.Public),
            ),
        searchSort = enumValueOrDefault(preferences[SEARCH_SORT], com.yunfie.illustia.models.SearchSort.DateDesc),
        searchTarget = enumValueOrDefault(preferences[SEARCH_TARGET], com.yunfie.illustia.models.SearchTarget.PartialTags),
        searchWorkType = enumValueOrDefault(preferences[SEARCH_WORK_TYPE], com.yunfie.illustia.models.SearchWorkType.Artworks),
        searchDuration = enumValueOrDefault(preferences[SEARCH_DURATION], com.yunfie.illustia.models.SearchDuration.All),
        searchBookmarkFilter =
            enumValueOrDefault(
                preferences[SEARCH_BOOKMARK_FILTER],
                com.yunfie.illustia.models.SearchBookmarkFilter.None,
            ),
        searchAgeRestriction =
            enumValueOrDefault(
                preferences[SEARCH_AGE_RESTRICTION],
                com.yunfie.illustia.models.SearchAgeRestriction.All,
            ),
        searchUsersEnabled = preferences[SEARCH_USERS_ENABLED] ?: true,
        searchHistory =
            roomData.searchHistory
                .map { it.query }
                .ifEmpty {
                    if (isStartup) emptyList() else decodeStringList(preferences[SEARCH_HISTORY_JSON])
                }.take(MAX_SEARCH_HISTORY),
        favoriteTags =
            roomData.favoriteTags.map { it.tag }.ifEmpty {
                if (isStartup) emptyList() else decodeStringList(preferences[FAVORITE_TAGS_JSON])
            },
        saveViewHistory = preferences[SAVE_VIEW_HISTORY] ?: true,
        saveSearchHistory = preferences[SAVE_SEARCH_HISTORY] ?: true,
        appLockEnabled = preferences[APP_LOCK_ENABLED] ?: false,
        appLockTiming = preferences[APP_LOCK_TIMING] ?: "launch",
        biometricEnabled = preferences[BIOMETRIC_ENABLED] ?: false,
        appLockFailCount = preferences[APP_LOCK_FAIL_COUNT] ?: 0,
        appLockCooldownUntil = preferences[APP_LOCK_COOLDOWN_UNTIL] ?: 0L,
        viewHistory =
            roomData.viewHistory
                .map(::illustFromEntity)
                .ifEmpty {
                    if (isStartup) emptyList() else decodeHistoryIllusts(preferences[VIEW_HISTORY_JSON])
                }.take(MAX_VIEW_HISTORY),
        smoothTransitions = preferences[SMOOTH_TRANSITIONS] ?: true,
        hapticMode = preferences[HAPTIC_MODE] ?: "rich",
        prefetchImages = preferences[PREFETCH_IMAGES] ?: false,
        autoLoadMore = preferences[AUTO_LOAD_MORE] ?: false,
        notchOptimization = preferences[NOTCH_OPTIMIZATION] ?: true,
        confirmOnLongPressSave = preferences[CONFIRM_ON_LONG_PRESS_SAVE] ?: true,
        doubleBackToExit = preferences[DOUBLE_BACK_TO_EXIT] ?: false,
        swipeToSwitchWorks = preferences[SWIPE_TO_SWITCH_WORKS] ?: true,
        secureWindow = preferences[SECURE_WINDOW] ?: false,
        appIconVariant = preferences[APP_ICON_VARIANT] ?: "default",
        navigationOrder = decodeStringList(preferences[NAVIGATION_ORDER_JSON]).ifEmpty { DEFAULT_NAVIGATION_ORDER },
        hiddenNavigationTabs = decodeStringList(preferences[HIDDEN_NAVIGATION_TABS_JSON]),
        navigationStyle = preferences[NAVIGATION_STYLE] ?: "standard",
        artworkThemeEnabled = preferences[ARTWORK_THEME_ENABLED] ?: false,
        showCardTitle = preferences[SHOW_CARD_TITLE] ?: true,
        showCardArtist = preferences[SHOW_CARD_ARTIST] ?: true,
        showCardTags = preferences[SHOW_CARD_TAGS] ?: false,
        showCardBookmarkCount = preferences[SHOW_CARD_BOOKMARK_COUNT] ?: false,
        detailSectionOrder = decodeStringList(preferences[DETAIL_SECTION_ORDER_JSON]).ifEmpty { DEFAULT_DETAIL_SECTION_ORDER },
        skipConfirmOnDetailSave = preferences[SKIP_CONFIRM_ON_DETAIL_SAVE] ?: false,
        showAiBadge = preferences[SHOW_AI_BADGE] ?: true,
        showR18Badge = preferences[SHOW_R18_BADGE] ?: true,
        showRelatedR18 = preferences[SHOW_RELATED_R18] ?: true,
        showMutedInSearch = preferences[SHOW_MUTED_IN_SEARCH] ?: false,
        showCardBookmarkButton = preferences[SHOW_CARD_BOOKMARK_BUTTON] ?: true,
        doubleTapToBookmark = preferences[DOUBLE_TAP_TO_BOOKMARK] ?: false,
        hideAiWorks = preferences[HIDE_AI_WORKS] ?: false,
        followOnLike = preferences[FOLLOW_ON_LIKE] ?: false,
        privateBookmarkDefault = preferences[PRIVATE_BOOKMARK_DEFAULT] ?: false,
        autoDownloadOnBookmark = preferences[AUTO_DOWNLOAD_ON_BOOKMARK] ?: false,
        autoBookmarkOnDownload = preferences[AUTO_BOOKMARK_ON_DOWNLOAD] ?: false,
        duplicateSaveMode = preferences[DUPLICATE_SAVE_MODE] ?: "skip",
        downloadFolderByArtist = preferences[DOWNLOAD_FOLDER_BY_ARTIST] ?: true,
        downloadFolderByWork = preferences[DOWNLOAD_FOLDER_BY_WORK] ?: true,
        autoTagOnBookmark = preferences[AUTO_TAG_ON_BOOKMARK] ?: false,
        ugoiraSaveFormat = preferences[UGOIRA_SAVE_FORMAT] ?: "mp4",
        simultaneousDownloads = preferences[SIMULTANEOUS_DOWNLOADS] ?: 2,
        offlineWifiOnly = preferences[OFFLINE_WIFI_ONLY] ?: true,
        offlineStorageLimitBytes = preferences[OFFLINE_STORAGE_LIMIT_BYTES] ?: DEFAULT_OFFLINE_STORAGE_LIMIT_BYTES,
        feedPreviewQuality = preferences[FEED_PREVIEW_QUALITY] ?: "low",
        illustDetailQuality = preferences[ILLUST_DETAIL_QUALITY] ?: "medium",
        mangaDetailQuality = preferences[MANGA_DETAIL_QUALITY] ?: "low",
        fullscreenQuality = preferences[FULLSCREEN_QUALITY] ?: "high",
        mangaReaderMode = preferences[MANGA_READER_MODE] ?: "paged",
        smartCacheEnabled = preferences[SMART_CACHE_ENABLED] ?: false,
        smartCacheWifiOnly = preferences[SMART_CACHE_WIFI_ONLY] ?: true,
        smartCacheItemCount = preferences[SMART_CACHE_ITEM_COUNT] ?: 12,
        imageCacheSizeMb = preferences[IMAGE_CACHE_SIZE_MB] ?: 300,
        startupScreen = preferences[STARTUP_SCREEN] ?: "home",
        shortsFeedEnabled = preferences[SHORTS_FEED_ENABLED] ?: false,
        disableHorizontalSwipeInShortsFeed = preferences[DISABLE_HORIZONTAL_SWIPE_IN_SHORTS_FEED] ?: false,
        hideHomeNovelButton = preferences[HIDE_HOME_NOVEL_BUTTON] ?: true,
        verticalColumnCount = preferences[VERTICAL_COLUMN_COUNT] ?: 2,
        horizontalColumnCount = preferences[HORIZONTAL_COLUMN_COUNT] ?: 4,
        relatedIllustColumnCount = preferences[RELATED_ILLUST_COLUMN_COUNT] ?: 3,
        pixivNetworkMode = preferences[PIXIV_NETWORK_MODE] ?: "standard",
        pixivImageProxyBaseUrl = normalizePixivImageProxyBaseUrl(preferences[PIXIV_IMAGE_PROXY_BASE_URL].orEmpty()),
        mutedIllusts = if (isStartup) emptyList() else decodeLongList(preferences[MUTED_ILLUSTS_JSON]),
        mutedUsers = if (isStartup) emptyList() else decodeLongList(preferences[MUTED_USERS_JSON]),
        mutedTags = if (isStartup) emptyList() else decodeStringList(preferences[MUTED_TAGS_JSON]),
        mutedTagPatterns = if (isStartup) emptyList() else decodeStringList(preferences[MUTED_TAG_PATTERNS_JSON]),
        mutedTagCombos = if (isStartup) emptyList() else decodeStringList(preferences[MUTED_TAG_COMBOS_JSON]),
        bookmarkTagPickerSummaryHidden = preferences[BOOKMARK_TAG_PICKER_SUMMARY_HIDDEN] ?: false,
        seenFeedIllusts = if (isStartup) emptyList() else decodeLongList(preferences[SEEN_FEED_ILLUSTS_JSON]),
        wallpaperPlaylistEnabled = preferences[WALLPAPER_PLAYLIST_ENABLED] ?: false,
        liveWallpaperSource = preferences[LIVE_WALLPAPER_SOURCE] ?: "all",
        liveWallpaperSourceFolder = preferences[LIVE_WALLPAPER_SOURCE_FOLDER].orEmpty(),
        liveWallpaperChangeMode = preferences[LIVE_WALLPAPER_CHANGE_MODE] ?: "screen",
        liveWallpaperIntervalMinutes = (preferences[LIVE_WALLPAPER_INTERVAL_MINUTES] ?: 60).coerceIn(15, 1440),
        liveWallpaperOrder = preferences[LIVE_WALLPAPER_ORDER] ?: "random",
        liveWallpaperScaleMode = preferences[LIVE_WALLPAPER_SCALE_MODE] ?: "cover",
        liveWallpaperBackground = preferences[LIVE_WALLPAPER_BACKGROUND] ?: "black",
        liveWallpaperCrossfade = preferences[LIVE_WALLPAPER_CROSSFADE] ?: true,
        liveWallpaperExcludeSensitive = preferences[LIVE_WALLPAPER_EXCLUDE_SENSITIVE] ?: true,
        accounts = accounts,
        activeAccountIndex = preferences[ACTIVE_ACCOUNT_INDEX] ?: -1,
        privacyModeEnabled = preferences[PRIVACY_MODE_ENABLED] ?: false,
        privacyModeAutoLockTiming = preferences[PRIVACY_MODE_AUTO_LOCK_TIMING] ?: "immediate",
        hideRecents = preferences[HIDE_RECENTS] ?: true,
        hideNotifications = preferences[HIDE_NOTIFICATIONS] ?: false,
        dummyAppName = preferences[DUMMY_APP_NAME].orEmpty(),
        dummyIconVariant = preferences[DUMMY_ICON_VARIANT] ?: "ic_launcher_dummy",
        sendTelemetry = preferences[SEND_TELEMETRY] ?: false,
        autoDetectClipboard = preferences[AUTO_DETECT_CLIPBOARD] ?: false,
        updateInstallMethod = preferences[UPDATE_INSTALL_METHOD] ?: "standard_apk",
        autoCheckUpdateOnStartup = preferences[AUTO_CHECK_UPDATE_ON_STARTUP] ?: false,
        includePrereleaseUpdates = preferences[INCLUDE_PRERELEASE_UPDATES] ?: false,
        notifyNewVersion = preferences[NOTIFY_NEW_VERSION] ?: true,
        autoDownloadUpdates = preferences[AUTO_DOWNLOAD_UPDATES] ?: false,
        autoDownloadWifiOnly = preferences[AUTO_DOWNLOAD_WIFI_ONLY] ?: true,
        checkUpdatesInBackground = preferences[CHECK_UPDATES_IN_BACKGROUND] ?: true,
        lastSeenAppVersionCode = preferences[LAST_SEEN_APP_VERSION_CODE] ?: 0,
        discordRpcEnabled = preferences[DISCORD_RPC_ENABLED] ?: false,
        discordApplicationId = preferences[DISCORD_APPLICATION_ID] ?: "1544652855233744926",
        discordRpcShowArtworkDetails = preferences[DISCORD_RPC_SHOW_ARTWORK_DETAILS] ?: false,
        discordRpcShowButtons = preferences[DISCORD_RPC_SHOW_BUTTONS] ?: true,
        discordRpcShowLogs = preferences[DISCORD_RPC_SHOW_LOGS] ?: false,
        novelFontSize = preferences[NOVEL_FONT_SIZE] ?: 17f,
        novelLineSpacing = preferences[NOVEL_LINE_SPACING] ?: "normal",
        novelTheme = preferences[NOVEL_THEME] ?: "system",
        novelLayoutMode = preferences[NOVEL_LAYOUT_MODE] ?: "paged",
        novelProgress = decodeNovelProgress(preferences[NOVEL_PROGRESS_RECORDS]),
        novelFontFamily = preferences[NOVEL_FONT_FAMILY] ?: "system",
        novelTtsSpeechRate = preferences[NOVEL_TTS_SPEECH_RATE] ?: 1.0f,
        novelTtsPitch = preferences[NOVEL_TTS_PITCH] ?: 1.0f,
        novelTtsVoiceName = preferences[NOVEL_TTS_VOICE_NAME].orEmpty(),
        novelTtsSkipSymbols = preferences[NOVEL_TTS_SKIP_SYMBOLS] ?: true,
        novelTtsCustomDictionary = decodeStringMap(preferences[NOVEL_TTS_CUSTOM_DICTIONARY]),
        internalProxyEnabled = preferences[INTERNAL_PROXY_ENABLED] ?: false,
        internalProxyType = preferences[INTERNAL_PROXY_TYPE] ?: "HTTP",
        internalProxyHost = preferences[INTERNAL_PROXY_HOST].orEmpty(),
        internalProxyPort = preferences[INTERNAL_PROXY_PORT] ?: 8080,
        internalProxyBypassHosts = preferences[INTERNAL_PROXY_BYPASS_HOSTS] ?: "localhost, 127.0.0.1",
        dohProvider = preferences[DOH_PROVIDER] ?: "system",
        dohCustomUrl = preferences[DOH_CUSTOM_URL].orEmpty(),
        dynamicAmbientViewerEnabled = preferences[DYNAMIC_AMBIENT_VIEWER_ENABLED] ?: true,
        imageViewerSwipeToDismissEnabled = preferences[IMAGE_VIEWER_SWIPE_TO_DISMISS_ENABLED] ?: true,
        quickPeekEnabled = preferences[QUICK_PEEK_ENABLED] ?: true,
        gridPinchToZoom = preferences[GRID_PINCH_TO_ZOOM] ?: true,
        quickPeekSharedElementTransition = preferences[QUICK_PEEK_SHARED_ELEMENT_TRANSITION] ?: true,
        embedMetadata = preferences[EMBED_METADATA] ?: true,
        ugoiraAutoPlay = preferences[UGOIRA_AUTO_PLAY] ?: true,
        commandPaletteEnabled = preferences[COMMAND_PALETTE_ENABLED] ?: true,
        wideColorGamutEnabled = preferences[WIDE_COLOR_GAMUT] ?: true,
        featureFlags = decodeFeatureFlags(preferences[FEATURE_FLAGS_JSON]),
    )
}

internal suspend fun readDataStorePreferences(dataStore: DataStore<Preferences>): Preferences =
    withContext(Dispatchers.IO) {
        dataStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }.first()
    }

internal suspend fun writeDataStorePreferences(
    dataStore: DataStore<Preferences>,
    settings: AppSettings,
) {
    dataStore.edit { preferences ->
        writeToDataStore(preferences, settings)
    }
}

private fun SharedPreferences.getSafeString(
    key: String,
    default: String,
): String = getString(key, default) ?: default

private fun SharedPreferences.getLongList(key: String): List<Long> =
    getString(key, "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }

private fun SharedPreferences.getNonEmptyStringList(key: String): List<String> =
    getString(key, "").orEmpty().split(",").filter { it.isNotBlank() }

internal fun readFromSharedPreferences(preferences: SharedPreferences): AppSettings =
    AppSettings(
        refreshToken = preferences.getString(KEY_REFRESH_TOKEN, "").orEmpty(),
        discordToken = preferences.getString(KEY_DISCORD_TOKEN, "").orEmpty(),
        bookmarkUserId = preferences.getLong(KEY_BOOKMARK_USER_ID, 0L).takeIf { it > 0L },
        appLanguage = preferences.getSafeString(KEY_APP_LANGUAGE, "system"),
        appFont = preferences.getSafeString(KEY_APP_FONT, "system"),
        themeMode = preferences.getSafeString(KEY_THEME_MODE, "system"),
        useDynamicColor = preferences.getBoolean(KEY_USE_DYNAMIC_COLOR, true),
        seedColor = preferences.getLong(KEY_SEED_COLOR, 0xFF42A5F5L),
        onboardingSetupCompleted = preferences.getBoolean(KEY_ONBOARDING_SETUP_COMPLETED, false),
        browseAsGuest = preferences.getBoolean(KEY_BROWSE_AS_GUEST, false),
        allowR18 = preferences.getBoolean(KEY_ALLOW_R18, true),
        allowR18G = preferences.getBoolean(KEY_ALLOW_R18G, true),
        highQualityImages = preferences.getBoolean(KEY_HIGH_QUALITY, true),
        bookmarkRestrict =
            enumValueOrDefault(
                preferences.getString(KEY_BOOKMARK_RESTRICT, null),
                com.yunfie.illustia.models.Restrict.Public,
            ),
        searchSort = enumValueOrDefault(preferences.getString(KEY_SEARCH_SORT, null), com.yunfie.illustia.models.SearchSort.DateDesc),
        searchTarget =
            enumValueOrDefault(
                preferences.getString(KEY_SEARCH_TARGET, null),
                com.yunfie.illustia.models.SearchTarget.PartialTags,
            ),
        searchWorkType =
            enumValueOrDefault(
                preferences.getString(KEY_SEARCH_WORK_TYPE, null),
                com.yunfie.illustia.models.SearchWorkType.Artworks,
            ),
        searchDuration =
            enumValueOrDefault(
                preferences.getString(KEY_SEARCH_DURATION, null),
                com.yunfie.illustia.models.SearchDuration.All,
            ),
        searchBookmarkFilter =
            enumValueOrDefault(
                preferences.getString(KEY_SEARCH_BOOKMARK_FILTER, null),
                com.yunfie.illustia.models.SearchBookmarkFilter.None,
            ),
        searchAgeRestriction =
            enumValueOrDefault(
                preferences.getString(KEY_SEARCH_AGE_RESTRICTION, null),
                com.yunfie.illustia.models.SearchAgeRestriction.All,
            ),
        searchUsersEnabled = preferences.getBoolean(KEY_SEARCH_USERS_ENABLED, true),
        searchHistory = decodeLegacyStringList(preferences.getString(KEY_SEARCH_HISTORY, "")).take(MAX_SEARCH_HISTORY),
        favoriteTags = decodeLegacyStringList(preferences.getString(KEY_FAVORITE_TAGS, "")),
        saveViewHistory = preferences.getBoolean("saveViewHistory", true),
        saveSearchHistory = preferences.getBoolean("saveSearchHistory", true),
        appLockEnabled = preferences.getBoolean("appLockEnabled", false),
        appLockTiming = preferences.getSafeString("appLockTiming", "launch"),
        biometricEnabled = preferences.getBoolean("biometricEnabled", false),
        appLockFailCount = 0,
        appLockCooldownUntil = 0L,
        viewHistory = decodeHistoryIllusts(preferences.getString(KEY_VIEW_HISTORY, "")).take(MAX_VIEW_HISTORY),
        smoothTransitions = preferences.getBoolean(KEY_SMOOTH_TRANSITIONS, true),
        hapticMode = preferences.getSafeString(KEY_HAPTIC_MODE, "rich"),
        prefetchImages = preferences.getBoolean(KEY_PREFETCH_IMAGES, false),
        autoLoadMore = preferences.getBoolean("autoLoadMore", false),
        notchOptimization = preferences.getBoolean("notchOptimization", true),
        confirmOnLongPressSave = preferences.getBoolean("confirmOnLongPressSave", true),
        doubleBackToExit = preferences.getBoolean("doubleBackToExit", false),
        swipeToSwitchWorks = preferences.getBoolean("swipeToSwitchWorks", true),
        secureWindow = preferences.getBoolean("secureWindow", false),
        appIconVariant = preferences.getSafeString("appIconVariant", "default"),
        navigationOrder = decodeStringList(preferences.getString("navigationOrder", null)).ifEmpty { DEFAULT_NAVIGATION_ORDER },
        hiddenNavigationTabs = decodeStringList(preferences.getString("hiddenNavigationTabs", null)),
        navigationStyle = preferences.getSafeString("navigationStyle", "standard"),
        artworkThemeEnabled = preferences.getBoolean("artworkThemeEnabled", false),
        showCardTitle = preferences.getBoolean("showCardTitle", true),
        showCardArtist = preferences.getBoolean("showCardArtist", true),
        showCardTags = preferences.getBoolean("showCardTags", false),
        showCardBookmarkCount = preferences.getBoolean("showCardBookmarkCount", false),
        detailSectionOrder = decodeStringList(preferences.getString("detailSectionOrder", null)).ifEmpty { DEFAULT_DETAIL_SECTION_ORDER },
        skipConfirmOnDetailSave = preferences.getBoolean("skipConfirmOnDetailSave", false),
        showAiBadge = preferences.getBoolean("showAiBadge", true),
        showR18Badge = preferences.getBoolean("showR18Badge", true),
        showRelatedR18 = preferences.getBoolean("showRelatedR18", true),
        showMutedInSearch = preferences.getBoolean("showMutedInSearch", false),
        showCardBookmarkButton = preferences.getBoolean("showCardBookmarkButton", true),
        doubleTapToBookmark = preferences.getBoolean("doubleTapToBookmark", false),
        hideAiWorks = preferences.getBoolean("hideAiWorks", false),
        followOnLike = preferences.getBoolean("followOnLike", false),
        privateBookmarkDefault = preferences.getBoolean("privateBookmarkDefault", false),
        autoDownloadOnBookmark = preferences.getBoolean("autoDownloadOnBookmark", false),
        autoBookmarkOnDownload = preferences.getBoolean("autoBookmarkOnDownload", false),
        duplicateSaveMode = preferences.getSafeString(KEY_DUPLICATE_SAVE_MODE, "skip"),
        downloadFolderByArtist = preferences.getBoolean("downloadFolderByArtist", true),
        downloadFolderByWork = preferences.getBoolean("downloadFolderByWork", true),
        autoTagOnBookmark = preferences.getBoolean("autoTagOnBookmark", false),
        ugoiraSaveFormat = preferences.getSafeString("ugoiraSaveFormat", "mp4"),
        simultaneousDownloads = preferences.getInt("simultaneousDownloads", 2),
        offlineWifiOnly = preferences.getBoolean("offlineWifiOnly", true),
        offlineStorageLimitBytes = preferences.getLong("offlineStorageLimitBytes", DEFAULT_OFFLINE_STORAGE_LIMIT_BYTES),
        feedPreviewQuality = preferences.getSafeString("feedPreviewQuality", "low"),
        illustDetailQuality = preferences.getSafeString("illustDetailQuality", "medium"),
        mangaDetailQuality = preferences.getSafeString("mangaDetailQuality", "low"),
        fullscreenQuality = preferences.getSafeString("fullscreenQuality", "high"),
        startupScreen = preferences.getSafeString("startupScreen", "home"),
        shortsFeedEnabled = preferences.getBoolean("shortsFeedEnabled", false),
        disableHorizontalSwipeInShortsFeed = preferences.getBoolean("disableHorizontalSwipeInShortsFeed", false),
        hideHomeNovelButton = preferences.getBoolean(KEY_HIDE_HOME_NOVEL_BUTTON, true),
        verticalColumnCount = preferences.getInt("verticalColumnCount", 2),
        horizontalColumnCount = preferences.getInt("horizontalColumnCount", 4),
        relatedIllustColumnCount = preferences.getInt("relatedIllustColumnCount", DEFAULT_RELATED_ILLUST_COLUMN_COUNT),
        pixivNetworkMode = preferences.getSafeString(KEY_PIXIV_NETWORK_MODE, "standard"),
        pixivImageProxyBaseUrl = normalizePixivImageProxyBaseUrl(preferences.getString(KEY_PIXIV_IMAGE_PROXY_BASE_URL, "").orEmpty()),
        mutedIllusts = preferences.getLongList("mutedIllusts"),
        mutedUsers = preferences.getLongList("mutedUsers"),
        mutedTags = preferences.getNonEmptyStringList("mutedTags"),
        mutedTagPatterns = preferences.getNonEmptyStringList("mutedTagPatterns"),
        mutedTagCombos = preferences.getNonEmptyStringList("mutedTagCombos"),
        bookmarkTagPickerSummaryHidden = preferences.getBoolean("bookmarkTagPickerSummaryHidden", false),
        seenFeedIllusts = preferences.getLongList("seenFeedIllusts"),
        accounts = decodeAccounts(preferences.getString(KEY_ACCOUNTS, "").orEmpty()),
        activeAccountIndex = preferences.getInt(KEY_ACTIVE_ACCOUNT_INDEX, -1),
        privacyModeEnabled = false,
        privacyModeAutoLockTiming = "immediate",
        hideRecents = true,
        hideNotifications = false,
        dummyAppName = "",
        dummyIconVariant = "ic_launcher_dummy",
        sendTelemetry = false,
        internalProxyEnabled = preferences.getBoolean(KEY_INTERNAL_PROXY_ENABLED, false),
        internalProxyType = preferences.getSafeString(KEY_INTERNAL_PROXY_TYPE, "HTTP"),
        internalProxyHost = preferences.getString(KEY_INTERNAL_PROXY_HOST, "").orEmpty(),
        internalProxyPort = preferences.getInt(KEY_INTERNAL_PROXY_PORT, DEFAULT_INTERNAL_PROXY_PORT),
        internalProxyBypassHosts = preferences.getString(KEY_INTERNAL_PROXY_BYPASS_HOSTS, "localhost, 127.0.0.1").orEmpty(),
        dohProvider = preferences.getSafeString(KEY_DOH_PROVIDER, "system"),
        dohCustomUrl = preferences.getString(KEY_DOH_CUSTOM_URL, "").orEmpty(),
        dynamicAmbientViewerEnabled = preferences.getBoolean(KEY_DYNAMIC_AMBIENT_VIEWER_ENABLED, true),
        imageViewerSwipeToDismissEnabled = preferences.getBoolean(KEY_IMAGE_VIEWER_SWIPE_TO_DISMISS_ENABLED, true),
        quickPeekEnabled = preferences.getBoolean(KEY_QUICK_PEEK_ENABLED, true),
        gridPinchToZoom = preferences.getBoolean(KEY_GRID_PINCH_TO_ZOOM, true),
        quickPeekSharedElementTransition = preferences.getBoolean(KEY_QUICK_PEEK_SHARED_ELEMENT_TRANSITION, true),
        embedMetadata = preferences.getBoolean(KEY_EMBED_METADATA, true),
        ugoiraAutoPlay = preferences.getBoolean(KEY_UGOIRA_AUTO_PLAY, true),
        commandPaletteEnabled = preferences.getBoolean(KEY_COMMAND_PALETTE_ENABLED, true),
        wideColorGamutEnabled = preferences.getBoolean(KEY_WIDE_COLOR_GAMUT, true),
        featureFlags = decodeFeatureFlags(preferences.getString("featureFlags", null)),
    )

internal fun readCollectionsFromDataStore(
    preferences: Preferences,
    sensitivePreferences: SharedPreferences,
): AppSettings =
    AppSettings(
        refreshToken = sensitivePreferences.getString(KEY_REFRESH_TOKEN, "").orEmpty(),
        searchHistory = decodeStringList(preferences[SEARCH_HISTORY_JSON]).take(MAX_SEARCH_HISTORY),
        favoriteTags = decodeStringList(preferences[FAVORITE_TAGS_JSON]),
        viewHistory = decodeHistoryIllusts(preferences[VIEW_HISTORY_JSON]).take(MAX_VIEW_HISTORY),
        accounts = decodeAccounts(sensitivePreferences.getString(KEY_ACCOUNTS, "").orEmpty()),
    )

internal fun writeToDataStore(
    preferences: MutablePreferences,
    settings: AppSettings,
) {
    preferences[SETTINGS_VERSION] = CURRENT_SETTINGS_VERSION
    settings.bookmarkUserId?.let { preferences[BOOKMARK_USER_ID] = it } ?: preferences.remove(BOOKMARK_USER_ID)
    preferences[APP_LANGUAGE] = settings.appLanguage
    preferences[APP_FONT] = settings.appFont
    preferences[THEME_MODE] = settings.themeMode
    preferences[USE_DYNAMIC_COLOR] = settings.useDynamicColor
    preferences[SEED_COLOR] = settings.seedColor
    preferences[ONBOARDING_SETUP_COMPLETED] = settings.onboardingSetupCompleted
    preferences[BROWSE_AS_GUEST] = settings.browseAsGuest
    preferences[ALLOW_R18] = settings.allowR18
    preferences[ALLOW_R18G] = settings.allowR18G
    preferences[HIGH_QUALITY_IMAGES] = settings.highQualityImages
    preferences[BOOKMARK_RESTRICT] = settings.bookmarkRestrict.name
    preferences[FOLLOW_RESTRICT] = settings.followRestrict.name
    preferences[SEARCH_SORT] = settings.searchSort.name
    preferences[SEARCH_TARGET] = settings.searchTarget.name
    preferences[SEARCH_WORK_TYPE] = settings.searchWorkType.name
    preferences[SEARCH_DURATION] = settings.searchDuration.name
    preferences[SEARCH_BOOKMARK_FILTER] = settings.searchBookmarkFilter.name
    preferences[SEARCH_AGE_RESTRICTION] = settings.searchAgeRestriction.name
    preferences[SEARCH_USERS_ENABLED] = settings.searchUsersEnabled
    preferences[SAVE_VIEW_HISTORY] = settings.saveViewHistory
    preferences[SAVE_SEARCH_HISTORY] = settings.saveSearchHistory
    preferences[APP_LOCK_ENABLED] = settings.appLockEnabled
    preferences[APP_LOCK_TIMING] = settings.appLockTiming
    preferences[BIOMETRIC_ENABLED] = settings.biometricEnabled
    preferences[APP_LOCK_FAIL_COUNT] = settings.appLockFailCount
    preferences[APP_LOCK_COOLDOWN_UNTIL] = settings.appLockCooldownUntil
    preferences.remove(SEARCH_HISTORY_JSON)
    preferences.remove(FAVORITE_TAGS_JSON)
    preferences.remove(VIEW_HISTORY_JSON)
    preferences[SMOOTH_TRANSITIONS] = settings.smoothTransitions
    preferences[HAPTIC_MODE] = settings.hapticMode
    preferences[PREFETCH_IMAGES] = settings.prefetchImages
    preferences[AUTO_LOAD_MORE] = settings.autoLoadMore
    preferences[NOTCH_OPTIMIZATION] = settings.notchOptimization
    preferences[CONFIRM_ON_LONG_PRESS_SAVE] = settings.confirmOnLongPressSave
    preferences[DOUBLE_BACK_TO_EXIT] = settings.doubleBackToExit
    preferences[SWIPE_TO_SWITCH_WORKS] = settings.swipeToSwitchWorks
    preferences[SECURE_WINDOW] = settings.secureWindow
    preferences[APP_ICON_VARIANT] = settings.appIconVariant
    preferences[NAVIGATION_ORDER_JSON] = encodeStringList(settings.navigationOrder)
    preferences[HIDDEN_NAVIGATION_TABS_JSON] = encodeStringList(settings.hiddenNavigationTabs)
    preferences[NAVIGATION_STYLE] = settings.navigationStyle
    preferences[ARTWORK_THEME_ENABLED] = settings.artworkThemeEnabled
    preferences[SHOW_CARD_TITLE] = settings.showCardTitle
    preferences[SHOW_CARD_ARTIST] = settings.showCardArtist
    preferences[SHOW_CARD_TAGS] = settings.showCardTags
    preferences[SHOW_CARD_BOOKMARK_COUNT] = settings.showCardBookmarkCount
    preferences[DETAIL_SECTION_ORDER_JSON] = encodeStringList(settings.detailSectionOrder)
    preferences[SKIP_CONFIRM_ON_DETAIL_SAVE] = settings.skipConfirmOnDetailSave
    preferences[SHOW_AI_BADGE] = settings.showAiBadge
    preferences[SHOW_R18_BADGE] = settings.showR18Badge
    preferences[SHOW_RELATED_R18] = settings.showRelatedR18
    preferences[SHOW_MUTED_IN_SEARCH] = settings.showMutedInSearch
    preferences[SHOW_CARD_BOOKMARK_BUTTON] = settings.showCardBookmarkButton
    preferences[DOUBLE_TAP_TO_BOOKMARK] = settings.doubleTapToBookmark
    preferences[HIDE_AI_WORKS] = settings.hideAiWorks
    preferences[FOLLOW_ON_LIKE] = settings.followOnLike
    preferences[PRIVATE_BOOKMARK_DEFAULT] = settings.privateBookmarkDefault
    preferences[AUTO_DOWNLOAD_ON_BOOKMARK] = settings.autoDownloadOnBookmark
    preferences[AUTO_BOOKMARK_ON_DOWNLOAD] = settings.autoBookmarkOnDownload
    preferences[DUPLICATE_SAVE_MODE] = settings.duplicateSaveMode
    preferences[DOWNLOAD_FOLDER_BY_ARTIST] = settings.downloadFolderByArtist
    preferences[DOWNLOAD_FOLDER_BY_WORK] = settings.downloadFolderByWork
    preferences[AUTO_TAG_ON_BOOKMARK] = settings.autoTagOnBookmark
    preferences[UGOIRA_SAVE_FORMAT] = settings.ugoiraSaveFormat
    preferences[SIMULTANEOUS_DOWNLOADS] = settings.simultaneousDownloads
    preferences[OFFLINE_WIFI_ONLY] = settings.offlineWifiOnly
    preferences[OFFLINE_STORAGE_LIMIT_BYTES] = settings.offlineStorageLimitBytes
    preferences[FEED_PREVIEW_QUALITY] = settings.feedPreviewQuality
    preferences[ILLUST_DETAIL_QUALITY] = settings.illustDetailQuality
    preferences[MANGA_DETAIL_QUALITY] = settings.mangaDetailQuality
    preferences[FULLSCREEN_QUALITY] = settings.fullscreenQuality
    preferences[MANGA_READER_MODE] = settings.mangaReaderMode
    preferences[SMART_CACHE_ENABLED] = settings.smartCacheEnabled
    preferences[SMART_CACHE_WIFI_ONLY] = settings.smartCacheWifiOnly
    preferences[SMART_CACHE_ITEM_COUNT] = settings.smartCacheItemCount
    preferences[IMAGE_CACHE_SIZE_MB] = settings.imageCacheSizeMb
    preferences[STARTUP_SCREEN] = settings.startupScreen
    preferences[SHORTS_FEED_ENABLED] = settings.shortsFeedEnabled
    preferences[DISABLE_HORIZONTAL_SWIPE_IN_SHORTS_FEED] = settings.disableHorizontalSwipeInShortsFeed
    preferences[HIDE_HOME_NOVEL_BUTTON] = settings.hideHomeNovelButton
    preferences[VERTICAL_COLUMN_COUNT] = settings.verticalColumnCount
    preferences[HORIZONTAL_COLUMN_COUNT] = settings.horizontalColumnCount
    preferences[RELATED_ILLUST_COLUMN_COUNT] = settings.relatedIllustColumnCount
    preferences[PIXIV_NETWORK_MODE] = settings.pixivNetworkMode
    preferences[PIXIV_IMAGE_PROXY_BASE_URL] = settings.pixivImageProxyBaseUrl
    preferences[MUTED_ILLUSTS_JSON] = encodeLongList(settings.mutedIllusts)
    preferences[MUTED_USERS_JSON] = encodeLongList(settings.mutedUsers)
    preferences[MUTED_TAGS_JSON] = encodeStringList(settings.mutedTags)
    preferences[MUTED_TAG_PATTERNS_JSON] = encodeStringList(settings.mutedTagPatterns)
    preferences[MUTED_TAG_COMBOS_JSON] = encodeStringList(settings.mutedTagCombos)
    preferences[BOOKMARK_TAG_PICKER_SUMMARY_HIDDEN] = settings.bookmarkTagPickerSummaryHidden
    preferences[SEEN_FEED_ILLUSTS_JSON] = encodeLongList(settings.seenFeedIllusts)
    preferences[WALLPAPER_PLAYLIST_ENABLED] = settings.wallpaperPlaylistEnabled
    preferences[LIVE_WALLPAPER_SOURCE] = settings.liveWallpaperSource
    preferences[LIVE_WALLPAPER_SOURCE_FOLDER] = settings.liveWallpaperSourceFolder
    preferences[LIVE_WALLPAPER_CHANGE_MODE] = settings.liveWallpaperChangeMode
    preferences[LIVE_WALLPAPER_INTERVAL_MINUTES] = settings.liveWallpaperIntervalMinutes
    preferences[LIVE_WALLPAPER_ORDER] = settings.liveWallpaperOrder
    preferences[LIVE_WALLPAPER_SCALE_MODE] = settings.liveWallpaperScaleMode
    preferences[LIVE_WALLPAPER_BACKGROUND] = settings.liveWallpaperBackground
    preferences[LIVE_WALLPAPER_CROSSFADE] = settings.liveWallpaperCrossfade
    preferences[LIVE_WALLPAPER_EXCLUDE_SENSITIVE] = settings.liveWallpaperExcludeSensitive
    preferences[ACTIVE_ACCOUNT_INDEX] = settings.activeAccountIndex
    preferences[PRIVACY_MODE_ENABLED] = settings.privacyModeEnabled
    preferences[PRIVACY_MODE_AUTO_LOCK_TIMING] = settings.privacyModeAutoLockTiming
    preferences[HIDE_RECENTS] = settings.hideRecents
    preferences[HIDE_NOTIFICATIONS] = settings.hideNotifications
    preferences[DUMMY_APP_NAME] = settings.dummyAppName
    preferences[DUMMY_ICON_VARIANT] = settings.dummyIconVariant
    preferences[SEND_TELEMETRY] = settings.sendTelemetry
    preferences[AUTO_DETECT_CLIPBOARD] = settings.autoDetectClipboard
    preferences[UPDATE_INSTALL_METHOD] = settings.updateInstallMethod
    preferences[AUTO_CHECK_UPDATE_ON_STARTUP] = settings.autoCheckUpdateOnStartup
    preferences[INCLUDE_PRERELEASE_UPDATES] = settings.includePrereleaseUpdates
    preferences[NOTIFY_NEW_VERSION] = settings.notifyNewVersion
    preferences[AUTO_DOWNLOAD_UPDATES] = settings.autoDownloadUpdates
    preferences[AUTO_DOWNLOAD_WIFI_ONLY] = settings.autoDownloadWifiOnly
    preferences[CHECK_UPDATES_IN_BACKGROUND] = settings.checkUpdatesInBackground
    preferences[LAST_SEEN_APP_VERSION_CODE] = settings.lastSeenAppVersionCode
    preferences[DISCORD_RPC_ENABLED] = settings.discordRpcEnabled
    preferences[DISCORD_APPLICATION_ID] = settings.discordApplicationId
    preferences[DISCORD_RPC_SHOW_ARTWORK_DETAILS] = settings.discordRpcShowArtworkDetails
    preferences[DISCORD_RPC_SHOW_BUTTONS] = settings.discordRpcShowButtons
    preferences[DISCORD_RPC_SHOW_LOGS] = settings.discordRpcShowLogs
    preferences[NOVEL_FONT_SIZE] = settings.novelFontSize
    preferences[NOVEL_LINE_SPACING] = settings.novelLineSpacing
    preferences[NOVEL_THEME] = settings.novelTheme
    preferences[NOVEL_LAYOUT_MODE] = settings.novelLayoutMode
    preferences[NOVEL_PROGRESS_RECORDS] = encodeNovelProgress(settings.novelProgress)
    preferences[NOVEL_FONT_FAMILY] = settings.novelFontFamily
    preferences[NOVEL_TTS_SPEECH_RATE] = settings.novelTtsSpeechRate
    preferences[NOVEL_TTS_PITCH] = settings.novelTtsPitch
    preferences[NOVEL_TTS_VOICE_NAME] = settings.novelTtsVoiceName
    preferences[NOVEL_TTS_SKIP_SYMBOLS] = settings.novelTtsSkipSymbols
    preferences[NOVEL_TTS_CUSTOM_DICTIONARY] = encodeStringMap(settings.novelTtsCustomDictionary)
    preferences[INTERNAL_PROXY_ENABLED] = settings.internalProxyEnabled
    preferences[INTERNAL_PROXY_TYPE] = settings.internalProxyType
    preferences[INTERNAL_PROXY_HOST] = settings.internalProxyHost
    preferences[INTERNAL_PROXY_PORT] = settings.internalProxyPort
    preferences[INTERNAL_PROXY_BYPASS_HOSTS] = settings.internalProxyBypassHosts
    preferences[DOH_PROVIDER] = settings.dohProvider
    preferences[DOH_CUSTOM_URL] = settings.dohCustomUrl
    preferences[DYNAMIC_AMBIENT_VIEWER_ENABLED] = settings.dynamicAmbientViewerEnabled
    preferences[IMAGE_VIEWER_SWIPE_TO_DISMISS_ENABLED] = settings.imageViewerSwipeToDismissEnabled
    preferences[QUICK_PEEK_ENABLED] = settings.quickPeekEnabled
    preferences[GRID_PINCH_TO_ZOOM] = settings.gridPinchToZoom
    preferences[QUICK_PEEK_SHARED_ELEMENT_TRANSITION] = settings.quickPeekSharedElementTransition
    preferences[EMBED_METADATA] = settings.embedMetadata
    preferences[UGOIRA_AUTO_PLAY] = settings.ugoiraAutoPlay
    preferences[COMMAND_PALETTE_ENABLED] = settings.commandPaletteEnabled
    preferences[WIDE_COLOR_GAMUT] = settings.wideColorGamutEnabled
    preferences[FEATURE_FLAGS_JSON] = encodeFeatureFlags(settings.featureFlags)
}

internal fun writeSensitiveSettings(
    sensitivePreferences: SharedPreferences,
    settings: AppSettings,
    commit: Boolean = false,
) {
    // Startup placeholder token must never overwrite real stored credentials.
    if (settings.refreshToken == STARTUP_LOGGED_IN_TOKEN) {
        return
    }

    // Preserve the caller's storage policy, including retryable legacy migration when
    // the keystore is unavailable. A concrete-class check would break that path.
    val editor = sensitivePreferences.edit()
    editor.putString(KEY_REFRESH_TOKEN, settings.refreshToken)
    editor.putString(KEY_DISCORD_TOKEN, settings.discordToken)
    editor.putString(KEY_ACCOUNT_TOKENS, encodeAccountTokens(settings.accounts))
    editor.remove(KEY_ACCOUNTS)
    if (commit) {
        if (!editor.commit()) throw IOException("Unable to persist migrated credentials")
    } else {
        editor.apply()
    }
}

@Volatile
private var cachedWideColorGamut: Boolean? = null

internal fun updateWideColorGamutCache(enabled: Boolean) {
    cachedWideColorGamut = enabled
}

internal fun readWideColorGamutSync(context: Context): Boolean {
    cachedWideColorGamut?.let { return it }
    val enabled =
        context.applicationContext
            .getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIDE_COLOR_GAMUT, true)
    cachedWideColorGamut = enabled
    return enabled
}
