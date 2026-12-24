package com.yunfie.illustia.ui.app

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.NavDisplay.transitionSpec
import androidx.navigation3.ui.NavDisplayTransitionEffects
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.data.IllustiaRepositoryApi
import com.yunfie.illustia.data.pixiv.CommentArtworkType
import com.yunfie.illustia.data.pixiv.IllustSeriesStore
import com.yunfie.illustia.data.pixiv.WatchlistStore
import com.yunfie.illustia.hasResults
import com.yunfie.illustia.isMutedByTags
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.models.Restrict
import com.yunfie.illustia.searchUiState
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.ui.components.LoadingIndicator
import com.yunfie.illustia.ui.components.LocalArtworkTransitionInFlight
import com.yunfie.illustia.ui.components.LocalNavSharedTransitionScope
import com.yunfie.illustia.ui.components.LocalNavigationPrefetchEnabled
import com.yunfie.illustia.ui.components.ProvideEntrySharedTransitionScope
import com.yunfie.illustia.ui.screens.AboutScreen
import com.yunfie.illustia.ui.screens.AccountLoginMethodScreen
import com.yunfie.illustia.ui.screens.AccountSettingsScreen
import com.yunfie.illustia.ui.screens.AppDataScreen
import com.yunfie.illustia.ui.screens.AppLockSetupScreen
import com.yunfie.illustia.ui.screens.BookmarkSettingsScreen
import com.yunfie.illustia.ui.screens.BookmarkTagSortScreen
import com.yunfie.illustia.ui.screens.CardCustomizationSettingsScreen
import com.yunfie.illustia.ui.screens.DetailSectionSettingsScreen
import com.yunfie.illustia.ui.screens.DownloadQueueScreen
import com.yunfie.illustia.ui.screens.DownloadSettingsScreen
import com.yunfie.illustia.ui.screens.FavoriteTagsScreen
import com.yunfie.illustia.ui.screens.FeatureFlagsScreen
import com.yunfie.illustia.ui.screens.GeneralSettingsScreen
import com.yunfie.illustia.ui.screens.IllustDetailScreen
import com.yunfie.illustia.ui.screens.IllustDetailSettings
import com.yunfie.illustia.ui.screens.IllustDetailSkeletonScreen
import com.yunfie.illustia.ui.screens.IllustSeriesScreen
import com.yunfie.illustia.ui.screens.ImageSettingsScreen
import com.yunfie.illustia.ui.screens.ImageViewerScreen
import com.yunfie.illustia.ui.screens.InternalProxySettingsScreen
import com.yunfie.illustia.ui.screens.MuteSettingsScreen
import com.yunfie.illustia.ui.screens.NavigationSettingsScreen
import com.yunfie.illustia.ui.screens.NetworkSettingsScreen
import com.yunfie.illustia.ui.screens.NotificationScreen
import com.yunfie.illustia.ui.screens.NovelScreen
import com.yunfie.illustia.ui.screens.OfflineLibraryScreen
import com.yunfie.illustia.ui.screens.OnboardingScreen
import com.yunfie.illustia.ui.screens.PinSetupScreen
import com.yunfie.illustia.ui.screens.PrivacyModeSettingsScreen
import com.yunfie.illustia.ui.screens.SavedIllustViewerScreen
import com.yunfie.illustia.ui.screens.SearchScreen
import com.yunfie.illustia.ui.screens.SettingsScreen
import com.yunfie.illustia.ui.screens.UpdateSettingsScreen
import com.yunfie.illustia.ui.screens.UserProfileScreen
import com.yunfie.illustia.ui.screens.ViewHistoryScreen
import com.yunfie.illustia.ui.screens.WallpaperPlaylistSettingsScreen
import com.yunfie.illustia.ui.screens.WatchlistSeriesScreen
import com.yunfie.illustia.ui.screens.discord.DiscordLoginScreen
import com.yunfie.illustia.ui.screens.discord.DiscordSettingsScreen
import com.yunfie.illustia.ui.screens.novel.reader.NovelReaderScreen
import com.yunfie.illustia.ui.screens.profile.RelatedUsersScreen
import com.yunfie.illustia.ui.screens.profile.UserProfileEditScreen
import com.yunfie.illustia.ui.screens.profile.UserProfileErrorScreen
import com.yunfie.illustia.ui.screens.profile.UserProfileSkeletonScreen
import com.yunfie.illustia.ui.scroll.ScrollStateKeys
import com.yunfie.illustia.ui.scroll.ScrollStateRegistry
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.yunfie.illustia.ui.screens.search.SearchScreen as SharedSearchScreen
import com.yunfie.illustia.ui.screens.settings.SettingsScreen as SharedSettingsScreen

