package com.yunfie.illustia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.isMutedByTags
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.Restrict
import com.yunfie.illustia.rankingUiState
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_load_more
import com.yunfie.illustia.resources.dialog_reload
import com.yunfie.illustia.resources.nav_ranking
import com.yunfie.illustia.resources.ranking_day
import com.yunfie.illustia.resources.ranking_day_ai
import com.yunfie.illustia.resources.ranking_day_female
import com.yunfie.illustia.resources.ranking_day_male
import com.yunfie.illustia.resources.ranking_month
import com.yunfie.illustia.resources.ranking_week
import com.yunfie.illustia.resources.ranking_week_rookie
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.ui.app.AppTab
import com.yunfie.illustia.ui.app.LocalTabUiState
import com.yunfie.illustia.ui.components.AppHapticEffect
import com.yunfie.illustia.ui.components.AppSegmentedTabRow
import com.yunfie.illustia.ui.components.AppTopAppBar
import com.yunfie.illustia.ui.components.AutoLoadMoreEffect
import com.yunfie.illustia.ui.components.CenteredErrorState
import com.yunfie.illustia.ui.components.EmptyState
import com.yunfie.illustia.ui.components.IllustCard
import com.yunfie.illustia.ui.components.IllustCardSkeleton
import com.yunfie.illustia.ui.components.LoadingIndicator
import com.yunfie.illustia.ui.components.LocalScrollHeaderInset
import com.yunfie.illustia.ui.components.OfflineCachedChip
import com.yunfie.illustia.ui.components.PrefetchIllustGridImages
import com.yunfie.illustia.ui.components.ScrollBlurScaffold
import com.yunfie.illustia.ui.components.ScrollablePullToRefresh
import com.yunfie.illustia.ui.components.StateBanner
import com.yunfie.illustia.ui.components.adaptiveIllustColumns
import com.yunfie.illustia.ui.components.adaptiveMainNavigationContentPadding
import com.yunfie.illustia.ui.components.animatedGridPlacement
import com.yunfie.illustia.ui.components.collectAsStateWithLifecycle
import com.yunfie.illustia.ui.components.onTopBarTap
import com.yunfie.illustia.ui.components.overlayActionButtonColors
import com.yunfie.illustia.ui.components.rememberHapticFeedbackAction
import com.yunfie.illustia.ui.components.rememberIllustSkeletonShimmer
import com.yunfie.illustia.ui.components.smoothScrollToTop
import com.yunfie.illustia.ui.screens.ranking.RankingActions
import com.yunfie.illustia.ui.scroll.ScrollStateKeys
import com.yunfie.illustia.ui.scroll.ScrollStateRegistry
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.absoluteValue
import androidx.compose.foundation.lazy.grid.items as gridItems

