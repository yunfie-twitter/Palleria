package com.yunfie.illustia.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.models.LoadState
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_close
import com.yunfie.illustia.resources.action_retry
import com.yunfie.illustia.resources.offline_cached_banner_label
import com.yunfie.illustia.resources.offline_retry_button
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassSecondaryPopup
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OfflineCachedChip(
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(16.dp)
        Row(
            modifier =
                Modifier
                    .clip(shape)
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = MiuixIcons.Refresh,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(Res.string.offline_cached_banner_label),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (onRetry != null) {
                Text(
                    text = stringResource(Res.string.offline_retry_button),
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
fun StateBanner(
    loadState: LoadState,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    when (loadState) {
        LoadState.Loading -> {
            Box(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator()
            }
        }

        is LoadState.Error -> {
            RequestErrorState(message = loadState.message, onRetry = onRetry, modifier = modifier)
        }

        LoadState.Idle,
        LoadState.Loaded,
        -> {
            Unit
        }
    }
}

@Composable
fun RequestErrorState(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val errorColor = MiuixTheme.colorScheme.error
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Canvas(modifier = Modifier.size(40.dp)) {
            val strokeWidth = 2.4.dp.toPx()
            drawCircle(
                color = errorColor,
                radius = size.minDimension / 2f - strokeWidth,
                style =
                    Stroke(
                        width = strokeWidth,
                    ),
            )
            val centerX = size.width / 2f
            drawLine(
                color = errorColor,
                start = Offset(centerX, size.height * 0.27f),
                end = Offset(centerX, size.height * 0.56f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = errorColor,
                radius = strokeWidth * 0.65f,
                center = Offset(centerX, size.height * 0.73f),
            )
        }
        Text(
            text = message,
            color = errorColor,
            textAlign = TextAlign.Center,
            style = MiuixTheme.textStyles.body2,
        )
        if (onRetry != null) {
            Button(onClick = onRetry) {
                Text(stringResource(Res.string.action_retry))
            }
        }
    }
}

/**
 * Error card shown dead centre of the screen.
 *
 * Rendered in a full-screen [Dialog] rather than as a Box inside the app tree: the app root
 * applies [appNavigationScrim] and the Scaffold's content padding, so a Box there centres
 * inside the *inset* area and lands visibly off-centre.
 *
 * The dialog surface is forced to the whole display and consumes no window insets, so the card
 * centres on the true horizontal and vertical middle of the screen instead of on the area left
 * between the status and navigation bars.
 */

@Composable
fun EmptyState(message: String) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = message, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
fun HeaderIcon(
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val performHaptic = rememberHapticFeedbackAction()
    // GlassTopAppBar 専用フラグだけが有効な場合でも、トップバーのアイコンはガラス調ボタンで
    // 表示する（MiuixGlass と GlassTopAppBar のどちらかが有効ならガラス）。
    if (LocalMiuixGlassActive || LocalGlassTopAppBarActive) {
        top.yukonga.miuix.kmp.glass.GlassIconButton(
            onClick = {
                if (onClick != null) {
                    performHaptic(AppHapticEffect.Click)
                    onClick()
                }
            },
            backdrop = LocalAppBackdrop.current,
            // ガラス調トップバーの中でだけそのマテリアルを継承する。通常の TopAppBar 上で
            // inheritTopBarMaterial=true にすると継承元が無く「うっすら」しか描けないため、
            // トップバーが実際にガラスの時だけ true にする。
            inheritTopBarMaterial = LocalGlassTopAppBarActive,
            modifier = modifier.then(if (onClick != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp),
            )
        }
        return
    }
    IconButton(
        onClick = {
            if (onClick != null) {
                performHaptic(AppHapticEffect.Click)
                onClick()
            }
        },
        enabled = onClick != null,
        modifier = modifier.then(if (onClick != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
        minWidth = 44.dp,
        minHeight = 44.dp,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
fun HeaderOverlayIcon(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.Black.copy(alpha = 0.35f),
    contentColor: Color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f),
    contentDescription: String? = null,
) {
    val performHaptic = rememberHapticFeedbackAction()
    IconButton(
        onClick = {
            performHaptic(AppHapticEffect.Click)
            onClick()
        },
        modifier = modifier.pointerHoverIcon(PointerIcon.Hand).size(38.dp),
        backgroundColor = backgroundColor,
        cornerRadius = 19.dp,
        minWidth = 38.dp,
        minHeight = 38.dp,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * OverlayIconCascadingDropdownMenu is an IconButton wrapper that opens a menu when clicked.
 * It is intended for toolbar action slots — such as the actions area of TopAppBar — where a single icon needs to expand
 * into a menu that contains submenus. Items whose DropdownItem.children is non-empty become submenu triggers; cascading depth
 * is limited to 2.
 *
 * Miuix Glass が有効（かつアプリ背面バックドロップが利用可能）なときは、主メニューを
 * [GlassTransformPopup]、子メニューを [GlassSecondaryPopup] で描画する。無効時のみ従来の
 * [OverlayCascadingListPopup] にフォールバックする。
 */
@Composable
fun OverlayIconCascadingDropdownMenu(
    entries: List<DropdownEntry>,
    modifier: Modifier = Modifier,
    icon: ImageVector = MiuixIcons.More,
    backgroundColor: Color = Color.Black.copy(alpha = 0.35f),
    contentColor: Color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f),
    contentDescription: String? = null,
    onPopupDismiss: (() -> Unit)? = null,
    trigger: (@Composable (onClick: () -> Unit) -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val glassActive = LocalMiuixGlassActive
    val glassBackdrop = LocalAppBackdrop.current
    if (glassActive && glassBackdrop != null) {
        GlassIconCascadingDropdownMenu(
            entries = entries,
            modifier = modifier,
            backdrop = glassBackdrop,
            icon = icon,
            contentDescription = contentDescription,
            onPopupDismiss = onPopupDismiss,
            trigger = trigger,
        )
        return
    }
    Box(modifier = modifier) {
        if (trigger != null) {
            trigger { expanded = true }
        } else {
            HeaderOverlayIcon(
                icon = icon,
                onClick = { expanded = true },
                backgroundColor = backgroundColor,
                contentColor = contentColor,
                contentDescription = contentDescription,
            )
        }
        OverlayCascadingListPopup(
            show = expanded,
            entries = entries,
            onDismissRequest = {
                expanded = false
                onPopupDismiss?.invoke()
            },
        )
    }
}

/**
 * Miuix Glass 有効時のカスケーディングメニュー。
 *
 * miuix-glass の [GlassTransformPopup] を主メニューに、子項目（`children`）を持つ行は
 * [GlassSecondaryPopup] でサブメニューを開く。[backdrop] はトリガーとポップアップの
 * 両方がサンプリングするアプリ背面。
 */
@Composable
private fun GlassIconCascadingDropdownMenu(
    entries: List<DropdownEntry>,
    modifier: Modifier,
    backdrop: Backdrop,
    icon: ImageVector,
    contentDescription: String?,
    onPopupDismiss: (() -> Unit)?,
    trigger: (@Composable (onClick: () -> Unit) -> Unit)?,
) {
    val anchor = rememberGlassPopupAnchor()
    val density = LocalDensity.current
    var showPrimary by remember { mutableStateOf(false) }
    var showSecondary by remember { mutableStateOf(false) }
    var secondaryPresent by remember { mutableStateOf(false) }
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    var frozenBounds by remember { mutableStateOf(Rect.Zero) }
    var menuWidth by remember { mutableStateOf(200.dp) }
    var activeChildren by remember { mutableStateOf<List<DropdownItem>>(emptyList()) }

    fun dismissAll() {
        showPrimary = false
        showSecondary = false
        onPopupDismiss?.invoke()
    }

    Box(modifier = modifier.glassPopupAnchor(anchor, cornerRadius = 19.dp, floating = true)) {
        if (trigger != null) {
            trigger { showPrimary = true }
        } else {
            HeaderOverlayIcon(
                icon = icon,
                onClick = { showPrimary = true },
                contentDescription = contentDescription,
            )
        }
        GlassTransformPopup(
            show = showPrimary,
            onDismissRequest = { dismissAll() },
            anchor = anchor,
            backdrop = backdrop,
            simplified = true,
            stacked = secondaryPresent,
            onMeasured = { menuWidth = with(density) { it.width.toDp() } },
            anchorContent = {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            },
        ) {
            entries.forEach { entry ->
                entry.items.forEach { item ->
                    val children = item.children
                    if (children.isNullOrEmpty()) {
                        GlassPopupItem(
                            text = item.text,
                            onClick = {
                                item.onClick?.invoke()
                                dismissAll()
                            },
                            enabled = entry.enabled && item.enabled,
                            selected = item.selected,
                            summary = item.summary,
                        )
                    } else {
                        GlassPopupItem(
                            text = item.text,
                            onClick = {
                                activeChildren = children
                                frozenBounds = rowBounds
                                secondaryPresent = true
                                showSecondary = true
                            },
                            enabled = entry.enabled && item.enabled,
                            selected = item.selected,
                            summary = item.summary,
                            showArrow = true,
                            arrowRotation = {
                                if (secondaryPresent) 90f * (1f - anchor.secondaryBackProgress) else 0f
                            },
                            modifier =
                                Modifier.onGloballyPositioned {
                                    if (!secondaryPresent) rowBounds = it.boundsInWindow()
                                },
                        )
                    }
                }
            }
        }
        GlassSecondaryPopup(
            show = showSecondary,
            onDismissRequest = { showSecondary = false },
            anchorBounds = frozenBounds,
            backdrop = backdrop,
            materialAnchor = anchor,
            sizing = GlassPopupSizing(minWidth = menuWidth),
            onDismissFinished = {
                secondaryPresent = false
                activeChildren = emptyList()
            },
        ) {
            activeChildren.forEach { child ->
                GlassPopupItem(
                    text = child.text,
                    onClick = {
                        child.onClick?.invoke()
                        dismissAll()
                    },
                    enabled = child.enabled,
                    selected = child.selected,
                    summary = child.summary,
                )
            }
        }
    }
}

@Composable
fun DividerLine() {
    HorizontalDivider(
        modifier = Modifier.fillMaxWidth(),
        color = MiuixTheme.colorScheme.dividerLine,
    )
}

@Composable
fun LoadingIndicator(modifier: Modifier = Modifier) {
    InfiniteProgressIndicator(
        modifier = modifier,
        color = MiuixTheme.colorScheme.onBackground,
        size = 36.dp,
        strokeWidth = 3.dp,
        orbitingDotSize = 4.dp,
    )
}

@Composable
fun CenteredLoadingIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator()
    }
}