@Composable
fun AppNavHost(
    appState: IllustiaAppStateBundle,
    searchFocusRequest: Int = 0,
    onSearchFocusHandled: () -> Unit = {},
    viewerRefreshRequest: Int = 0,
    viewModel: IllustiaViewModelCore,
    repository: IllustiaRepositoryApi,
    platformScreens: AppPlatformScreens,
    backStack: MutableList<NavKey>,
    detailSnapshots: Map<Long, DetailEntrySnapshot>,
    searchSnapshots: Map<String, SearchEntrySnapshot> = emptyMap(),
    selectedTab: AppTab,
    pagerState: androidx.compose.foundation.pager.PagerState,
    visitedPages: Set<Int> = emptySet(),
    onPageVisited: (Int) -> Unit = {},
    homeScrollBehavior: ScrollBehavior,
    artworkPopSettling: Boolean = false,
    artworkEnterSettling: Boolean = false,
    showTokenLogin: Boolean,
    onShowTokenLoginChange: (Boolean) -> Unit,
    selectedWatchlistSeriesId: Long?,
    onSelectedWatchlistSeriesIdChange: (Long?) -> Unit,
    selectedCommentTarget: Pair<Long, CommentArtworkType>?,
    onSelectedCommentTargetChange: (Pair<Long, CommentArtworkType>?) -> Unit,
    onNavigate: (AppRoute) -> Unit,
    onPopRoute: () -> Unit,
    onSearchTag: (String) -> Unit,
    onTabSelected: (Int, AppTab) -> Unit,
) {
    val hostServices = LocalAppHostServices.current
    // ページ遷移のスライドは軽量（単なる平行移動）なので、端末性能ではなくユーザー設定だけで
    // 有効/無効を決める。以前はここに supportsRichAnimations() を AND していたため、
    // MEDIUM_LOW 以下の端末では作品ページ・検索結果の遷移が tween(0) になり
    // 「パッと切り替わる」状態になっていた。重い共有要素/ブラーだけを性能ゲートに残す。
    val effectiveSmoothTransitions = appState.settings.smoothTransitions
    val artworkMetadata =
        remember(effectiveSmoothTransitions) {
            artworkPageTransitionMetadata(effectiveSmoothTransitions)
        }
    // Off by default. The experimental shared-element path also needs rich animations, so a device
    // that cannot animate does not pay for the extra lookahead pass.
    val richAnimationsSupported = hostServices.supportsRichAnimations()
    val sharedArtworkTransitionsEnabled =
        appState.settings.isFeatureEnabled(FeatureFlag.SharedElementTransitions) &&
            effectiveSmoothTransitions &&
            richAnimationsSupported
    val entryProvider =
        entryProvider<NavKey> {
            entry(AppRoute.Main) {
                ProvideEntrySharedTransitionScope {
                    MainSurface(
                        onSearchFocusHandled = onSearchFocusHandled,
                        searchFocusRequest = if (backStack.lastOrNull() == AppRoute.Main) searchFocusRequest else 0,
                        appState = appState,
                        viewModel = viewModel,
                        repository = repository,
                        selectedTab = selectedTab,
                        pagerState = pagerState,
                        visitedPages = visitedPages,
                        onPageVisited = onPageVisited,
                        homeScrollBehavior = homeScrollBehavior,
                        onTabSelected = onTabSelected,
                        onSearch = {
                            if (appState.settings.shortsFeedEnabled) {
                                onNavigate(AppRoute.Search)
                            } else {
                                onTabSelected(mainTabs(appState.settings).indexOf(AppTab.Search), AppTab.Search)
                            }
                        },
                        onOpenNovels = {
                            onNavigate(AppRoute.NovelList)
                        },
                        onOpenComments = { illustId ->
                            viewModel.openComments(illustId to CommentArtworkType.ILLUST)
                            onSelectedCommentTargetChange(illustId to CommentArtworkType.ILLUST)
                        },
                        onOpenWatchlistSeries = { seriesId ->
                            onSelectedWatchlistSeriesIdChange(seriesId)
                            onNavigate(AppRoute.IllustSeries)
                        },
                        onOpenBookmarkTagSort = { onNavigate(AppRoute.BookmarkTagSort) },
                        onNavigateToResults = { query ->
                            viewModel.submitSearch(query)
                            onNavigate(AppRoute.SearchResults(query))
                        },
                    )
                }
            }
            entry(
                AppRoute.Search,
                metadata = artworkMetadata,
            ) {
                val isTop = backStack.lastOrNull() == AppRoute.Search
                LaunchedEffect(isTop) {
                    if (isTop) viewModel.clearSearchDraftOnLanding()
                }
                val searchState by viewModel.searchState.collectAsStateWithLifecycle()
                SearchScreen(
                    onFocusRequestHandled = onSearchFocusHandled,
                    focusRequest = if (backStack.lastOrNull() == AppRoute.Search) searchFocusRequest else 0,
                    state = searchState,
                    viewModel = viewModel,
                    repository = repository,
                    isResultRoute = false,
                    onBack = onPopRoute,
                    onNavigateToResults = { query: String ->
                        val normalized = query.trim()
                        viewModel.submitSearch(normalized)
                        onNavigate(AppRoute.SearchResults(normalized))
                    },
                )
            }
            entry<AppRoute.TagSearch>(
                metadata = artworkMetadata,
            ) { route ->
                val query = route.word
                val isTop = backStack.lastOrNull() == route
                var primed by remember(route) { mutableStateOf(false) }
                LaunchedEffect(query, isTop) {
                    if (!isTop || primed) return@LaunchedEffect
                    primed = true
                    if (appState.state.activeSearchWord != query.trim() &&
                        appState.state.loadState !is LoadState.Error
                    ) {
                        val archived = viewModel.searchHistorySnapshot(query)
                        if (archived != null && archived.hasResults()) {
                            viewModel.restoreSearchResults(archived)
                        } else {
                            viewModel.submitSearch(query)
                        }
                    }
                }
                val isCurrentActive = appState.state.activeSearchWord == query
                val snapshot =
                    if (isCurrentActive) {
                        SearchEntrySnapshot(
                            query = query,
                            searchItems = appState.state.searchItems,
                            searchNextUrl = appState.state.searchNextUrl,
                            searchNovelItems = appState.state.searchNovelItems,
                            searchNovelNextUrl = appState.state.searchNovelNextUrl,
                            userSearchItems = appState.state.userSearchItems,
                            userSearchNextUrl = appState.state.userSearchNextUrl,
                            selectedTab = appState.state.searchSelectedTab,
                        )
                    } else {
                        searchSnapshots[query]
                    }
                val effectiveState =
                    if (isCurrentActive) {
                        appState.state
                    } else {
                        appState.state.copy(
                            activeSearchWord = query,
                            searchDraft = query,
                            searchItems = snapshot?.searchItems.orEmpty(),
                            searchNextUrl = snapshot?.searchNextUrl,
                            searchNovelItems = snapshot?.searchNovelItems.orEmpty(),
                            searchNovelNextUrl = snapshot?.searchNovelNextUrl,
                            userSearchItems = snapshot?.userSearchItems.orEmpty(),
                            userSearchNextUrl = snapshot?.userSearchNextUrl,
                            searchSelectedTab = snapshot?.selectedTab ?: 0,
                        )
                    }
                SearchScreen(
                    onFocusRequestHandled = onSearchFocusHandled,
                    focusRequest = 0,
                    state = effectiveState.searchUiState,
                    viewModel = viewModel,
                    repository = repository,
                    isResultRoute = true,
                    onBackFromResults = onPopRoute,
                    onNavigateToResults = { nextQuery ->
                        val normalized = nextQuery.trim()
                        viewModel.submitSearch(normalized)
                        onNavigate(AppRoute.SearchResults(normalized))
                    },
                )
            }
            entry<AppRoute.SearchResults>(
                metadata = artworkMetadata,
            ) { route ->
                val query = route.query
                val isTop = backStack.lastOrNull() == route
                var primed by remember(route) { mutableStateOf(false) }
                LaunchedEffect(query, isTop) {
                    if (!isTop || primed) return@LaunchedEffect
                    primed = true
                    if (appState.state.activeSearchWord != query.trim() &&
                        appState.state.loadState !is LoadState.Error
                    ) {
                        val archived = viewModel.searchHistorySnapshot(query)
                        if (archived != null && archived.hasResults()) {
                            viewModel.restoreSearchResults(archived)
                        } else {
                            viewModel.submitSearch(query)
                        }
                    }
                }
                val isCurrentActive = appState.state.activeSearchWord == query
                val snapshot =
                    if (isCurrentActive) {
                        SearchEntrySnapshot(
                            query = query,
                            searchItems = appState.state.searchItems,
                            searchNextUrl = appState.state.searchNextUrl,
                            searchNovelItems = appState.state.searchNovelItems,
                            searchNovelNextUrl = appState.state.searchNovelNextUrl,
                            userSearchItems = appState.state.userSearchItems,
                            userSearchNextUrl = appState.state.userSearchNextUrl,
                            selectedTab = appState.state.searchSelectedTab,
                        )
                    } else {
                        searchSnapshots[query]
                    }
                val effectiveState =
                    if (isCurrentActive) {
                        appState.state
                    } else {
                        appState.state.copy(
                            activeSearchWord = query,
                            searchDraft = query,
                            searchItems = snapshot?.searchItems.orEmpty(),
                            searchNextUrl = snapshot?.searchNextUrl,
                            searchNovelItems = snapshot?.searchNovelItems.orEmpty(),
                            searchNovelNextUrl = snapshot?.searchNovelNextUrl,
                            userSearchItems = snapshot?.userSearchItems.orEmpty(),
                            userSearchNextUrl = snapshot?.userSearchNextUrl,
                            searchSelectedTab = snapshot?.selectedTab ?: 0,
                        )
                    }
                SearchScreen(
                    onFocusRequestHandled = onSearchFocusHandled,
                    focusRequest = 0,
                    state = effectiveState.searchUiState,
                    viewModel = viewModel,
                    repository = repository,
                    isResultRoute = true,
                    onBackFromResults = onPopRoute,
                    onNavigateToResults = { nextQuery ->
                        val normalized = nextQuery.trim()
                        viewModel.submitSearch(normalized)
                        onNavigate(AppRoute.SearchResults(normalized))
                    },
                )
            }
            entry(AppRoute.Onboarding) {
                var showTokenLoginSheet by remember { mutableStateOf(false) }
                platformScreens.Onboarding(
                    viewModel = viewModel,
                    onRefreshTokenLogin = { showTokenLoginSheet = true },
                    showTokenLogin = showTokenLoginSheet,
                    onTokenLoginDismiss = { showTokenLoginSheet = false },
                )
            }
            entry<AppRoute.Detail>(
                metadata = artworkMetadata,
            ) { route ->
                ProvideEntrySharedTransitionScope {
                    // A tap now pushes this route synchronously, so the collected state can still
                    // be one frame behind. Prefer the ViewModel's current value before falling
                    // back to the snapshot map, otherwise the skeleton flashes first.
                    val selectedIllust =
                        appState.state.selectedIllust?.takeIf { it.id == route.illustId }
                            ?: viewModel.currentSelectedIllust()?.takeIf { it.id == route.illustId }
                    val snapshot =
                        if (selectedIllust != null) {
                            DetailEntrySnapshot(
                                illust = selectedIllust,
                                relatedIllusts = appState.state.relatedIllusts,
                                relatedIllustsLoaded = appState.state.relatedIllustsLoaded,
                                firstComment = appState.state.selectedIllustFirstComment,
                                user = appState.state.selectedIllustUser,
                                isRefreshing = appState.state.isSelectedIllustRefreshing,
                            )
                        } else {
                            detailSnapshots[route.illustId]
                        }
                    val errorMessage =
                        appState.state.selectedIllustError.takeIf {
                            appState.state.selectedIllustErrorId ==
                                route.illustId
                        }
                    if (snapshot != null && errorMessage == null) {
                        val illust = snapshot.illust
                        IllustDetailScreen(
                            illust = illust,
                            isActive = backStack.lastOrNull() == route,
                            platform = hostServices.userProfilePlatform(),
                            relatedIllusts = snapshot.relatedIllusts,
                            relatedIllustsLoaded = snapshot.relatedIllustsLoaded,
                            firstComment = snapshot.firstComment,
                            onBack = onPopRoute,
                            onBookmark = { viewModel.toggleBookmark(illust) },
                            onBookmarkLongClick = { viewModel.openBookmarkTagPicker(illust) },
                            onRefresh = { viewModel.refreshIllustDetail(illust.id) },
                            isRefreshingExternal = snapshot.isRefreshing,
                            onOpenUser = viewModel::openUser,
                            onOpenComments = {
                                viewModel.openComments(illust.id to CommentArtworkType.ILLUST)
                                onSelectedCommentTargetChange(illust.id to CommentArtworkType.ILLUST)
                            },
                            onOpenSeries =
                                illust.series?.id?.let { seriesId ->
                                    {
                                        onSelectedWatchlistSeriesIdChange(seriesId)
                                        onNavigate(AppRoute.IllustSeries)
                                    }
                                },
                            onOpenImage = { page -> viewModel.openImageViewer(illust, page) },
                            onSearchTag = onSearchTag,
                            onLongPressTag = { tag ->
                                viewModel.openTagOptions(
                                    rawTag = tag,
                                    imageUrl =
                                        illust.squareImageUrl.ifBlank {
                                            illust.thumbnailUrl.ifBlank { illust.imageUrl }
                                        },
                                )
                            },
                            isArtistFollowed = snapshot.user?.isFollowed == true,
                            // userDetail が解決するまではフォロー状態が未確定。未確定のあいだ
                            // 「未フォロー」を出すと、解決後に Follow → Following と目に見えて
                            // 反転するため、確定するまでピルを出さない。
                            isArtistFollowKnown = snapshot.user != null,
                            isArtistMuted =
                                appState.state.settings.mutedUsers
                                    .contains(illust.artistId),
                            isTagMuted = illust.isMutedByTags(appState.state.settings),
                            onToggleFollow = {
                                snapshot.user?.let { viewModel.toggleFollow(it) }
                                    ?: viewModel.openUser(illust.artistId)
                            },
                            onUnmuteUser = { viewModel.unmuteUser(illust.artistId) },
                            onMuteIllust = { viewModel.muteIllust(illust.id) },
                            onMuteUser = { viewModel.muteUser(illust.artistId) },
                            onReport = { message, onComplete ->
                                viewModel.reportIllust(illust.id, null, message, onComplete)
                            },
                            onMuteTag = { tag -> viewModel.muteTag(tag) },
                            onOpenIllust = viewModel::openIllust,
                            onLongPressIllust = viewModel::onIllustLongPress,
                            onOpenIllustById = viewModel::openIllust,
                            onSaveImage = viewModel::saveImage,
                            onSaveAllImages = viewModel::saveImages,
                            onMessage = viewModel::showMessage,
                            loadUgoiraPlayback = viewModel::loadUgoiraPlayback,
                            settings =
                                IllustDetailSettings(
                                    highQualityImages = appState.state.settings.highQualityImages,
                                    detailQuality =
                                        if (illust.type == "manga") {
                                            appState.state.settings.mangaDetailQuality
                                        } else {
                                            appState.state.settings.illustDetailQuality
                                        },
                                    prefetchImages = appState.state.settings.prefetchImages,
                                    confirmOnLongPressSave = appState.state.settings.confirmOnLongPressSave,
                                    skipConfirmOnDetailSave = appState.state.settings.skipConfirmOnDetailSave,
                                    smartDownloadNaming = appState.state.settings.isFeatureEnabled(FeatureFlag.SmartDownloadNaming),
                                    ugoiraPowerSave = appState.state.settings.isFeatureEnabled(FeatureFlag.UgoiraPowerSave),
                                    mangaAdaptivePreload = appState.state.settings.isFeatureEnabled(FeatureFlag.MangaAdaptivePreload),
                                    detailSectionOrder = appState.state.settings.detailSectionOrder,
                                    relatedIllustColumnCount = appState.state.settings.relatedIllustColumnCount,
                                    liquidGlassButtons = appState.state.settings.isFeatureEnabled(FeatureFlag.LiquidGlassButtons),
                                    liquidGlassFollowButton = appState.state.settings.isFeatureEnabled(FeatureFlag.LiquidGlassFollowButton),
                                    progressiveQuality = appState.state.settings.isFeatureEnabled(FeatureFlag.ProgressiveImageQuality),
                                    relatedSectionInitiallyReady = viewModel.isIllustDetailRelatedSectionReady(illust.id),
                                    initialPage = viewModel.illustDetailPage(illust.id),
                                    chromecastEnabled = appState.state.settings.isFeatureEnabled(FeatureFlag.Chromecast),
                                ),
                            onRelatedSectionReady = { viewModel.markIllustDetailRelatedSectionReady(illust.id) },
                            onPageChanged = { viewModel.updateIllustDetailPage(illust.id, it) },
                            listState = ScrollStateRegistry.shared.list(ScrollStateKeys.illustDetail(illust.id)),
                        )
                    } else {
                        if (backStack.lastOrNull() == route) {
                            // エラー表示中は自動再取得しない。ここで毎回 openIllust を呼ぶと
                            // オフライン時に エラー→スケルトン→エラー を繰り返して点滅する。
                            // 再試行はユーザーの明示操作（エラー画面の再試行ボタン）に任せる。
                            if (errorMessage == null) {
                                LaunchedEffect(route.illustId) {
                                    viewModel.openIllust(route.illustId)
                                }
                            }
                        }
                        IllustDetailSkeletonScreen(
                            onBack = onPopRoute,
                            errorMessage = errorMessage,
                            onRetry = { viewModel.openIllust(route.illustId) },
                        )
                    }
                }
            }
            entry(
                AppRoute.ImageViewer,
                metadata = artworkMetadata,
            ) {
                val illust = appState.state.imageViewerIllust
                if (illust != null) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.yunfie.illustia.ui.app.LocalImageRefreshRequest provides viewerRefreshRequest,
                    ) {
                        ImageViewerScreen(
                            illust = illust,
                            startPage = appState.state.imageViewerStartPage,
                            platform = hostServices.userProfilePlatform(),
                            onSave = viewModel::saveImage,
                            onBack = onPopRoute,
                            isBookmarked = illust.isBookmarked,
                            onBookmark = { viewModel.toggleBookmark(illust) },
                            onMessage = viewModel::showMessage,
                            fullscreenQuality = appState.state.settings.fullscreenQuality,
                            prefetchImages = appState.state.settings.prefetchImages,
                            mangaReaderMode = appState.state.settings.mangaReaderMode,
                            onPageChanged = viewModel::updateImageViewerPage,
                            loadUgoiraPlayback = viewModel::loadUgoiraPlayback,
                            ambientLightEnabled = appState.state.settings.dynamicAmbientViewerEnabled,
                            volumeKeyPageTurnerEnabled = appState.state.settings.isFeatureEnabled(FeatureFlag.VolumeKeyPageTurner),
                            swipeToDismissEnabled = appState.state.settings.imageViewerSwipeToDismissEnabled,
                            ugoiraPowerSave = appState.state.settings.isFeatureEnabled(FeatureFlag.UgoiraPowerSave),
                            mangaAdaptivePreload = appState.state.settings.isFeatureEnabled(FeatureFlag.MangaAdaptivePreload),
                            progressiveQuality = appState.state.settings.isFeatureEnabled(FeatureFlag.ProgressiveImageQuality),
                        )
                    }
                } else {
                    // ルートが積まれているのに表示対象が無い瞬間（拡大→戻るを素早く繰り返した
                    // ときなど）がある。以前はここで何も描かれず画面全体が空白になっていた。
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator()
                    }
                }
            }
            entry(AppRoute.NovelList) {
                NovelScreen(
                    items = appState.novelItems,
                    loadState = appState.loadState,
                    nextUrl = appState.novelChrome.novelNextUrl,
                    settings = appState.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    isNovelRefreshing = appState.novelChrome.isNovelRefreshing,
                    isNovelPaginating = appState.novelChrome.isNovelPaginating,
                )
            }
            entry(AppRoute.NovelReader) {
                platformScreens.NovelReader(
                    novel = appState.state.selectedNovel,
                    text = appState.state.selectedNovelText,
                    loadState = appState.loadState,
                    settings = appState.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    onRetry = {
                        appState.state.selectedNovel?.let(viewModel::openNovel)
                    },
                )
            }
            entry(AppRoute.Settings) {
                SettingsScreen(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    appInfo = hostServices.appInfo(),
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.GeneralSettings) {
                GeneralSettingsScreen(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    onOpenNavigationSettings = { onNavigate(AppRoute.NavigationSettings) },
                )
            }
            entry(AppRoute.NavigationSettings) {
                NavigationSettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.FeatureFlags) {
                FeatureFlagsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.ImageSettings) {
                ImageSettingsScreen(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    onOpenWallpaperPlaylistSettings = { onNavigate(AppRoute.WallpaperPlaylistSettings) },
                    onOpenCardCustomizationSettings = { onNavigate(AppRoute.CardCustomizationSettings) },
                    onOpenDetailSectionSettings = { onNavigate(AppRoute.DetailSectionSettings) },
                    onOpenDownloadSettings = { onNavigate(AppRoute.DownloadSettings) },
                    onOpenNetworkSettings = { onNavigate(AppRoute.NetworkSettings) },
                )
            }
            entry(AppRoute.CardCustomizationSettings) {
                CardCustomizationSettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.DetailSectionSettings) {
                DetailSectionSettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.DownloadSettings) {
                platformScreens.DownloadSettings(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.NetworkSettings) {
                NetworkSettingsScreen(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    onOpenInternalProxySettings = { onNavigate(AppRoute.InternalProxySettings) },
                )
            }
            entry(AppRoute.InternalProxySettings) {
                InternalProxySettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.WallpaperPlaylistSettings) {
                platformScreens.WallpaperPlaylistSettings(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.BookmarkSettings) {
                BookmarkSettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.BookmarkTagSort) {
                BookmarkTagSortScreen(
                    settings = appState.state.settings,
                    repository = repository,
                    selectedTag = appState.state.bookmarkTag,
                    onBack = onPopRoute,
                    onSelect = { restrict, tag ->
                        viewModel.selectBookmarkTag(tag, restrict)
                        onPopRoute()
                    },
                )
            }
            entry(AppRoute.AccountSettings) {
                AccountSettingsScreen(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onLogout = viewModel::logout,
                    onBack = onPopRoute,
                    onOpenDiscordSettings = { onNavigate(AppRoute.DiscordSettings) },
                )
            }
            entry(AppRoute.DiscordSettings) {
                platformScreens.DiscordSettings(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    onOpenDiscordLogin = { onNavigate(AppRoute.DiscordLogin) },
                )
            }
            entry(AppRoute.DiscordLogin) {
                platformScreens.DiscordLogin(
                    viewModel = viewModel,
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.AccountLoginMethod) {
                AccountLoginMethodScreen(
                    onBack = onPopRoute,
                    onWebLogin = viewModel::openWebLogin,
                    onRefreshTokenLogin = { onShowTokenLoginChange(true) },
                )
            }
            entry(AppRoute.DataSettings) {
                platformScreens.DataSettings(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.ViewHistory) {
                ProvideEntrySharedTransitionScope {
                    ViewHistoryScreen(state = appState.state, viewModel = viewModel, onBack = onPopRoute)
                }
            }
            entry(AppRoute.Notifications) {
                NotificationScreen(state = appState.state, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.MuteSettings) {
                MuteSettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.AppData) {
                AppDataScreen(
                    state = appState.state,
                    services = hostServices.appServices(),
                    viewModel = viewModel,
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.DownloadQueue) {
                DownloadQueueScreen(state = appState.state, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.OfflineLibrary) {
                OfflineLibraryScreen(state = appState.state, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.SavedIllustViewer) {
                SavedIllustViewerScreen(state = appState.state, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.About) {
                platformScreens.About(
                    viewModel = viewModel,
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.UpdateSettings) {
                platformScreens.UpdateSettings(
                    settings = appState.state.settings,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.FavoriteTags) {
                ProvideEntrySharedTransitionScope {
                    FavoriteTagsScreen(state = appState.state, viewModel = viewModel, onBack = onPopRoute)
                }
            }
            entry(AppRoute.WatchlistSeries) {
                WatchlistSeriesScreen(
                    store = remember(repository) { WatchlistStore(repository) },
                    settings = appState.state.settings,
                    platform = hostServices.userProfilePlatform(),
                    onBack = onPopRoute,
                    onOpenSeries = { seriesId ->
                        onSelectedWatchlistSeriesIdChange(seriesId)
                        onNavigate(AppRoute.IllustSeries)
                    },
                    onMessage = viewModel::showMessage,
                    onColumnsChange = viewModel::updateVerticalColumnCount,
                )
            }
            entry(AppRoute.IllustSeries) {
                ProvideEntrySharedTransitionScope {
                    val currentSeriesId = selectedWatchlistSeriesId
                    if (currentSeriesId != null) {
                        IllustSeriesScreen(
                            store = remember(repository, currentSeriesId) { IllustSeriesStore(repository, currentSeriesId) },
                            settings = appState.state.settings,
                            platform = hostServices.userProfilePlatform(),
                            onBack = onPopRoute,
                            onOpenIllust = { illustId -> viewModel.openIllust(illustId) },
                            onBookmark = { illustId, illust -> viewModel.toggleBookmark(illustId, illust) },
                            onIllustLongPress = { illustId, illust -> viewModel.onIllustLongPress(illustId, illust) },
                            onMessage = viewModel::showMessage,
                        )
                    } else {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(MiuixTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                }
            }
            entry<AppRoute.UserProfile> { route ->
                val selectedUser = appState.state.selectedUser
                if (selectedUser?.id == route.userId) {
                    val user = selectedUser
                    ProvideEntrySharedTransitionScope {
                        UserProfileScreen(
                            user = user,
                            settings = appState.state.settings,
                            illusts = appState.state.selectedUserIllusts,
                            bookmarks = appState.state.selectedUserBookmarks,
                            hasMore = appState.state.selectedUserNextUrl != null,
                            bookmarkHasMore = appState.state.selectedUserBookmarksNextUrl != null,
                            nextUrl = appState.state.selectedUserNextUrl,
                            bookmarkNextUrl = appState.state.selectedUserBookmarksNextUrl,
                            isPaginating = appState.state.isSelectedUserIllustsPaginating,
                            isBookmarkPaginating = appState.state.isSelectedUserBookmarksPaginating,
                            worksLoaded = appState.state.selectedUserIllustsLoaded,
                            bookmarksLoaded = appState.state.selectedUserBookmarksLoaded,
                            worksError = appState.state.selectedUserIllustsError,
                            bookmarksError = appState.state.selectedUserBookmarksError,
                            onBack = onPopRoute,
                            onOpenIllust = { illust ->
                                viewModel.openIllust(illust)
                            },
                            onBookmark = viewModel::toggleBookmark,
                            onLoadMore = viewModel::loadMoreUserIllusts,
                            onLoadBookmarks = viewModel::loadSelectedUserBookmarks,
                            onLoadMoreBookmarks = viewModel::loadMoreSelectedUserBookmarks,
                            onOpenRelatedUsers = {
                                onNavigate(AppRoute.RelatedUsers(user.id, user.name))
                            },
                            onEditProfile = {
                                onNavigate(AppRoute.UserProfileEdit(user.id))
                            },
                            onToggleFollow = { viewModel.toggleFollow(user) },
                            onMuteUser = { viewModel.muteUser(user.id) },
                            onReport = { message, onComplete ->
                                viewModel.reportUser(user.id, null, message, onComplete)
                            },
                            onMessage = viewModel::showMessage,
                            isMuted =
                                appState.state.settings.mutedUsers
                                    .contains(user.id),
                            onUnmuteUser = { viewModel.unmuteUser(user.id) },
                            gridState = ScrollStateRegistry.shared.grid(ScrollStateKeys.userProfile(user.id)),
                            bookmarkGridState = ScrollStateRegistry.shared.grid(ScrollStateKeys.userProfileBookmarks(user.id)),
                            onIllustLongClick = viewModel::onIllustLongPress,
                            onColumnsChange = viewModel::updateVerticalColumnCount,
                            platform = hostServices.userProfilePlatform(),
                            showHeaderControls = true,
                        )
                    }
                } else {
                    val isActive = backStack.lastOrNull() == route
                    LaunchedEffect(route.userId, isActive, appState.state.selectedUserId) {
                        // Popped entries can remain composed during their exit animation.
                        // Clearing their data must not emit a new navigation request.
                        if (shouldLoadUserProfile(route, backStack.lastOrNull(), appState.state.selectedUserId)) {
                            viewModel.openUserPage(route.userId)
                        }
                    }
                    val errorMessage =
                        appState.state.selectedUserError?.takeIf {
                            appState.state.selectedUserId == route.userId
                        }
                    if (errorMessage != null) {
                        UserProfileErrorScreen(
                            message = errorMessage,
                            onBack = onPopRoute,
                            onRetry = { viewModel.refreshUserPage(route.userId) },
                        )
                    } else {
                        UserProfileSkeletonScreen(
                            onBack = onPopRoute,
                        )
                    }
                }
            }
            entry<AppRoute.UserProfileEdit> { route ->
                val selectedUser = appState.state.selectedUser
                if (selectedUser?.id == route.userId) {
                    UserProfileEditScreen(
                        user = selectedUser,
                        viewModel = viewModel,
                        onBack = onPopRoute,
                    )
                } else {
                    val isActive = backStack.lastOrNull() == route
                    LaunchedEffect(route.userId, isActive, appState.state.selectedUserId) {
                        if (isActive && appState.state.selectedUserId != route.userId) {
                            viewModel.openUserPage(route.userId)
                        }
                    }
                    val errorMessage =
                        appState.state.selectedUserError?.takeIf {
                            appState.state.selectedUserId == route.userId
                        }
                    if (errorMessage != null) {
                        UserProfileErrorScreen(
                            message = errorMessage,
                            onBack = onPopRoute,
                            onRetry = { viewModel.refreshUserPage(route.userId) },
                        )
                    } else {
                        UserProfileSkeletonScreen(
                            onBack = onPopRoute,
                        )
                    }
                }
            }
            entry<AppRoute.RelatedUsers> { route ->
                RelatedUsersScreen(
                    userId = route.userId,
                    userName = route.userName,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                    onOpenUser = { userId ->
                        onNavigate(AppRoute.UserProfile(userId))
                    },
                )
            }
            entry(AppRoute.AppLockSetup) {
                platformScreens.AppLockSetup(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
            entry(AppRoute.AppLockPinEntry) {
                PinSetupScreen(
                    isChange = appState.state.settings.appLockEnabled,
                    viewModel = viewModel,
                    onBack = onPopRoute,
                )
            }
            entry(AppRoute.PrivacyModeSettings) {
                PrivacyModeSettingsScreen(settings = appState.state.settings, viewModel = viewModel, onBack = onPopRoute)
            }
        }

    val entries =
        rememberDecoratedNavEntries(
            backStack = backStack,
            entryProvider = entryProvider,
        )
    // ガラス UI はアプリ背面の同一バックドロップを共有する。以前は MainSurface 内だけで
    // LocalAppBackdrop を provide していたため、Main 以外のルート（設定・履歴・シリーズ等）では
    // null のままになり、ガラス有効時でもポップアップがガラス化しなかった。全ルートを包む
    // この階層で provide することで、どの画面のポップアップも GlassTransformPopup /
    // GlassSecondaryPopup へ切り替えられる。録画は MainSurface の pager 本体が行う。
    val appBackdrop = rememberLayerBackdrop()
    val glassActive =
        com.yunfie.illustia.ui.components.LocalMiuixGlassActive ||
            com.yunfie.illustia.ui.components.LocalGlassTopAppBarActive
    CompositionLocalProvider(
        LocalNavigationPrefetchEnabled provides !artworkPopSettling,
        com.yunfie.illustia.ui.components.LocalAppBackdrop provides if (glassActive) appBackdrop else null,
    ) {
        if (sharedArtworkTransitionsEnabled) {
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalNavSharedTransitionScope provides this,
                    LocalArtworkTransitionInFlight provides artworkEnterSettling,
                ) {
                    NavDisplay(
                        entries = entries,
                        onBack = onPopRoute,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MiuixTheme.colorScheme.surface),
                        transitionEffects = navTransitionEffects,
                    )
                }
            }
        } else {
            NavDisplay(
                entries = entries,
                onBack = onPopRoute,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface),
                transitionEffects = navTransitionEffects,
            )
        }

        AppOverlayHost(
            appState = appState,
            viewModel = viewModel,
            repository = repository,
            showTokenLogin = showTokenLogin,
            onDismissTokenLogin = { onShowTokenLoginChange(false) },
            selectedCommentTarget = selectedCommentTarget,
            onDismissComments = { onSelectedCommentTargetChange(null) },
            onSearchTag = onSearchTag,
            currentRoute = backStack.lastOrNull() ?: AppRoute.Main,
        )
    }
}

private const val ARTWORK_TRANSITION_DURATION = 320

/**
 * Nav3 transition effects with the swipe-driven pop direction enabled.
 *
 * The defaults already clip corners, dim the outgoing scene and block input; only
 * [NavDisplayTransitionEffects.popDirectionFollowsSwipeEdge] changes. With it on, a back gesture
 * from the right edge exits to the left instead of always mirroring the entry direction, which is
 * what a right-edge swipe suggests to the finger. Nav3 picks the matching flipped pop and
 * predictive-pop specs itself, so the route metadata above still only adds the forward slide.
 */
private val navTransitionEffects =
    NavDisplayTransitionEffects.Default.copy(popDirectionFollowsSwipeEdge = true)

/**
 * Keeps only the shorter forward slide for the artwork and search routes; the enter is the one
 * animation that is intentionally snappier than the Nav3 default.
 *
 * Every back animation is left to Nav3 by returning no pop or predictive-pop spec. The other ~45
 * routes inherit `defaultPopTransitionSpec` and `defaultPredictivePopTransitionSpec` (500ms pop and
 * 550ms predictive pop on the library's spring-like NavAnimationEasing). Overriding these five
 * routes with a 280ms pop and a 550ms LinearEasing predictive pop replaced that easing with
 * FastOutSlowInEasing, so backing out of the artwork page settled differently from every settings
 * and profile screen. The library easing is internal and cannot be reproduced from here, so the
 * only way to match the rest of the app is to not override the pop at all.
 */
private fun artworkPageTransitionMetadata(smoothTransitions: Boolean = true): Map<String, Any> {
    val duration = if (smoothTransitions) ARTWORK_TRANSITION_DURATION else 0
    return transitionSpec {
        ContentTransform(
            slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(duration),
            ),
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(duration),
            ),
        )
    }
}
