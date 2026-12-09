package com.yunfie.illustia.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.ui.screens.ShortsFeedScreen as SharedShortsFeedScreen

/** ViewModel を [ShortsFeedActions] に橋渡しして共有のショートフィード画面を描く。 */
@Composable
fun ShortsFeedScreen(
    items: List<Illust>,
    loadState: LoadState,
    currentIllustId: Long?,
    viewModel: IllustiaViewModelCore,
    onOpenComments: (Long) -> Unit,
) {
    val actions =
        remember(viewModel) {
            object : ShortsFeedActions {
                override fun refreshShortsFeed(forceRefresh: Boolean) = viewModel.refreshShortsFeed(forceRefresh)

                override fun loadMoreShortsFeed() = viewModel.loadMoreShortsFeed()

                override fun updateShortsFeedCurrentIllust(
                    illustId: Long,
                    dwellMs: Long,
                    swipeSpeed: Double,
                    bookmarked: Boolean,
                ) = viewModel.updateShortsFeedCurrentIllust(illustId, dwellMs, swipeSpeed, bookmarked)

                override fun openIllust(illust: Illust) = viewModel.openIllust(illust)

                override fun onIllustLongPress(illust: Illust) = viewModel.onIllustLongPress(illust)

                override fun toggleBookmark(illust: Illust) {
                    viewModel.toggleBookmark(illust)
                    // まだブックマークしていない（＝これからいいねする）なら関連作品を混ぜる。
                    if (!illust.isBookmarked) {
                        viewModel.recordShortsFeedBookmark(illust)
                        viewModel.mixRelatedIntoShortsFeed(illust)
                    }
                }
            }
        }
    SharedShortsFeedScreen(
        items = items,
        loadState = loadState,
        currentIllustId = currentIllustId,
        actions = actions,
        onOpenComments = onOpenComments,
    )
}
