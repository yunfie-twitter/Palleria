package com.yunfie.illustia.ui.app

import androidx.navigation3.runtime.NavKey
import com.yunfie.illustia.settings.AppSettings

/**
 * ルート画面のタブ構成とルーティング定義。
 *
 * Android / iOS どちらのホストからも同じナビゲーションを組めるよう、`composeApp` の
 * 共通ソースに置く。`AppTab` 自体も同じパッケージ・同じモジュールにある。
 */

internal val SwipeTabs = listOf(AppTab.Home, AppTab.Search, AppTab.Bookmarks, AppTab.Ranking, AppTab.More)
internal val VisibleTabs = SwipeTabs

fun mainTabs(settings: AppSettings): List<AppTab> {
    val activeTabs =
        listOf(
            AppTab.Home,
            if (settings.shortsFeedEnabled) AppTab.ShortsFeed else AppTab.Search,
            AppTab.Bookmarks,
            AppTab.Ranking,
            AppTab.More,
        )
    val activeById = activeTabs.associateBy(AppTab::id)
    val orderedIds =
        settings.navigationOrder
            .map { id ->
                when {
                    settings.shortsFeedEnabled && id == AppTab.Search.id -> AppTab.ShortsFeed.id
                    !settings.shortsFeedEnabled && id == AppTab.ShortsFeed.id -> AppTab.Search.id
                    else -> id
                }
            }.distinct()
    val preferredTabs = orderedIds.mapNotNull(activeById::get)
    return preferredTabs + activeTabs.filterNot { it in preferredTabs }
}

fun visibleTabs(settings: AppSettings): List<AppTab> {
    val tabs = mainTabs(settings)
    // ゲスト（未ログインで閲覧中）はログイン必須のタブを隠す。
    val guestHidden =
        if (!settings.isLoggedIn && settings.browseAsGuest) {
            setOf(AppTab.Bookmarks.id, AppTab.Novel.id, AppTab.ShortsFeed.id)
        } else {
            emptySet()
        }
    val hidden =
        settings.hiddenNavigationTabs.mapTo(mutableSetOf()) { id ->
            when {
                settings.shortsFeedEnabled && id == AppTab.Search.id -> AppTab.ShortsFeed.id
                !settings.shortsFeedEnabled && id == AppTab.ShortsFeed.id -> AppTab.Search.id
                else -> id
            }
        }
    val visible = tabs.filterNot { it.id in hidden || it.id in guestHidden }
    return if (visible.size >= 2) visible else tabs.take(2)
}

fun startupTabFor(
    value: String,
    tabs: List<AppTab>? = null,
): AppTab {
    val requested =
        when (value) {
            "ranking" -> AppTab.Ranking
            "bookmarks" -> AppTab.Bookmarks
            "search" -> AppTab.Search
            "shorts" -> AppTab.ShortsFeed
            "more" -> AppTab.More
            else -> AppTab.Home
        }
    return requested.takeIf { tabs == null || it in tabs } ?: tabs?.firstOrNull() ?: AppTab.Home
}

sealed interface AppRoute : NavKey {
    data object Main : AppRoute

    data object Search : AppRoute

    data class SearchResults(
        val query: String,
    ) : AppRoute

    data class TagSearch(
        val word: String,
    ) : AppRoute

    data object Onboarding : AppRoute

    data class Detail(
        val illustId: Long,
    ) : AppRoute

    data object ImageViewer : AppRoute

    data object NovelList : AppRoute

    data object NovelReader : AppRoute

    data object Settings : AppRoute

    data object GeneralSettings : AppRoute

    data object ImageSettings : AppRoute

    data object BookmarkSettings : AppRoute

    data object BookmarkTagSort : AppRoute

    data object AccountSettings : AppRoute

    data object AccountLoginMethod : AppRoute

    data object DataSettings : AppRoute

    data object ViewHistory : AppRoute

    data object Notifications : AppRoute

    data object MuteSettings : AppRoute

    data object AppData : AppRoute

    data object DownloadQueue : AppRoute

    data object OfflineLibrary : AppRoute

    data object SavedIllustViewer : AppRoute

    data object About : AppRoute

    data object FavoriteTags : AppRoute

    data object WatchlistSeries : AppRoute

    data class UserProfile(
        val userId: Long,
    ) : AppRoute

    data class UserProfileEdit(
        val userId: Long,
    ) : AppRoute

    data class RelatedUsers(
        val userId: Long,
        val userName: String = "",
    ) : AppRoute

    data object AppLockSetup : AppRoute

    data object AppLockPinEntry : AppRoute

    data object PrivacyModeSettings : AppRoute

    data object FeatureFlags : AppRoute

    data object IllustSeries : AppRoute

    data object UpdateSettings : AppRoute

    data object DiscordSettings : AppRoute

    data object DiscordLogin : AppRoute

    data object WallpaperPlaylistSettings : AppRoute

    data object NavigationSettings : AppRoute

    data object CardCustomizationSettings : AppRoute

    data object DetailSectionSettings : AppRoute

    data object DownloadSettings : AppRoute

    data object NetworkSettings : AppRoute

    data object InternalProxySettings : AppRoute
}

fun shouldLoadUserProfile(
    route: AppRoute.UserProfile,
    activeRoute: NavKey?,
    selectedUserId: Long?,
): Boolean = activeRoute == route && selectedUserId != route.userId
