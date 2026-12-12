package com.yunfie.illustia.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.DownloadQueueEntry
import com.yunfie.illustia.DownloadQueueStatus
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_back
import com.yunfie.illustia.resources.download_queue_clear
import com.yunfie.illustia.resources.download_queue_clear_summary
import com.yunfie.illustia.resources.download_queue_clear_title
import com.yunfie.illustia.resources.download_queue_completed
import com.yunfie.illustia.resources.download_queue_downloading
import com.yunfie.illustia.resources.download_queue_empty
import com.yunfie.illustia.resources.download_queue_empty_all
import com.yunfie.illustia.resources.download_queue_empty_completed
import com.yunfie.illustia.resources.download_queue_empty_failed
import com.yunfie.illustia.resources.download_queue_failed
import com.yunfie.illustia.resources.download_queue_section_completed
import com.yunfie.illustia.resources.download_queue_section_downloading
import com.yunfie.illustia.resources.download_queue_section_failed
import com.yunfie.illustia.resources.download_queue_skipped
import com.yunfie.illustia.resources.download_queue_tab_all
import com.yunfie.illustia.resources.download_queue_tab_completed
import com.yunfie.illustia.resources.download_queue_tab_downloading
import com.yunfie.illustia.resources.download_queue_title
import com.yunfie.illustia.resources.download_queue_waiting
import com.yunfie.illustia.resources.user_filter_category
import com.yunfie.illustia.ui.components.AppHapticEffect
import com.yunfie.illustia.ui.components.AppTopAppBar
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.components.EmptyState
import com.yunfie.illustia.ui.components.HeaderIcon
import com.yunfie.illustia.ui.components.MiuixConfirmDialog
import com.yunfie.illustia.ui.components.onTopBarTap
import com.yunfie.illustia.ui.components.rememberHapticFeedbackAction
import com.yunfie.illustia.ui.components.smoothScrollToTop
import com.yunfie.illustia.ui.screens.library.LibraryActions
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import kotlin.time.Instant

private enum class QueueTab {
    All,
    Active,
    Completed,
    Failed,
}

private data class QueueGroups(
    val active: List<DownloadQueueEntry>,
    val completed: List<DownloadQueueEntry>,
    val failed: List<DownloadQueueEntry>,
) {
    val totalCount: Int
        get() = active.size + completed.size + failed.size
}