@Composable
fun RankingScreen(
    items: List<Illust>,
    loadState: LoadState,
    nextUrl: String?,
    mode: String,
    settings: AppSettings,
    viewModel: RankingActions,
) {
    val modes =
        remember {
            listOf("day", "day_male", "day_female", "week", "month", "week_rookie", "day_ai")
        }
    val coroutineScope = rememberCoroutineScope()
    val performHaptic = rememberHapticFeedbackAction()
    val currentIndex = modes.indexOf(mode).coerceAtLeast(0)
    val pagerState =
        rememberPagerState(
            initialPage = currentIndex,
            pageCount = { modes.size },
        )
    val latestMode by rememberUpdatedState(mode)
    val uiState by viewModel.rankingIllustiaState.collectAsStateWithLifecycle()
    val rankingState = uiState.rankingUiState

    // Commit a ranking change only after the swipe/scroll animation settles. This
    // avoids loading every intermediate tab when jumping across several modes.
    LaunchedEffect(pagerState) {
        snapshotFlow { if (pagerState.isScrollInProgress) -1 else pagerState.settledPage }
            .filter { it >= 0 }
            .distinctUntilChanged()
            .collect { page ->
                val newMode = modes.getOrNull(page) ?: return@collect
                if (newMode != latestMode) viewModel.selectRankingMode(newMode)
            }
    }

    // Keep the pager aligned if the mode is restored or changed externally.
    LaunchedEffect(mode) {
        val modeIndex = modes.indexOf(mode).coerceAtLeast(0)
        if (!pagerState.isScrollInProgress && pagerState.settledPage != modeIndex) {
            pagerState.animateScrollToPage(modeIndex)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadRankingModeIfNeeded(mode)
    }

    val scheme = MiuixTheme.colorScheme
    val scrollBehavior = MiuixScrollBehavior()

    val tabUiState = LocalTabUiState.current
    LaunchedEffect(viewModel) {
        tabUiState.scrollToTopRequests.collect { tab ->
            if (tab == AppTab.Ranking) {
                val currentMode = modes.getOrNull(pagerState.currentPage)
                if (currentMode != null) {
                    ScrollStateRegistry.shared.grid(ScrollStateKeys.ranking(currentMode)).smoothScrollToTop(scrollBehavior)
                }
            }
        }
    }

    ScrollBlurScaffold(
        modifier =
            Modifier
                .fillMaxSize()
                .background(scheme.surface),
        enabled = settings.isFeatureEnabled(FeatureFlag.TopScrollBlur),
        scrollBehavior = scrollBehavior,
        header = {
            AppTopAppBar(
                color = if (settings.isFeatureEnabled(FeatureFlag.TopScrollBlur)) Color.Transparent else MiuixTheme.colorScheme.surface,
                title = stringResource(Res.string.nav_ranking),
                largeTitle = stringResource(Res.string.nav_ranking),
                scrollBehavior = scrollBehavior,
                modifier =
                    Modifier.onTopBarTap(
                        navIconWidth = 0.dp,
                        actionsWidth = 56.dp,
                        hasBottomContent = true,
                    ) {
                        performHaptic(AppHapticEffect.Click)
                        coroutineScope.launch {
                            val currentMode = modes.getOrNull(pagerState.currentPage)
                            if (currentMode != null) {
                                ScrollStateRegistry.shared.grid(ScrollStateKeys.ranking(currentMode)).smoothScrollToTop(scrollBehavior)
                            }
                        }
                    },
                actions = {
                    IconButton(
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        onClick = { viewModel.refreshRanking(modes[pagerState.targetPage], false) },
                    ) {
                        Icon(MiuixIcons.Refresh, contentDescription = stringResource(Res.string.dialog_reload))
                    }
                },
                bottomContent = {
                    val tabs =
                        remember {
                            listOf(
                                Res.string.ranking_day,
                                Res.string.ranking_day_male,
                                Res.string.ranking_day_female,
                                Res.string.ranking_week,
                                Res.string.ranking_month,
                                Res.string.ranking_week_rookie,
                                Res.string.ranking_day_ai,
                            )
                        }
                    val tabTitles = tabs.map { stringResource(it) }
                    val onTabSelected: (Int) -> Unit =
                        remember(modes) {
                            { index ->
                                val targetMode = modes.getOrNull(index)
                                if (targetMode != null) {
                                    if (index != pagerState.currentPage) {
                                        performHaptic(com.yunfie.illustia.ui.components.AppHapticEffect.Toggle)
                                        coroutineScope.launch { pagerState.animateScrollToPage(index) }
                                    } else {
                                        performHaptic(com.yunfie.illustia.ui.components.AppHapticEffect.Click)
                                        coroutineScope.launch {
                                            ScrollStateRegistry.shared
                                                .grid(ScrollStateKeys.ranking(targetMode))
                                                .smoothScrollToTop(scrollBehavior)
                                        }
                                    }
                                }
                            }
                        }
                    RankingTabRow(
                        pagerState = pagerState,
                        tabs = tabTitles,
                        onTabSelected = onTabSelected,
                        isBlurEnabled = settings.isFeatureEnabled(FeatureFlag.TopScrollBlur),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    )
                },
            )
        },
    ) {
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            color = scheme.surface,
        ) {
            var visitedPages by remember { mutableStateOf(setOf(pagerState.currentPage)) }
            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage !in visitedPages) {
                    visitedPages = visitedPages + pagerState.currentPage
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 0,
            ) { page ->
                val isPageActiveOrVisited = page == pagerState.currentPage || page in visitedPages
                if (!isPageActiveOrVisited) {
                    Box(modifier = Modifier.fillMaxSize())
                    return@HorizontalPager
                }

                val pageMode = modes[page]
                val pageItems = rankingState.rankingModeItems[pageMode] ?: if (pageMode == mode) items else emptyList()
                val pageLoadState = rankingState.rankingModeLoadStates[pageMode] ?: if (pageMode == mode) loadState else LoadState.Idle
                val pageNextUrl = rankingState.rankingModeNextUrls[pageMode] ?: if (pageMode == mode) nextUrl else null
                val isModeRefreshing = rankingState.isRankingRefreshing[pageMode] == true
                val isModePaginating = rankingState.isRankingPaginating[pageMode] == true

                LaunchedEffect(pageMode) {
                    viewModel.loadRankingModeIfNeeded(pageMode)
                }

                RankingGridContent(
                    items = pageItems,
                    loadState = pageLoadState,
                    nextUrl = pageNextUrl,
                    mode = pageMode,
                    settings = settings,
                    viewModel = viewModel,
                    isRefreshing = isModeRefreshing,
                    isPaginating = isModePaginating,
                    scrollBehavior = scrollBehavior,
                    modifier =
                        Modifier.graphicsLayer {
                            val pageOffset =
                                (
                                    (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                ).absoluteValue.coerceIn(0f, 1f)
                            alpha = 1f - (pageOffset * 0.22f)
                            scaleX = 1f - (pageOffset * 0.035f)
                            scaleY = 1f - (pageOffset * 0.035f)
                        },
                )
            }
        }
    }
}

