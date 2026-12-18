package com.yunfie.illustia.ui.scroll

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState

/**
 * タブ切替などで再利用する固定キー。
 * トップレベルに置くことで `ScrollStateRegistry.Keys` の入れ子解決に依存しない。
 */
object ScrollStateKeys {
    const val BOOKMARK_TIMELINE = "bookmark_timeline"
    const val BOOKMARK_MAIN = "bookmark_main"
    const val BOOKMARK_WATCHLIST = "bookmark_watchlist"
    const val BOOKMARK_FOLLOWING = "bookmark_following"
    const val HOME_FEED = "home_feed"
    const val HOME_TIMELINE = "home_timeline"
    const val SEARCH_RESULT = "search_result"
    const val USER_SEARCH_RESULT = "user_search_result"
    const val SEARCH_BROWSE = "search_browse"

    fun userProfile(userId: Long): String = "user_profile_$userId"

    fun userProfileBookmarks(userId: Long): String = "user_profile_bookmarks_$userId"

    fun illustDetail(illustId: Long): String = "illust_detail_$illustId"

    fun ranking(mode: String): String = "ranking_$mode"
}

/**
 * UI レイヤーが所有するスクロール状態の置き場。
 *
 * 以前は `IllustiaViewModel` が `LazyGridState` / `LazyListState` を直接保持していたが、
 * これらは UI 状態であり、ViewModel が `compose.foundation` に依存する唯一の理由だった。
 * ここへ移すことで ViewModel 側はプリミティブな値だけを参照できる。
 */
class ScrollStateRegistry {
    private val cached = LruCache<String, LazyGridState>(MAX_CACHED)
    private val cachedLists = LruCache<String, LazyListState>(MAX_CACHED)

    val cachedGridCount: Int get() = cached.size

    val cachedListCount: Int get() = cachedLists.size

    fun grid(key: String): LazyGridState = cached.get(key) { LazyGridState() }

    fun list(key: String): LazyListState = cachedLists.get(key) { LazyListState() }

    fun clearCached() {
        cached.clear()
        cachedLists.clear()
    }

    companion object {
        const val MAX_CACHED = 16

        /** アプリ全体で共有するスクロール状態。UI レイヤーのみが参照する。 */
        val shared: ScrollStateRegistry by lazy { ScrollStateRegistry() }
    }
}

/** 挿入順を保つ容量制限付きキャッシュ。最古のエントリから追い出す。 */
internal class LruCache<K, V>(
    private val maxSize: Int,
) {
    private val entries = LinkedHashMap<K, V>()

    val size: Int get() = entries.size

    fun get(
        key: K,
        create: () -> V,
    ): V {
        val existing = entries.remove(key)
        if (existing != null) {
            entries[key] = existing
            return existing
        }
        val created = create()
        entries[key] = created
        while (entries.size > maxSize) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
        return created
    }

    fun clear() = entries.clear()
}