@Composable
fun DownloadQueueScreen(
    state: IllustiaUiState,
    viewModel: LibraryActions,
    onBack: () -> Unit,
) {
    BackNavigationHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val performHaptic = rememberHapticFeedbackAction()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCategoryPopup by remember { mutableStateOf(false) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    val groups =
        remember(state.downloadQueue) {
            val sorted = state.downloadQueue.sortedByDescending(DownloadQueueEntry::timestampMillis)
            val active = ArrayList<DownloadQueueEntry>()
            val completed = ArrayList<DownloadQueueEntry>()
            val failed = ArrayList<DownloadQueueEntry>()
            for (i in sorted.indices) {
                val entry = sorted[i]
                when (entry.status) {
                    DownloadQueueStatus.Waiting,
                    DownloadQueueStatus.Downloading,
                    -> active.add(entry)

                    DownloadQueueStatus.Completed,
                    DownloadQueueStatus.Skipped,
                    -> completed.add(entry)

                    DownloadQueueStatus.Failed -> failed.add(entry)
                }
            }
            QueueGroups(active = active, completed = completed, failed = failed)
        }
    val selected = QueueTab.entries[selectedTab.coerceIn(0, QueueTab.entries.lastIndex)]
    val hasFinishedItems = groups.completed.isNotEmpty() || groups.failed.isNotEmpty()

    val categoryOptions =
        listOf(
            stringResource(Res.string.download_queue_tab_all),
            stringResource(Res.string.download_queue_tab_downloading),
            stringResource(Res.string.download_queue_tab_completed),
            stringResource(Res.string.download_queue_section_failed),
        )

    if (showClearConfirmation) {
        MiuixConfirmDialog(
            show = true,
            title = stringResource(Res.string.download_queue_clear_title),
            summary = stringResource(Res.string.download_queue_clear_summary),
            confirmText = stringResource(Res.string.download_queue_clear),
            destructive = true,
            onConfirm = {
                showClearConfirmation = false
                viewModel.clearFinishedDownloads()
            },
            onDismiss = { showClearConfirmation = false },
        )
    }

    Scaffold(
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            AppTopAppBar(
                title = stringResource(Res.string.download_queue_title),
                largeTitle = stringResource(Res.string.download_queue_title),
                scrollBehavior = scrollBehavior,
                modifier =
                    Modifier.onTopBarTap(
                        navIconWidth = 64.dp,
                        actionsWidth = 56.dp,
                        hasBottomContent = false,
                    ) {
                        performHaptic(AppHapticEffect.Click)
                        coroutineScope.launch {
                            listState.smoothScrollToTop(scrollBehavior)
                        }
                    },
                navigationIcon = {
                    HeaderIcon(
                        MiuixIcons.Back,
                        onClick = onBack,
                        contentDescription = stringResource(Res.string.action_back),
                    )
                },
                actions = {
                    if (hasFinishedItems) {
                        HeaderIcon(
                            icon = MiuixIcons.Delete,
                            onClick = { showClearConfirmation = true },
                            contentDescription = stringResource(Res.string.download_queue_clear),
                        )
                    }
                    Box {
                        HeaderIcon(
                            icon = MiuixIcons.More,
                            onClick = { showCategoryPopup = true },
                            contentDescription = stringResource(Res.string.user_filter_category),
                        )
                        OverlayListPopup(
                            show = showCategoryPopup,
                            alignment = PopupPositionProvider.Align.TopEnd,
                            onDismissRequest = { showCategoryPopup = false },
                        ) {
                            ListPopupColumn {
                                categoryOptions.forEachIndexed { index, title ->
                                    DropdownImpl(
                                        text = title,
                                        optionSize = categoryOptions.size,
                                        isSelected = selectedTab == index,
                                        index = index,
                                        onSelectedIndexChange = {
                                            selectedTab = index
                                            showCategoryPopup = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Surface(
            modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
            color = MiuixTheme.colorScheme.surface,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = 96.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selected) {
                    QueueTab.All -> {
                        queueSection(
                            titleRes = Res.string.download_queue_section_downloading,
                            items = groups.active,
                        )
                        queueSection(
                            titleRes = Res.string.download_queue_section_failed,
                            items = groups.failed,
                        )
                        queueSection(
                            titleRes = Res.string.download_queue_section_completed,
                            items = groups.completed,
                        )
                        if (groups.totalCount == 0) {
                            item { QueueEmptyState(QueueTab.All) }
                        }
                    }

                    QueueTab.Active -> {
                        queueTabContent(groups.active, QueueTab.Active)
                    }

                    QueueTab.Completed -> {
                        queueTabContent(groups.completed, QueueTab.Completed)
                    }

                    QueueTab.Failed -> {
                        queueTabContent(groups.failed, QueueTab.Failed)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveTransferTrack() {
    val transition = rememberInfiniteTransition(label = "download-track")
    val offset =
        transition.animateFloat(
            initialValue = -300f,
            targetValue = 900f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(1_450),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "download-track-offset",
        )
    val primary = MiuixTheme.colorScheme.primary
    val trackColors =
        remember(primary) {
            listOf(Color.Transparent, primary, Color.Transparent)
        }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        onDrawBehind {
                            val startX = offset.value
                            drawRect(
                                Brush.linearGradient(
                                    colors = trackColors,
                                    start = Offset(startX, 0f),
                                    end = Offset(startX + 360f, 0f),
                                ),
                            )
                        }
                    },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.queueSection(
    titleRes: StringResource,
    items: List<DownloadQueueEntry>,
) {
    if (items.isEmpty()) return
    item(key = "section_$titleRes") {
        QueueSectionHeader(titleRes = titleRes, count = items.size)
    }
    items(items, key = { it.id }, contentType = { "download_queue_card" }) { entry ->
        DownloadQueueCard(entry)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.queueTabContent(
    items: List<DownloadQueueEntry>,
    tab: QueueTab,
) {
    if (items.isEmpty()) {
        item { QueueEmptyState(tab) }
    } else {
        items(items, key = { it.id }, contentType = { "download_queue_card" }) { entry ->
            DownloadQueueCard(entry)
        }
    }
}

@Composable
private fun QueueSectionHeader(
    titleRes: StringResource,
    count: Int,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(titleRes),
            color = MiuixTheme.colorScheme.onBackground,
            style = MiuixTheme.textStyles.title4,
            fontWeight = FontWeight.Black,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString().padStart(2, '0'),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun DownloadQueueCard(entry: DownloadQueueEntry) {
    val accent = statusAccent(entry.status)
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        insideMargin = PaddingValues(0.dp),
        colors =
            CardDefaults.defaultColors(
                color = MiuixTheme.colorScheme.surfaceContainer,
                contentColor = MiuixTheme.colorScheme.onSurface,
            ),
        pressFeedbackType = PressFeedbackType.Sink,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            DownloadStatusGlyph(entry.status, accent)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.title,
                    color = MiuixTheme.colorScheme.onBackground,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.subtitle,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.status == DownloadQueueStatus.Downloading) {
                    ActiveTransferTrack()
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                StatusPill(entry.status, accent)
                Spacer(Modifier.height(7.dp))
                Text(
                    text =
                        remember(entry.timestampMillis) {
                            formatQueueTimestamp(entry.timestampMillis)
                        },
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote2,
                )
            }
        }
    }
}

@Composable
private fun DownloadStatusGlyph(
    status: DownloadQueueStatus,
    accent: Color,
) {
    val pulse =
        if (status == DownloadQueueStatus.Downloading) {
            val transition = rememberInfiniteTransition(label = "status-downloading")
            transition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(820),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "status-pulse",
            )
        } else {
            null
        }
    Box(
        modifier =
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .then(
                    if (pulse != null) {
                        Modifier.graphicsLayer { alpha = pulse.value }
                    } else {
                        Modifier
                    },
                ).background(accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text =
                when (status) {
                    DownloadQueueStatus.Waiting -> "…"
                    DownloadQueueStatus.Downloading -> "↓"
                    DownloadQueueStatus.Completed -> "✓"
                    DownloadQueueStatus.Skipped -> "⏭"
                    DownloadQueueStatus.Failed -> "!"
                },
            color = accent,
            style = MiuixTheme.textStyles.title3,
            fontWeight = FontWeight.Black,
        )
    }
}

@Composable
private fun StatusPill(
    status: DownloadQueueStatus,
    accent: Color,
) {
    Box(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f))
                .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = queueStatusLabel(status),
            color = accent,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.Black,
        )
    }
}

@Composable
private fun QueueEmptyState(tab: QueueTab) {
    val message =
        stringResource(
            when (tab) {
                QueueTab.All -> Res.string.download_queue_empty_all
                QueueTab.Active -> Res.string.download_queue_empty
                QueueTab.Completed -> Res.string.download_queue_empty_completed
                QueueTab.Failed -> Res.string.download_queue_empty_failed
            },
        )
    EmptyState(message)
}

@Composable
private fun statusAccent(status: DownloadQueueStatus): Color =
    when (status) {
        DownloadQueueStatus.Waiting -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        DownloadQueueStatus.Downloading -> MiuixTheme.colorScheme.primary
        DownloadQueueStatus.Completed -> Color(0xFF2AA876)
        DownloadQueueStatus.Skipped -> Color(0xFFF59E0B)
        DownloadQueueStatus.Failed -> MiuixTheme.colorScheme.error
    }

@Composable
private fun queueStatusLabel(status: DownloadQueueStatus): String =
    when (status) {
        DownloadQueueStatus.Waiting -> stringResource(Res.string.download_queue_waiting)
        DownloadQueueStatus.Downloading -> stringResource(Res.string.download_queue_downloading)
        DownloadQueueStatus.Completed -> stringResource(Res.string.download_queue_completed)
        DownloadQueueStatus.Skipped -> stringResource(Res.string.download_queue_skipped)
        DownloadQueueStatus.Failed -> stringResource(Res.string.download_queue_failed)
    }

/**
 * キュー行の時刻表示。`java.text.DateFormat.SHORT` の代わりに端末のタイムゾーンで 24 時間表記する。
 */
private fun formatQueueTimestamp(epochMillis: Long): String {
    val dateTime =
        Instant
            .fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(TimeZone.currentSystemDefault())
    return "${dateTime.hour.twoDigits()}:${dateTime.minute.twoDigits()}"
}

private fun Int.twoDigits(): String = if (this < 10) "0$this" else toString()