@Composable
private fun RankingGridContent(
    items: List<com.yunfie.illustia.models.Illust>,
    loadState: com.yunfie.illustia.models.LoadState,
    nextUrl: String?,
    mode: String,
    settings: com.yunfie.illustia.settings.AppSettings,
    viewModel: RankingActions,
    isRefreshing: Boolean = false,
    isPaginating: Boolean = false,
    scrollBehavior: ScrollBehavior = MiuixScrollBehavior(),
    modifier: Modifier = Modifier,
) {
    val isModeRefreshing = isRefreshing
    val isModePaginating = isPaginating
    val feedHighQuality = settings.useHighQualityFeedImages
    val showAiBadge = remember(settings.showAiBadge) { settings.showAiBadge }
    val gridState = ScrollStateRegistry.shared.grid(ScrollStateKeys.ranking(mode))
    PrefetchIllustGridImages(
        items = items,
        gridState = gridState,
        enabled = settings.prefetchImages,
        highQualityImages = feedHighQuality,
        keyPrefix = "ranking_${mode}_",
    )
    val showInitialSkeletons = items.isEmpty() && loadState == LoadState.Loading
    val showPaginationSkeletons = settings.autoLoadMore && isModePaginating
    val shimmer =
        if (showInitialSkeletons || showPaginationSkeletons) {
            rememberIllustSkeletonShimmer()
        } else {
            null
        }

    AutoLoadMoreEffect(
        gridState = gridState,
        enabled = settings.autoLoadMore,
        nextUrl = nextUrl,
        isLoading = isModePaginating || loadState == LoadState.Loading,
        onLoadMore = { viewModel.loadMoreRanking(mode) },
    )

    val columns = adaptiveIllustColumns(settings)
    ScrollablePullToRefresh(
        isRefreshing = isModeRefreshing,
        onRefresh = { viewModel.refreshRanking(mode, forceRefresh = true) },
        modifier = modifier.fillMaxSize(),
    ) {
        val emptyError = (loadState as? LoadState.Error)?.takeIf { items.isEmpty() }
        if (emptyError != null) {
            CenteredErrorState(
                message = emptyError.message,
                onRetry = { viewModel.refreshRanking(mode, forceRefresh = true) },
            )
            return@ScrollablePullToRefresh
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding =
                PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = LocalScrollHeaderInset.current + 2.dp,
                    bottom = adaptiveMainNavigationContentPadding(),
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (showInitialSkeletons) {
                items(6, key = { "ranking_${mode}_skeleton_$it" }, contentType = { "illust_skeleton" }) {
                    IllustCardSkeleton(shimmerValue = shimmer)
                }
            }

            val isStaleCacheActive =
                settings.isFeatureEnabled(FeatureFlag.OfflineStaleCache) &&
                    items.isNotEmpty() &&
                    loadState is LoadState.Error

            if (isStaleCacheActive) {
                item(key = "ranking_${mode}_offline_chip", span = { GridItemSpan(maxLineSpan) }) {
                    OfflineCachedChip(
                        onRetry = { viewModel.refreshRanking(mode, forceRefresh = true) },
                    )
                }
            } else if (loadState is LoadState.Error) {
                item(key = "ranking_${mode}_error_banner", span = { GridItemSpan(maxLineSpan) }) {
                    StateBanner(loadState, onRetry = { viewModel.refreshRanking(mode, forceRefresh = true) })
                }
            }

            gridItems(items, key = { "ranking_${it.id}" }, contentType = { "illust_card" }) { illust ->
                val illustId = illust.id
                val onBookmark = remember(illust) { { viewModel.toggleBookmarkFromCard(illust) } }
                val onBookmarkLongClick =
                    remember(illust) { { viewModel.openBookmarkTagPicker(illust) } }
                val onClick = remember(illust) { { viewModel.openIllust(illust) } }
                val onLongClick = remember(illustId) { { viewModel.onIllustLongPressById(illustId) } }

                IllustCard(
                    modifier = animatedGridPlacement(),
                    illust = illust,
                    onBookmark = onBookmark,
                    onBookmarkLongClick = onBookmarkLongClick,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    highQualityImages = feedHighQuality,
                    showAiBadge = showAiBadge,
                    isMutedByTag = illust.isMutedByTags(settings),
                )
            }

            if (showPaginationSkeletons) {
                items(
                    count = columns,
                    key = { "ranking_${mode}_paginating_skeleton_$it" },
                    contentType = { "illust_skeleton" },
                ) {
                    IllustCardSkeleton(shimmerValue = shimmer)
                }
            } else if (!settings.autoLoadMore && nextUrl != null) {
                item(key = "ranking_${mode}_load_more_button", span = { GridItemSpan(maxLineSpan) }) {
                    Button(
                        onClick = { viewModel.loadMoreRanking(mode) },
                        enabled = !isModePaginating,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                        colors = overlayActionButtonColors(),
                    ) {
                        if (isModePaginating) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LoadingIndicator(modifier = Modifier.size(16.dp))
                                Text(stringResource(Res.string.action_load_more))
                            }
                        } else {
                            Text(stringResource(Res.string.action_load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankingTabRow(
    pagerState: androidx.compose.foundation.pager.PagerState,
    tabs: List<String>,
    onTabSelected: (Int) -> Unit,
    isBlurEnabled: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val colors =
        if (isBlurEnabled) {
            TabRowDefaults.tabRowColors(
                backgroundColor =
                    if (isDark) {
                        MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
                    } else {
                        MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f)
                    },
                contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                selectedBackgroundColor =
                    if (isDark) {
                        Color.White.copy(alpha = 0.18f)
                    } else {
                        Color.White.copy(alpha = 0.95f)
                    },
                selectedContentColor = MiuixTheme.colorScheme.onSurface,
            )
        } else {
            TabRowDefaults.tabRowColors(
                backgroundColor = MiuixTheme.colorScheme.surfaceContainer,
                contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                selectedBackgroundColor =
                    if (isDark) {
                        Color.White.copy(alpha = 0.16f)
                    } else {
                        Color.White.copy(alpha = 0.92f)
                    },
                selectedContentColor = MiuixTheme.colorScheme.onSurface,
            )
        }
    val borderModifier =
        if (isBlurEnabled) {
            Modifier.squircleBorder(
                width = 0.75.dp,
                color = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                cornerRadius = TabRowDefaults.TabRowWithContourCornerRadius,
            )
        } else {
            Modifier
        }
    AppSegmentedTabRow(
        tabs = tabs,
        selectedTabIndex = pagerState.targetPage.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
        onTabSelected = onTabSelected,
        modifier = modifier.then(borderModifier).pointerHoverIcon(PointerIcon.Hand),
        colors = colors,
        minWidth = 84.dp,
        maxWidth = 140.dp,
    )
}
