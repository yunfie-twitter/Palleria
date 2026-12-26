package com.yunfie.illustia.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.buildSmartDownloadFilename
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.pixiv.UgoiraPlayback
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_back
import com.yunfie.illustia.resources.action_copy_image
import com.yunfie.illustia.resources.action_report_problem
import com.yunfie.illustia.resources.action_retry
import com.yunfie.illustia.resources.action_show
import com.yunfie.illustia.resources.copied_image_to_clipboard
import com.yunfie.illustia.resources.copy_image_failed
import com.yunfie.illustia.resources.detail_copy_url
import com.yunfie.illustia.resources.detail_image_load_failed
import com.yunfie.illustia.resources.detail_more
import com.yunfie.illustia.resources.detail_mute
import com.yunfie.illustia.resources.detail_mute_artist
import com.yunfie.illustia.resources.detail_mute_work
import com.yunfie.illustia.resources.detail_open_in_browser
import com.yunfie.illustia.resources.detail_save_all_pages
import com.yunfie.illustia.resources.detail_save_image
import com.yunfie.illustia.resources.detail_save_this_page
import com.yunfie.illustia.resources.detail_save_ugoira
import com.yunfie.illustia.resources.detail_share
import com.yunfie.illustia.resources.error_browser_failed
import com.yunfie.illustia.resources.error_share_failed
import com.yunfie.illustia.resources.msg_url_copied
import com.yunfie.illustia.ui.components.AppHapticEffect
import com.yunfie.illustia.ui.components.HeaderOverlayIcon
import com.yunfie.illustia.ui.components.LiquidGlassIconButton
import com.yunfie.illustia.ui.components.LiquidGlassOverflowMenu
import com.yunfie.illustia.ui.components.LoadingIndicator
import com.yunfie.illustia.ui.components.LocalAppHapticMode
import com.yunfie.illustia.ui.components.LocalArtworkTransitionInFlight
import com.yunfie.illustia.ui.components.LocalNavSharedTransitionScope
import com.yunfie.illustia.ui.components.LocalPixivImageProxyBaseUrl
import com.yunfie.illustia.ui.components.LocalSystemUiCovered
import com.yunfie.illustia.ui.components.OverlayIconCascadingDropdownMenu
import com.yunfie.illustia.ui.components.PixivImage
import com.yunfie.illustia.ui.components.PixivReportDialog
import com.yunfie.illustia.ui.components.QUALITY_LOW
import com.yunfie.illustia.ui.components.miuixClickable
import com.yunfie.illustia.ui.components.rememberClipboardServices
import com.yunfie.illustia.ui.components.rememberHapticFeedbackAction
import com.yunfie.illustia.ui.components.rememberLiquidGlassBackdrop
import com.yunfie.illustia.ui.components.rememberTextSharing
import com.yunfie.illustia.ui.components.rememberUrlOpener
import com.yunfie.illustia.ui.components.resolveProgressivePlaceholderUrls
import com.yunfie.illustia.ui.components.resolveQualityImageUrls
import com.yunfie.illustia.ui.components.resolveSaveImageUrl
import com.yunfie.illustia.ui.components.resolveSaveImageUrls
import com.yunfie.illustia.ui.components.sharedArtworkElement
import com.yunfie.illustia.ui.components.sharedCardBounds
import com.yunfie.illustia.ui.screens.profile.UserProfilePlatform
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme
import org.jetbrains.compose.resources.stringResource as resString

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IllustDetailHeader(
    illust: Illust,
    highQualityImages: Boolean,
    detailQuality: String,
    prefetchImages: Boolean,
    confirmOnLongPressSave: Boolean,
    skipConfirmOnDetailSave: Boolean,
    pixivUrl: String,
    onBack: () -> Unit,
    onOpenImage: (Int) -> Unit,
    onDoubleTapImage: () -> Unit,
    onSaveImage: (String, String, Boolean) -> Unit,
    onSaveAllImages: (List<String>, String) -> Unit,
    onMuteIllust: () -> Unit,
    onMuteUser: () -> Unit,
    onReport: (String?, (Boolean) -> Unit) -> Unit,
    onMessage: (String) -> Unit,
    loadUgoiraPlayback: suspend (Long) -> UgoiraPlayback,
    showImage: Boolean,
    maskMutedArtwork: Boolean,
    onRevealMutedArtwork: () -> Unit,
    mutedArtworkTitle: String,
    mutedArtworkSummary: String,
    showLikeAnimation: Boolean,
    expanded: Boolean = false,
    smartDownloadNaming: Boolean = true,
    ugoiraPowerSave: Boolean = true,
    isActive: Boolean = true,
    mangaAdaptivePreload: Boolean = true,
    onHeaderIconsThemeChanged: (Boolean) -> Unit = {},
    liquidGlassButtons: Boolean = false,
    initialPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    progressiveQuality: Boolean = false,
    chromecastEnabled: Boolean = false,
    platform: UserProfilePlatform,
    modifier: Modifier = Modifier,
) {
    val haptic: (AppHapticEffect) -> Unit = rememberHapticFeedbackAction()
    val openUrl = rememberUrlOpener()
    val shareText = rememberTextSharing()
    val clipboard = rememberClipboardServices()
    val openInBrowserLabel = resString(Res.string.detail_open_in_browser)
    val shareLabel = resString(Res.string.detail_share)
    val isUgoira = illust.type == "ugoira"
    val saveActionLabel =
        if (isUgoira) {
            resString(Res.string.detail_save_ugoira)
        } else {
            resString(Res.string.detail_save_image)
        }
    val saveAllPagesLabel = resString(Res.string.detail_save_all_pages)
    val saveThisPageLabel = resString(Res.string.detail_save_this_page)
    val copyUrlLabel = resString(Res.string.detail_copy_url)
    val muteLabel = resString(Res.string.detail_mute)
    val muteWorkLabel = resString(Res.string.detail_mute_work)
    val muteArtistLabel = resString(Res.string.detail_mute_artist)
    val reportProblemLabel = stringResource(Res.string.action_report_problem)
    var showReportDialog by remember(illust.id) { mutableStateOf(false) }
    if (showReportDialog) {
        PixivReportDialog(
            target = illust.title,
            targetUrl = pixivUrl,
            onSubmit = onReport,
            onDismiss = { showReportDialog = false },
            onMessage = onMessage,
        )
    }
    val moreLabel = resString(Res.string.detail_more)
    val copyImageLabel = stringResource(Res.string.action_copy_image)
    val copiedImageMessage = stringResource(Res.string.copied_image_to_clipboard)
    val copyImageFailedMessage = stringResource(Res.string.copy_image_failed)
    val browserFailedMessage = stringResource(Res.string.error_browser_failed)
    val shareFailedMessage = stringResource(Res.string.error_share_failed)
    val urlCopiedMessage = stringResource(Res.string.msg_url_copied)
    val coroutineScope = rememberCoroutineScope()
    var useDarkHeaderIcons by remember(illust.id) { mutableStateOf(false) }
    val effectiveDetailQuality = if (!highQualityImages) QUALITY_LOW else detailQuality
    val imageUrls =
        remember(illust.id, effectiveDetailQuality) {
            resolveQualityImageUrls(illust, effectiveDetailQuality)
        }
    val cardThumbnailUrl =
        remember(illust.id, highQualityImages) {
            if (highQualityImages) illust.previewUrl else illust.thumbnailUrl
        }
    val transitionInFlight = LocalArtworkTransitionInFlight.current
    val placeholderUrls =
        remember(illust.id, effectiveDetailQuality, progressiveQuality, transitionInFlight) {
            // During the card-to-detail flight the card bitmap is already on screen and is a better
            // underlay than a fresh lower-tier request. Suppressing it here avoids replacing the
            // image mid-flight, which reads as the quality dropping while it grows.
            if (transitionInFlight) {
                emptyList()
            } else {
                // low tier には下位 tier が無いので、共通ヘルパーは空を返す。しかし詳細画面では
                // 共有要素が働かない経路（履歴・別ルートからの遷移・共有要素オフ）で
                // 「空白 → いきなり本画像」になるのを避けたいので、サムネイルだけを下敷きにする。
                // ビューア側の従来挙動を変えないよう、ここで補う。
                // 下敷きがあると PixivImage は crossfade を切り、ハードスワップになる。これは
                // 半透明に見えるのを避けるための意図した挙動で、カード遷移経路と同じ考え方。
                resolveProgressivePlaceholderUrls(illust, effectiveDetailQuality, progressiveQuality)
                    .ifEmpty {
                        if (progressiveQuality && effectiveDetailQuality == QUALITY_LOW) {
                            listOf(illust.thumbnailUrl).filter { it.isNotBlank() && it != illust.previewUrl }
                        } else {
                            emptyList()
                        }
                    }
            }
        }
    val previewUrl: String = imageUrls.firstOrNull() ?: ""

    // 取得に失敗したヒーロー画像のページ番号。失敗時は無地の矩形に戻るボタンが浮くだけだったので、
    // 失敗を検知して再試行の導線を出す。imageRetryTick を retryToken として渡し、値を変えることで
    // PixivImage に新しいリクエストを発行させる。
    var failedPages by remember(illust.id) { mutableStateOf(emptySet<Int>()) }
    var imageRetryTick by remember(illust.id) { mutableIntStateOf(0) }

    val pagerState =
        rememberPagerState(
            initialPage = initialPage.coerceIn(0, (imageUrls.size - 1).coerceAtLeast(0)),
            pageCount = { imageUrls.size },
        )
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    LaunchedEffect(pagerState, imageUrls.size) {
        snapshotFlow { pagerState.currentPage }
            .collect { page ->
                if (page in imageUrls.indices) currentOnPageChanged(page)
            }
    }

    // クイック設定に覆われている間は、覆われたうごイラのフレーム更新（デコード/再描画）を止める。
    val systemCovered = LocalSystemUiCovered.current
    val artworkVisible = isActive && !systemCovered

    val proxyBaseUrl = LocalPixivImageProxyBaseUrl.current
    LaunchedEffect(illust.id, proxyBaseUrl, isActive) {
        if (!isActive) return@LaunchedEffect
        val thumbUrl = illust.thumbnailUrl.ifBlank { illust.squareImageUrl.ifBlank { illust.previewUrl } }
        if (thumbUrl.isNotBlank()) {
            val isDark = runCatching { platform.resolveDarkHeaderIcons(thumbUrl, proxyBaseUrl) }.getOrDefault(false)
            useDarkHeaderIcons = isDark
            onHeaderIconsThemeChanged(isDark)
        }
    }

    // Chromecast（実験的）: キャスト接続中なら、表示中の画像ページをレシーバーへ送る。
    val castConnected = if (chromecastEnabled) platform.rememberCastConnected() else false
    LaunchedEffect(chromecastEnabled, castConnected, illust.id) {
        if (!chromecastEnabled || !castConnected) return@LaunchedEffect
        // ページ送りに追従して送り直す。
        snapshotFlow { pagerState.currentPage }.collect { page ->
            val index = page.coerceIn(0, (imageUrls.size - 1).coerceAtLeast(0))
            val raw = imageUrls.getOrNull(index) ?: return@collect
            val castUrl =
                com.yunfie.illustia.data
                    .proxyPixivImageUrl(raw, proxyBaseUrl)
            platform.castImage(illust.title, castUrl, castImageContentType(castUrl))
        }
    }

    val glassHeaderActive = com.yunfie.illustia.ui.components.LocalMiuixGlassActive
    val liquidGlassBackdrop =
        rememberLiquidGlassBackdrop(
            enabled = liquidGlassButtons || glassHeaderActive,
            backgroundColor = MiuixTheme.colorScheme.surfaceContainer,
        )
    Box(
        modifier =
            modifier
                .then(if (expanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(min = 320.dp))
                .background(MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Box(
            modifier =
                (if (expanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(min = 320.dp))
                    .animateContentSize()
                    .then(if (liquidGlassBackdrop != null) Modifier.layerBackdrop(liquidGlassBackdrop) else Modifier),
        ) {
            if (showImage) {
                if (illust.type == "ugoira") {
                    Box(
                        modifier =
                            if (expanded) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier.fillMaxWidth().heightIn(min = 320.dp)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        platform.UgoiraPlayer(
                            previewUrl = previewUrl,
                            contentDescription = illust.title,
                            loadPlayback = { loadUgoiraPlayback(illust.id) },
                            powerSaveEnabled = ugoiraPowerSave,
                            isActive = artworkVisible,
                            onTap = { if (!maskMutedArtwork) onOpenImage(0) },
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .then(if (maskMutedArtwork) Modifier.blur(18.dp) else Modifier),
                        )
                        if (maskMutedArtwork) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.38f)),
                            )
                        }
                    }
                } else {
                    com.yunfie.illustia.ui.components.AdaptiveMangaPreloader(
                        pagerState = pagerState,
                        imageUrls = imageUrls,
                        enabled = prefetchImages,
                        adaptiveDirectionEnabled = mangaAdaptivePreload,
                    )
                    HorizontalPager(
                        state = pagerState,
                        modifier =
                            if (expanded) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier.fillMaxWidth().heightIn(min = 320.dp)
                            },
                        beyondViewportPageCount = if (prefetchImages) 1 else 0,
                        key = { it },
                    ) { page ->
                        val pageUrl = imageUrls.getOrNull(page) ?: return@HorizontalPager
                        // 共有要素の相手はカードのサムネイル（0.75 比率を Crop で埋める箱）なので、
                        // 1枚目を折りたたみ表示しているあいだは枠と拡大基準をカードに合わせる。
                        // 揃えないと、移動の補間は枠だけで行われるため、アニメ終了の瞬間に
                        // FillWidth と Crop の差がそのまま見え方の切り替わりとして出る。
                        // 共有要素が無効なとき（LocalNavSharedTransitionScope が null）は従来の描画のまま。
                        val matchesCardThumbnail =
                            page == 0 && !expanded && LocalNavSharedTransitionScope.current != null
                        // Framing follows the collapsed-card look for as long as the header sits in
                        // that slot, but the bitmap tier may only follow the flight itself: keeping
                        // the card's small decode past the animation would leave the hero blurry.
                        val followsCardBitmap = matchesCardThumbnail && transitionInFlight
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .then(if (matchesCardThumbnail) Modifier.sharedCardBounds(illust.id) else Modifier)
                                    .then(if (matchesCardThumbnail) Modifier.clipToBounds() else Modifier),
                        ) {
                            PixivImage(
                                // While the shared element flies, page 0 shows the exact bitmap the
                                // card was already painting. The shared element carries bounds only,
                                // so loading a different tier here would pop the resolution in the
                                // middle of the grow animation. Once the flight ends this falls back
                                // to the selected detail tier.
                                url = if (followsCardBitmap) cardThumbnailUrl.ifBlank { pageUrl } else pageUrl,
                                contentDescription = illust.title,
                                contentScale =
                                    when {
                                        expanded -> ContentScale.Fit
                                        matchesCardThumbnail -> ContentScale.Crop
                                        else -> ContentScale.FillWidth
                                    },
                                // Off-screen neighbors need only preview resolution; the selected page
                                // loads at the configured detail quality once the swipe settles.
                                // While matching the card, use the card's own decode too so the
                                // first frame of the flight is byte-for-byte the same bitmap.
                                thumbnail = followsCardBitmap || page != pagerState.settledPage,
                                // A hard swap beats a crossfade here: the underlay is the card image
                                // the flight started from, so fading the detail tier over it would
                                // double up on the transition instead of continuing it.
                                crossfade = !followsCardBitmap,
                                placeholderUrl = placeholderUrls.getOrNull(page),
                                onSuccess = { failedPages = failedPages - page },
                                onError = { failedPages = failedPages + page },
                                retryToken = imageRetryTick,
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        // Only the first page and only while the header sits in its
                                        // collapsed slot: that is the state the card thumbnail grows
                                        // into. Expanding to full screen or swiping to page 2 would
                                        // otherwise animate from a box the user never started on.
                                        .then(if (page == 0 && !expanded) Modifier.sharedArtworkElement(illust.id) else Modifier)
                                        .then(if (maskMutedArtwork) Modifier.blur(18.dp) else Modifier)
                                        .combinedClickable(
                                            enabled = !maskMutedArtwork,
                                            onClick = { onOpenImage(page) },
                                            onDoubleClick = onDoubleTapImage,
                                            onLongClick = {
                                                haptic(AppHapticEffect.Click)
                                                val saveName =
                                                    if (smartDownloadNaming) {
                                                        com.yunfie.illustia.buildSmartDownloadFilename(illust, page, imageUrls.size)
                                                    } else {
                                                        "illustia_${illust.id}_p$page"
                                                    }
                                                // 保存はメニュー経路と同じく常に原寸。表示 tier を
                                                // 渡すと高画質オフ時に低解像度が同じ名前で落ちていた。
                                                onSaveImage(resolveSaveImageUrl(illust, page), saveName, confirmOnLongPressSave)
                                            },
                                        ),
                            )
                            // 取得に失敗したページは無地の矩形になっていた。タップで取り直せるよう
                            // 再試行の導線を重ねる。ミュート中のマスクとは排他にする。
                            if (page in failedPages && !maskMutedArtwork) {
                                HeroImageRetry(
                                    onRetry = { imageRetryTick += 1 },
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            }
                            if (maskMutedArtwork) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.38f)),
                                )
                            }
                        }
                    }

                    if (maskMutedArtwork) {
                        MutedArtworkOverlay(
                            title = mutedArtworkTitle,
                            summary = mutedArtworkSummary,
                            onReveal = onRevealMutedArtwork,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    if (imageUrls.size > 1) {
                        HeaderPageIndicator(
                            pagerState = pagerState,
                            pageCount = imageUrls.size,
                            modifier = Modifier.align(Alignment.BottomEnd),
                        )
                    }
                }
            } else {
                Box(
                    modifier =
                        if (expanded) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier.fillMaxWidth().heightIn(min = 320.dp)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }
        }

        AnimatedVisibility(
            visible = showLikeAnimation,
            modifier = Modifier.align(Alignment.Center),
            enter =
                fadeIn() +
                    scaleIn(
                        initialScale = 0.25f,
                        animationSpec = spring(dampingRatio = 0.42f, stiffness = 420f),
                    ),
            exit = fadeOut() + scaleOut(targetScale = 1.35f),
        ) {
            Icon(
                imageVector = MiuixIcons.FavoritesFill,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.error,
                modifier = Modifier.size(112.dp),
            )
        }

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val headerIconBackground =
                if (useDarkHeaderIcons) {
                    Color.White.copy(alpha = 0.58f)
                } else {
                    Color.Black.copy(alpha = 0.35f)
                }
            val headerIconTint =
                if (useDarkHeaderIcons) {
                    Color.Black.copy(alpha = 0.92f)
                } else {
                    Color.White.copy(alpha = 0.92f)
                }
            val liquidGlassSurfaceColor =
                if (useDarkHeaderIcons) {
                    Color.White.copy(alpha = 0.28f)
                } else {
                    Color.Black.copy(alpha = 0.18f)
                }
            val backLabel = stringResource(Res.string.action_back)
            if (glassHeaderActive && liquidGlassBackdrop != null) {
                top.yukonga.miuix.kmp.glass.GlassIconButton(
                    onClick = {
                        haptic(AppHapticEffect.Click)
                        onBack()
                    },
                    backdrop = liquidGlassBackdrop,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Back,
                        contentDescription = backLabel,
                        tint = headerIconTint,
                    )
                }
            } else if (liquidGlassBackdrop != null) {
                LiquidGlassIconButton(
                    icon = MiuixIcons.Back,
                    contentDescription = backLabel,
                    onClick = onBack,
                    iconTint = headerIconTint,
                    surfaceColor = liquidGlassSurfaceColor,
                )
            } else {
                HeaderOverlayIcon(
                    icon = MiuixIcons.Back,
                    onClick = onBack,
                    backgroundColor = headerIconBackground,
                    contentColor = headerIconTint,
                    contentDescription = backLabel,
                )
            }
            val menuEntries =
                remember(
                    illust.id,
                    illust.title,
                    illust.artistName,
                    illust.originalImageUrl,
                    illust.imageUrl,
                    pixivUrl,
                    imageUrls,
                    skipConfirmOnDetailSave,
                    openInBrowserLabel,
                    shareLabel,
                    saveActionLabel,
                    saveThisPageLabel,
                    saveAllPagesLabel,
                    copyUrlLabel,
                    muteLabel,
                    muteWorkLabel,
                    muteArtistLabel,
                    reportProblemLabel,
                    copyImageLabel,
                    copiedImageMessage,
                    copyImageFailedMessage,
                ) {
                    listOf(
                        DropdownEntry(
                            items =
                                listOfNotNull(
                                    DropdownItem(
                                        text = openInBrowserLabel,
                                        onClick = {
                                            runCatching {
                                                openUrl(pixivUrl)
                                            }.onFailure { onMessage(browserFailedMessage) }
                                        },
                                    ),
                                    DropdownItem(
                                        text = shareLabel,
                                        onClick = {
                                            runCatching {
                                                shareText("${illust.title} by ${illust.artistName}\n$pixivUrl")
                                            }.onFailure { onMessage(shareFailedMessage) }
                                        },
                                    ),
                                    DropdownItem(
                                        text = copyImageLabel,
                                        onClick = {
                                            val currentPage =
                                                pagerState.currentPage.coerceIn(
                                                    0,
                                                    (imageUrls.size - 1).coerceAtLeast(0),
                                                )
                                            val targetUrl =
                                                illust.originalImagePages.getOrNull(currentPage)
                                                    ?: imageUrls.getOrNull(currentPage)
                                                    ?: (illust.originalImageUrl ?: illust.imageUrl)
                                            coroutineScope.launch {
                                                val copy = clipboard?.copyImage(targetUrl)
                                                val success = copy?.invoke() ?: false
                                                if (success) {
                                                    onMessage(copiedImageMessage)
                                                } else {
                                                    onMessage(copyImageFailedMessage)
                                                }
                                            }
                                        },
                                    ),
                                    if (imageUrls.size > 1) {
                                        DropdownItem(
                                            text = saveActionLabel,
                                            children =
                                                listOf(
                                                    DropdownItem(
                                                        text = saveThisPageLabel,
                                                        onClick = {
                                                            haptic(AppHapticEffect.Click)
                                                            val currentPage =
                                                                pagerState.currentPage.coerceIn(
                                                                    0,
                                                                    (imageUrls.size - 1).coerceAtLeast(0),
                                                                )
                                                            val targetUrl =
                                                                illust.originalImagePages.getOrNull(currentPage)
                                                                    ?: imageUrls.getOrNull(currentPage)
                                                                    ?: (illust.originalImageUrl ?: illust.imageUrl)
                                                            val saveName =
                                                                if (smartDownloadNaming) {
                                                                    com.yunfie.illustia.buildSmartDownloadFilename(
                                                                        illust,
                                                                        currentPage,
                                                                        imageUrls.size,
                                                                    )
                                                                } else {
                                                                    "illustia_${illust.id}_p$currentPage"
                                                                }
                                                            onSaveImage(
                                                                targetUrl,
                                                                saveName,
                                                                !skipConfirmOnDetailSave,
                                                            )
                                                        },
                                                    ),
                                                    DropdownItem(
                                                        text = saveAllPagesLabel,
                                                        onClick = {
                                                            haptic(AppHapticEffect.Click)
                                                            val allPrefix =
                                                                if (smartDownloadNaming) {
                                                                    com.yunfie.illustia.buildSmartDownloadFilename(illust, 0, 1)
                                                                } else {
                                                                    "illustia_${illust.id}"
                                                                }
                                                            onSaveAllImages(resolveSaveImageUrls(illust), allPrefix)
                                                        },
                                                    ),
                                                ),
                                        )
                                    } else {
                                        DropdownItem(
                                            text = saveActionLabel,
                                            onClick = {
                                                haptic(AppHapticEffect.Click)
                                                val saveName =
                                                    if (smartDownloadNaming) {
                                                        com.yunfie.illustia.buildSmartDownloadFilename(illust, 0, 1)
                                                    } else {
                                                        "illustia_${illust.id}"
                                                    }
                                                onSaveImage(
                                                    illust.originalImageUrl ?: illust.imageUrl,
                                                    saveName,
                                                    !skipConfirmOnDetailSave,
                                                )
                                            },
                                        )
                                    },
                                    DropdownItem(
                                        text = copyUrlLabel,
                                        onClick = {
                                            clipboard?.copyText("Pixiv URL", pixivUrl)
                                            onMessage(urlCopiedMessage)
                                        },
                                    ),
                                ),
                        ),
                        DropdownEntry(
                            items =
                                listOfNotNull(
                                    DropdownItem(
                                        text = muteLabel,
                                        children =
                                            listOf(
                                                DropdownItem(
                                                    text = muteWorkLabel,
                                                    onClick = {
                                                        onMuteIllust()
                                                        onBack()
                                                    },
                                                ),
                                                DropdownItem(
                                                    text = muteArtistLabel,
                                                    onClick = {
                                                        onMuteUser()
                                                        onBack()
                                                    },
                                                ),
                                            ),
                                    ),
                                    DropdownItem(
                                        text = reportProblemLabel,
                                        onClick = { showReportDialog = true },
                                    ),
                                ),
                        ),
                    )
                }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (chromecastEnabled) {
                    // MediaRouteButton は接続可能デバイスが無いとき自動で非表示になる。
                    platform.CastButton(modifier = Modifier.size(44.dp))
                }
                if (glassHeaderActive && liquidGlassBackdrop != null) {
                    OverlayIconCascadingDropdownMenu(
                        entries = menuEntries,
                        contentDescription = moreLabel,
                        trigger = { onOpen ->
                            top.yukonga.miuix.kmp.glass.GlassIconButton(
                                onClick = {
                                    haptic(AppHapticEffect.Click)
                                    onOpen()
                                },
                                backdrop = liquidGlassBackdrop,
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.More,
                                    contentDescription = moreLabel,
                                    tint = headerIconTint,
                                )
                            }
                        },
                    )
                } else if (liquidGlassBackdrop != null) {
                    LiquidGlassOverflowMenu(
                        entries = menuEntries,
                        contentDescription = moreLabel,
                        iconTint = headerIconTint,
                        surfaceColor = liquidGlassSurfaceColor,
                    )
                } else {
                    OverlayIconCascadingDropdownMenu(
                        entries = menuEntries,
                        icon = MiuixIcons.More,
                        backgroundColor = headerIconBackground,
                        contentColor = headerIconTint,
                        contentDescription = moreLabel,
                    )
                }
            }
        }
    }
}

