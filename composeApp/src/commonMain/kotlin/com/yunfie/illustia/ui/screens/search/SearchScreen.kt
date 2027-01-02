package com.yunfie.illustia.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.SearchUiState
import com.yunfie.illustia.data.pixiv.SuggestionStore
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.SearchAgeRestriction
import com.yunfie.illustia.models.SearchBookmarkFilter
import com.yunfie.illustia.models.SearchDuration
import com.yunfie.illustia.models.SearchSort
import com.yunfie.illustia.models.SearchTarget
import com.yunfie.illustia.models.SearchWorkType
import com.yunfie.illustia.models.UserPreview
import com.yunfie.illustia.nativebridge.NativeIntentEvent
import com.yunfie.illustia.nativebridge.NativeIntentRouter
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.search_options
import com.yunfie.illustia.resources.search_tab_illust
import com.yunfie.illustia.resources.search_tab_novel
import com.yunfie.illustia.resources.search_tab_user
import com.yunfie.illustia.searchUiState
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.ui.app.AppTab
import com.yunfie.illustia.ui.app.LocalTabUiState
import com.yunfie.illustia.ui.components.AppHapticEffect
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.components.HeaderIcon
import com.yunfie.illustia.ui.components.IllustGridSkeleton
import com.yunfie.illustia.ui.components.LoadingIndicator
import com.yunfie.illustia.ui.components.LocalBackHandler
import com.yunfie.illustia.ui.components.LocalTransientBackHandler
import com.yunfie.illustia.ui.components.ScrollBlurScaffold
import com.yunfie.illustia.ui.components.adaptiveIllustColumns
import com.yunfie.illustia.ui.components.collectAsStateWithLifecycle
import com.yunfie.illustia.ui.components.rememberHapticFeedbackAction
import com.yunfie.illustia.ui.components.smoothScrollToTop
import com.yunfie.illustia.ui.screens.BrowseArea
import com.yunfie.illustia.ui.screens.NovelCard
import com.yunfie.illustia.ui.screens.NovelCardSkeleton
import com.yunfie.illustia.ui.screens.SearchOptionsSheet
import com.yunfie.illustia.ui.screens.SearchToolbar
import com.yunfie.illustia.ui.scroll.ScrollStateKeys
import com.yunfie.illustia.ui.scroll.ScrollStateRegistry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Background
import top.yukonga.miuix.kmp.icon.extended.Filter
import top.yukonga.miuix.kmp.icon.extended.Import
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Show
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Trim
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import androidx.compose.foundation.lazy.grid.items as gridItems

private val SearchSortOptions = SearchSort.entries.toList()
private val SearchTargetOptions = SearchTarget.entries.toList()
private val SearchDurationOptions = SearchDuration.entries.toList()
private val SearchBookmarkFilterOptions = SearchBookmarkFilter.entries.toList()

@Composable
fun SearchScreen(
    state: SearchUiState,
    actions: SearchActions,
    suggestionStore: SuggestionStore,
    focusRequest: Int = 0,
    onFocusRequestHandled: () -> Unit = {},
    widgetSelectionMode: Boolean = false,
    isResultRoute: Boolean = false,
    onIllustSelected: ((Illust) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onBackFromResults: (() -> Unit)? = null,
    onNavigateToResults: ((String) -> Unit)? = null,
) {
    var searchExpanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(focusRequest) {
        if (focusRequest > 0) searchExpanded = true
    }
    val autocompleteSuggestions by suggestionStore.autoWords.collectAsStateWithLifecycle()

    val isResultMode =
        remember(state.activeSearchWord, isResultRoute, widgetSelectionMode) {
            if (widgetSelectionMode) {
                state.activeSearchWord.isNotBlank()
            } else {
                isResultRoute
            }
        }

    val liveQuery = (if (searchExpanded) state.searchDraft else state.activeSearchWord).trim()
    LaunchedEffect(liveQuery, searchExpanded) {
        if (searchExpanded && liveQuery.isNotEmpty()) {
            suggestionStore.fetch(liveQuery, debounceMillis = 250)
        } else if (!searchExpanded || liveQuery.isEmpty()) {
            suggestionStore.fetch("")
        }
    }

    // 入力中はその語のオートコンプリート候補を優先する。以前はおすすめタグの後ろに
    // 追記して 18 件で打ち切っていたため、おすすめタグが多いと候補が全部切り捨てられて
    // 「入力しても候補が更新されない」ように見えていた。
    val isTypingQuery = searchExpanded && liveQuery.isNotEmpty()
    val suggestions =
        remember(
            state.settings.searchHistory,
            state.recommendedTags,
            autocompleteSuggestions,
            isTypingQuery,
        ) {
            val result = LinkedHashSet<String>(18)
            val history = state.settings.searchHistory
            val historyLimit = minOf(6, history.size)
            for (i in 0 until historyLimit) {
                result.add(history[i])
            }
            if (isTypingQuery) {
                for (word in autocompleteSuggestions) {
                    if (result.size >= 18) break
                    result.add(word)
                }
            }
            for (tag in state.recommendedTags) {
                if (result.size >= 18) break
                result.add(tag)
            }
            if (!isTypingQuery) {
                for (word in autocompleteSuggestions) {
                    if (result.size >= 18) break
                    result.add(word)
                }
            }
            result.toList()
        }

    LaunchedEffect(state.sessionReady, state.settings.refreshToken, state.recommendedTagsFetchedAtMillis) {
        if (state.sessionReady) {
            actions.refreshRecommendedTags(force = false)
        }
    }

    val onClearResults =
        remember(isResultRoute, onBackFromResults, actions) {
            {
                if (isResultRoute) {
                    onBackFromResults?.invoke() ?: actions.clearSearchResults()
                } else {
                    actions.clearSearchResults()
                }
            }
        }
    val onExpandedChange: (Boolean) -> Unit =
        remember(state.activeSearchWord, isResultMode, onClearResults, actions) {
            { expanded ->
                searchExpanded = expanded
                if (!expanded) {
                    if (isResultMode) {
                        actions.updateSearchDraft(state.activeSearchWord)
                    }
                    if (state.activeSearchWord.isBlank()) {
                        onClearResults()
                    }
                }
            }
        }
    val onUpdateDraft: (String) -> Unit = remember(actions) { { actions.updateSearchDraftNow(it) } }
    val onDraftInput: (String) -> Unit = remember(actions) { { actions.updateSearchDraft(it) } }
    val onSubmit: (String) -> Unit =
        remember(onClearResults, onNavigateToResults, actions) {
            { word ->
                val trimmed = word.trim()
                if (trimmed.isBlank()) {
                    onClearResults()
                } else {
                    val nativeEvent = NativeIntentRouter.parseText(trimmed)
                    val isDirectSearchEvent =
                        nativeEvent is NativeIntentEvent.Artwork ||
                            nativeEvent is NativeIntentEvent.User ||
                            nativeEvent is NativeIntentEvent.Tag ||
                            nativeEvent is NativeIntentEvent.Search
                    if (isDirectSearchEvent) {
                        actions.submitSearch(trimmed)
                    } else if (onNavigateToResults != null) {
                        onNavigateToResults.invoke(trimmed)
                    } else {
                        actions.submitSearch(trimmed)
                    }
                }
                // フォーカスを外さないと、折りたたんだ入力欄が再フォーカスで自動展開し、
                // 同じ語を再検索したときに入力欄が再び出てくる。
                focusManager.clearFocus()
                searchExpanded = false
            }
        }
    var lastAutoOpenedArtworkUrl by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.searchDraft) {
        val normalized = state.searchDraft.trim()
        val artworkEvent = NativeIntentRouter.parseText(normalized) as? NativeIntentEvent.Artwork
        if (artworkEvent != null && lastAutoOpenedArtworkUrl != normalized) {
            lastAutoOpenedArtworkUrl = normalized
            onSubmit(normalized)
        } else if (artworkEvent == null) {
            lastAutoOpenedArtworkUrl = null
        }
    }

    val contentMode =
        when {
            searchExpanded -> "suggestions"
            isResultMode -> "results"
            else -> "browse"
        }

    if (searchExpanded) {
        // 検索入力の展開を閉じる「画面内の戻る」は予測型戻る端末でも効かせる必要がある。
        // LocalBackHandler は Android 13+ で登録を無視するため、過渡的な入力欄には
        // LocalTransientBackHandler（常に実体登録）を使い、戻るがルーティングに吸われないようにする。
        (LocalTransientBackHandler.current ?: LocalBackHandler.current)?.Register(enabled = true) {
            focusManager.clearFocus()
            actions.updateSearchDraft(state.activeSearchWord)
            if (state.activeSearchWord.isBlank()) {
                onClearResults()
            }
            searchExpanded = false
        }
    } else if (widgetSelectionMode && isResultMode) {
        BackNavigationHandler(enabled = true) {
            actions.clearSearchResults()
        }
    } else if (onBackFromResults != null) {
        BackNavigationHandler(enabled = true) {
            onBackFromResults()
        }
    } else if (onBack != null) {
        BackNavigationHandler(enabled = true) {
            onBack()
        }
    }

    val scheme = MiuixTheme.colorScheme
    val performHaptic = rememberHapticFeedbackAction()
    val scrollBehavior = MiuixScrollBehavior()
    val tabUiState = LocalTabUiState.current
    LaunchedEffect(actions, isResultRoute, isResultMode, state.searchSelectedTab) {
        if (!isResultRoute) {
            tabUiState.scrollToTopRequests.collect { tab ->
                if (tab == AppTab.Search) {
                    val targetGrid =
                        if (isResultMode) {
                            if (state.searchSelectedTab == 1) {
                                ScrollStateRegistry.shared.grid(ScrollStateKeys.USER_SEARCH_RESULT)
                            } else {
                                ScrollStateRegistry.shared.grid(ScrollStateKeys.SEARCH_RESULT)
                            }
                        } else {
                            ScrollStateRegistry.shared.grid(ScrollStateKeys.SEARCH_BROWSE)
                        }
                    targetGrid.smoothScrollToTop(scrollBehavior)
                }
            }
        }
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = scheme.surface,
    ) {
        ScrollBlurScaffold(
            modifier = Modifier.fillMaxSize(),
            enabled = state.settings.isFeatureEnabled(FeatureFlag.TopScrollBlur) && !isResultMode && !searchExpanded,
            scrollBehavior = scrollBehavior,
            // ラムダを remember で固定する。毎回新しいインスタンスを渡すと
            // ScrollBlurScaffold 内の remember(fraction) { derivedStateOf } が作り直され、
            // スクロール読み取りの隔離が効かなくなる。
            scrollFraction =
                remember(actions) {
                    {
                        val grid = ScrollStateRegistry.shared.grid(ScrollStateKeys.SEARCH_BROWSE)
                        if (grid.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            (grid.firstVisibleItemScrollOffset / 64f).coerceIn(0f, 1f)
                        }
                    }
                },
            header = {
                val hasBackButton = isResultMode || onBack != null
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(
                                start = if (hasBackButton && !searchExpanded) 4.dp else 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 6.dp,
                            ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = hasBackButton && !searchExpanded,
                        enter = fadeIn(tween(200)) + expandHorizontally(),
                        exit = fadeOut(tween(200)) + shrinkHorizontally(),
                    ) {
                        HeaderIcon(
                            MiuixIcons.Back,
                            onClick = {
                                performHaptic(AppHapticEffect.Click)
                                if (isResultMode) {
                                    (onBackFromResults ?: onClearResults).invoke()
                                } else {
                                    onBack?.invoke()
                                }
                            },
                            modifier = Modifier.height(56.dp),
                        )
                    }
                    SearchToolbar(
                        focusRequest = focusRequest,
                        onFocusRequestHandled = onFocusRequestHandled,
                        value =
                            if (searchExpanded) {
                                state.searchDraft
                            } else if (isResultMode) {
                                state.activeSearchWord
                            } else {
                                state.searchDraft
                            },
                        expanded = searchExpanded,
                        suggestions = suggestions,
                        historyCount = state.settings.searchHistory.size,
                        onRemoveHistoryItem = { actions.removeSearchHistoryItem(it) },
                        onExpandedChange = { expanded ->
                            if (expanded && isResultMode && state.searchDraft.isBlank()) {
                                onUpdateDraft(state.activeSearchWord)
                            }
                            onExpandedChange(expanded)
                        },
                        onValueChange = { input ->
                            val isCleanerEnabled = state.settings.isFeatureEnabled(FeatureFlag.TrackingUrlCleaner)
                            val sanitized =
                                com.yunfie.illustia.nativebridge.NativeIntentRouter
                                    .sanitizeSearchInput(input, isCleanerEnabled)
                            onDraftInput(sanitized)
                            // バツ（クリア）で空になったら入力欄へ移す。確定済みの検索語
                            // (activeSearchWord) は変えない。変えると結果ルートが元の語を
                            // 復元してしまい、クリアしたのに文字が戻って見える。
                            if (sanitized.isEmpty() && isResultMode) {
                                onExpandedChange(true)
                            }
                        },
                        onSearch = {
                            val target = state.searchDraft.ifBlank { state.activeSearchWord }
                            onSubmit(target)
                        },
                        onSuggestionClick = {
                            onSubmit(it)
                        },
                        onCancel = {
                            if (isResultMode) {
                                onUpdateDraft(state.activeSearchWord)
                            } else {
                                onUpdateDraft("")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            },
        ) {
            // Content area
            AnimatedContent(
                targetState = contentMode,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                label = "search-mode",
                modifier = Modifier.fillMaxSize(),
            ) { mode ->
                when (mode) {
                    "suggestions" -> {
                        Spacer(Modifier.fillMaxSize())
                    }

                    "results" -> {
                        SearchResultsArea(
                            state = state,
                            actions = actions,
                            widgetSelectionMode = widgetSelectionMode,
                            onIllustSelected = onIllustSelected,
                        )
                    }

                    else -> {
                        BrowseArea(
                            state = state,
                            viewModel = actions,
                            showHeader = true,
                            onIllustSelected = onIllustSelected,
                            onSearch = onSubmit,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultsArea(
    state: SearchUiState,
    actions: SearchActions,
    widgetSelectionMode: Boolean = false,
    onIllustSelected: ((Illust) -> Unit)? = null,
) {
    var showOptionsSheet by rememberSaveable { mutableStateOf(false) }
    val tabIllust = stringResource(Res.string.search_tab_illust)
    val tabNovel = stringResource(Res.string.search_tab_novel)
    val tabUser = stringResource(Res.string.search_tab_user)
    val tabs =
        remember(state.settings.searchUsersEnabled, state.settings.searchWorkType, widgetSelectionMode, tabIllust, tabNovel, tabUser) {
            val workTab = if (state.settings.searchWorkType.isNovel) tabNovel else tabIllust
            if (widgetSelectionMode) {
                listOf(workTab)
            } else if (state.settings.searchUsersEnabled) {
                listOf(workTab, tabUser)
            } else {
                listOf(workTab)
            }
        }
    val initialPage =
        remember(state.activeSearchWord) {
            state.searchSelectedTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        }
    val resultPagerState =
        rememberPagerState(
            initialPage = initialPage,
            pageCount = { tabs.size },
        )
    val coroutineScope = rememberCoroutineScope()
    val selectedResultTab = resultPagerState.currentPage

    LaunchedEffect(selectedResultTab) {
        if (state.searchSelectedTab != selectedResultTab) {
            actions.updateSearchSelectedTab(selectedResultTab)
        }
    }

    LaunchedEffect(state.searchSelectedTab, tabs.size) {
        val targetPage = state.searchSelectedTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        if (resultPagerState.currentPage != targetPage) {
            resultPagerState.scrollToPage(targetPage)
        }
    }

    val performHaptic = rememberHapticFeedbackAction()
    val isSearchFilterActive =
        state.settings.searchSort != SearchSort.DateDesc ||
            state.settings.searchTarget != SearchTarget.PartialTags ||
            state.settings.searchWorkType != SearchWorkType.Artworks ||
            state.settings.searchDuration != SearchDuration.All ||
            state.settings.searchBookmarkFilter != SearchBookmarkFilter.None ||
            state.settings.searchAgeRestriction != SearchAgeRestriction.All ||
            state.settings.hideAiWorks

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TabRowWithContour(
                tabs = tabs,
                selectedTabIndex = selectedResultTab,
                onTabSelected = { index ->
                    if (index != selectedResultTab) {
                        performHaptic(AppHapticEffect.Toggle)
                    }
                    actions.updateSearchSelectedTab(index)
                    coroutineScope.launch { resultPagerState.animateScrollToPage(index) }
                },
                modifier = Modifier.weight(1f).pointerHoverIcon(PointerIcon.Hand),
            )
            Box {
                IconButton(modifier = Modifier.pointerHoverIcon(PointerIcon.Hand), onClick = {
                    performHaptic(AppHapticEffect.Click)
                    showOptionsSheet = true
                }) {
                    Icon(
                        imageVector = MiuixIcons.Filter,
                        contentDescription = stringResource(Res.string.search_options),
                        tint = if (isSearchFilterActive) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground,
                    )
                }
                if (isSearchFilterActive) {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .align(Alignment.TopEnd)
                                .padding(end = 4.dp, top = 4.dp)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.primary),
                    )
                }
            }
        }

        PullToRefresh(
            isRefreshing = state.isSearchRefreshing,
            onRefresh = { actions.submitSearch(state.activeSearchWord, forceRefresh = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            if (
                state.loadState == LoadState.Loading &&
                state.searchItems.isEmpty() &&
                state.searchNovelItems.isEmpty() &&
                state.userSearchItems.isEmpty()
            ) {
                if (state.settings.searchWorkType.isNovel) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                } else {
                    IllustGridSkeleton(columns = adaptiveIllustColumns(state.settings))
                }
            } else {
                HorizontalPager(state = resultPagerState, modifier = Modifier.fillMaxSize()) { page ->
                    SearchResultGrid(
                        page = page,
                        state = state,
                        actions = actions,
                        onIllustSelected = onIllustSelected,
                    )
                }
            }
        }
    }

    SearchOptionsSheet(
        show = showOptionsSheet,
        state = state,
        viewModel = actions,
        onDismiss = { showOptionsSheet = false },
    )
}