/** キャスト送信する画像 URL から Content-Type を推定する。 */
private fun castImageContentType(url: String): String =
    when (url.substringBefore('?').substringAfterLast('.').lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        else -> "image/jpeg"
    }

/**
 * ヒーロー画像の取得に失敗したときに重ねる再試行の導線。
 * 以前は失敗しても無地の矩形に戻るボタンが浮くだけで、取り直す手段が無かった。
 */
@Composable
private fun HeroImageRetry(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .miuixClickable(haptic = true, onClick = onRetry)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = MiuixIcons.Refresh,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(26.dp),
        )
        Text(
            text = resString(Res.string.detail_image_load_failed),
            color = Color.White,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(Res.string.action_retry),
            color = Color.White.copy(alpha = 0.85f),
            style = MiuixTheme.textStyles.footnote1,
        )
    }
}

@Composable
internal fun MutedArtworkOverlay(
    title: String,
    summary: String,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.Column(
        modifier =
            modifier
                .padding(24.dp)
                .clip(
                    androidx.compose.foundation.shape
                        .RoundedCornerShape(18.dp),
                ).background(Color.Black.copy(alpha = 0.58f))
                .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = Color.White,
            style = MiuixTheme.textStyles.title4,
            fontWeight = FontWeight.Black,
        )
        Text(
            text = summary,
            color = Color.White.copy(alpha = 0.82f),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        top.yukonga.miuix.kmp.basic.Button(
            onClick = onReveal,
            colors =
                top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.error,
                ),
            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(stringResource(Res.string.action_show), color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HeaderPageIndicator(
    pagerState: androidx.compose.foundation.pager.PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .padding(14.dp)
                .clip(
                    androidx.compose.foundation.shape
                        .RoundedCornerShape(8.dp),
                ).background(Color.Black.copy(alpha = 0.4f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            "${pagerState.currentPage + 1} / $pageCount",
            // 自前の黒 40% スクリムの上に乗るので、テーマの onSurface ではなく
            // 常に白系にする。ライトテーマの onSurface（ほぼ黒）では読めなかった。
            color = Color.White.copy(alpha = 0.92f),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
    }
}
