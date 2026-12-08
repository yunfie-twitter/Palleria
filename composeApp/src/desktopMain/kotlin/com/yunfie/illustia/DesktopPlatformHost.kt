package com.yunfie.illustia

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import coil3.compose.AsyncImage
import com.yunfie.illustia.data.proxyPixivImageUrl
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.Restrict
import com.yunfie.illustia.models.pixiv.UgoiraPlayback
import com.yunfie.illustia.models.pixiv.normalizedUgoiraDelayMillis
import com.yunfie.illustia.platform.JvmImageLoader
import com.yunfie.illustia.platform.LocalStringProvider
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_copy_image
import com.yunfie.illustia.resources.copied_image_to_clipboard
import com.yunfie.illustia.resources.copy_image_failed
import com.yunfie.illustia.resources.desktop_bookmark_private
import com.yunfie.illustia.resources.desktop_save_as
import com.yunfie.illustia.settings.AppHapticMode
import com.yunfie.illustia.ui.components.AppHapticEffect
import com.yunfie.illustia.ui.components.AppHapticPerformer
import com.yunfie.illustia.ui.components.AvatarImageRenderer
import com.yunfie.illustia.ui.components.BackHandlerRegistrar
import com.yunfie.illustia.ui.components.BookmarkHeartButton
import com.yunfie.illustia.ui.components.ClipboardServices
import com.yunfie.illustia.ui.components.IllustCardBookmarkButtonRenderer
import com.yunfie.illustia.ui.components.LocalAppHapticEffect
import com.yunfie.illustia.ui.components.LocalAppHapticMode
import com.yunfie.illustia.ui.components.LocalAppHapticPerformer
import com.yunfie.illustia.ui.components.LocalAppNavigationScrimColor
import com.yunfie.illustia.ui.components.LocalArtworkCardDecorator
import com.yunfie.illustia.ui.components.LocalAvatarImageRenderer
import com.yunfie.illustia.ui.components.LocalBackHandler
import com.yunfie.illustia.ui.components.LocalBottomSheetBackgroundColor
import com.yunfie.illustia.ui.components.LocalClipboardServices
import com.yunfie.illustia.ui.components.LocalHapticsSupported
import com.yunfie.illustia.ui.components.LocalIllustCardBookmarkButtonRenderer
import com.yunfie.illustia.ui.components.LocalIsDesktopEnvironment
import com.yunfie.illustia.ui.components.LocalPixivImageRenderer
import com.yunfie.illustia.ui.components.LocalPixivPrefetchRenderer
import com.yunfie.illustia.ui.components.LocalTextSharing
import com.yunfie.illustia.ui.components.LocalTransientBackHandler
import com.yunfie.illustia.ui.components.LocalUrlOpener
import com.yunfie.illustia.ui.components.PixivImageRenderer
import com.yunfie.illustia.ui.components.PixivImageSpec
import com.yunfie.illustia.ui.components.PixivPrefetchRenderer
import com.yunfie.illustia.ui.screens.profile.UserProfilePlatform
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.net.URI

/**
 * デスクトップ向けのプラットフォーム実装をまとめて CompositionLocal へ配る。
 *
 * 画像描画・アバター・ブックマークボタン・右クリックメニュー・クリップボード・
 * 外部 URL 起動など、Android 版で androidApp が個別に注入していた契約を、
 * ここで Coil と AWT を使って一括実装する。
 */
@Composable
fun ProvideDesktopPlatform(
    viewModel: JvmIllustiaViewModel,
    proxyBaseUrl: String,
    strings: com.yunfie.illustia.platform.StringProvider,
    content: @Composable () -> Unit,
) {
    val clipboard = remember { DesktopClipboard() }
    val imageRenderer = remember(proxyBaseUrl) { DesktopPixivImageRenderer(proxyBaseUrl) }
    val prefetchRenderer = remember(proxyBaseUrl) { DesktopPrefetchRenderer(proxyBaseUrl) }
    val avatarRenderer =
        remember(proxyBaseUrl) {
            AvatarImageRenderer { url, contentDescription, modifier, _ ->
                AsyncImage(
                    model = proxyPixivImageUrl(url, proxyBaseUrl),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = modifier,
                )
            }
        }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val copiedLabel = stringResource(Res.string.copied_image_to_clipboard)
    val failedLabel = stringResource(Res.string.copy_image_failed)
    val menuActions =
        remember(viewModel, copiedLabel, failedLabel) {
            DesktopArtworkMenuActions(
                bookmarkPrivately = { illust -> if (!illust.isBookmarked) viewModel.toggleBookmark(illust, Restrict.Private) },
                copyImage = { illust ->
                    scope.launch {
                        val url = illust.originalImageUrl ?: illust.imageUrl
                        val copied = JvmImageLoader.copyToClipboard(proxyPixivImageUrl(url, proxyBaseUrl))
                        viewModel.showMessage(if (copied) copiedLabel else failedLabel)
                    }
                },
                saveAs = { illust -> viewModel.saveImage(illust.originalImageUrl ?: illust.imageUrl, "${illust.id}") },
                message = viewModel::showMessage,
            )
        }
    val backHandler =
        remember {
            object : BackHandlerRegistrar {
                @Composable
                override fun Register(
                    enabled: Boolean,
                    onBack: () -> Unit,
                ) = Unit
            }
        }
    val haptic: (AppHapticEffect) -> Unit = { }

    CompositionLocalProvider(
        LocalPixivImageRenderer provides imageRenderer,
        LocalPixivPrefetchRenderer provides prefetchRenderer,
        LocalAvatarImageRenderer provides avatarRenderer,
        LocalArtworkCardDecorator provides
            object : com.yunfie.illustia.ui.components.ArtworkCardDecorator {
                @Composable
                override fun decorate(
                    illust: Illust,
                    modifier: Modifier,
                ): Modifier = modifier.desktopArtworkMenu(illust, menuActions)
            },
        LocalIllustCardBookmarkButtonRenderer provides
            object : IllustCardBookmarkButtonRenderer {
                @Composable
                override fun Render(
                    isBookmarked: Boolean,
                    onClick: () -> Unit,
                    modifier: Modifier,
                    onLongClick: (() -> Unit)?,
                    size: androidx.compose.ui.unit.Dp,
                    iconSize: androidx.compose.ui.unit.Dp,
                ) {
                    BookmarkHeartButton(
                        isBookmarked = isBookmarked,
                        onClick = onClick,
                        modifier = modifier,
                        onLongClick = onLongClick,
                        size = size,
                        iconSize = iconSize,
                    )
                }
            },
        LocalClipboardServices provides clipboard,
        LocalUrlOpener provides { url -> DesktopBrowser.open(url) },
        LocalTextSharing provides { text -> DesktopShare.share(text) },
        LocalBackHandler provides backHandler,
        LocalTransientBackHandler provides backHandler,
        LocalAppHapticEffect provides haptic,
        LocalAppHapticPerformer provides AppHapticPerformer { haptic(it) },
        LocalAppHapticMode provides AppHapticMode.Rich,
        LocalHapticsSupported provides false,
        LocalIsDesktopEnvironment provides true,
        LocalAppNavigationScrimColor provides MiuixTheme.colorScheme.surface,
        LocalBottomSheetBackgroundColor provides MiuixTheme.colorScheme.surfaceContainerHigh,
        LocalStringProvider provides strings,
        content = content,
    )
}

private class DesktopArtworkMenuActions(
    val bookmarkPrivately: (Illust) -> Unit,
    val copyImage: (Illust) -> Unit,
    val saveAs: (Illust) -> Unit,
    val message: (String) -> Unit,
)

/** デスクトップのうごイラ再生。フレームを Coil で順に表示する簡易プレイヤー。 */
@Composable
fun rememberDesktopUserProfilePlatform(): UserProfilePlatform =
    remember {
        object : UserProfilePlatform {
            @Composable
            override fun UgoiraPlayer(
                previewUrl: String,
                contentDescription: String?,
                loadPlayback: suspend () -> UgoiraPlayback,
                powerSaveEnabled: Boolean,
                isActive: Boolean,
                onTap: () -> Unit,
                modifier: Modifier,
            ) = DesktopUgoira(
                previewUrl = previewUrl,
                contentDescription = contentDescription,
                loadPlayback = loadPlayback,
                isActive = isActive,
                onTap = onTap,
                modifier = modifier,
            )

            @Composable
            override fun ViewerUgoira(
                previewUrl: String,
                contentDescription: String,
                loadPlayback: suspend () -> UgoiraPlayback,
                powerSaveEnabled: Boolean,
                onZoomChanged: (Boolean) -> Unit,
                onTap: () -> Unit,
                modifier: Modifier,
            ) = DesktopUgoira(
                previewUrl = previewUrl,
                contentDescription = contentDescription,
                loadPlayback = loadPlayback,
                isActive = true,
                onTap = onTap,
                modifier = modifier,
            )

            override fun readerPageDirection(
                keyEvent: Any,
                volumeKeysEnabled: Boolean,
            ): Int {
                val event = keyEvent as? java.awt.event.KeyEvent ?: return 0
                if (event.isControlDown || event.isAltDown || event.isMetaDown) return 0
                return when (event.keyCode) {
                    java.awt.event.KeyEvent.VK_RIGHT,
                    java.awt.event.KeyEvent.VK_PAGE_DOWN,
                    -> 1

                    java.awt.event.KeyEvent.VK_LEFT,
                    java.awt.event.KeyEvent.VK_PAGE_UP,
                    -> -1

                    java.awt.event.KeyEvent.VK_SPACE -> if (event.isShiftDown) -1 else 1

                    else -> 0
                }
            }

            override fun isKeyAutoRepeat(keyEvent: Any): Boolean = false
        }
    }

@Composable
private fun DesktopUgoira(
    previewUrl: String,
    contentDescription: String?,
    loadPlayback: suspend () -> UgoiraPlayback,
    isActive: Boolean,
    onTap: () -> Unit,
    modifier: Modifier,
) {
    var playback by remember(previewUrl) { mutableStateOf<UgoiraPlayback?>(null) }
    var frameIndex by remember(previewUrl) { mutableStateOf(0) }
    LaunchedEffect(previewUrl) {
        playback = runCatching { loadPlayback() }.getOrNull()
    }
    val current = playback
    if (current == null) {
        AsyncImage(
            model = previewUrl,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = modifier.combinedClickableNoRipple(onTap),
        )
        return
    }
    LaunchedEffect(current, isActive, frameIndex) {
        if (!isActive || current.frames.size <= 1) return@LaunchedEffect
        kotlinx.coroutines.delay(normalizedUgoiraDelayMillis(current.frames[frameIndex].delayMillis))
        frameIndex = (frameIndex + 1) % current.frames.size
    }
    val frame = current.frames.getOrNull(frameIndex) ?: return
    AsyncImage(
        model = frame.filePath,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier.combinedClickableNoRipple(onTap),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.combinedClickableNoRipple(onClick: () -> Unit): Modifier = this.combinedClickable(onClick = onClick)

/** AWT のクリップボード実装。 */
private class DesktopClipboard : ClipboardServices {
    override fun copyText(
        label: String,
        text: String,
    ) {
        runCatching {
            Toolkit
                .getDefaultToolkit()
                .systemClipboard
                .setContents(StringSelection(text), null)
        }
    }

    override fun copyImage(url: String): suspend () -> Boolean = { JvmImageLoader.copyToClipboard(url) }

    fun readText(): String? =
        runCatching {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (!clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                null
            } else {
                clipboard.getData(DataFlavor.stringFlavor) as? String
            }
        }.getOrNull()
}

/**
 * デスクトップの共有。共有テキストをそのまま渡す先が OS にないため、
 * 小さなダイアログで「URL を開く」「クリップボードにコピー」「メールで送る」を提供する。
 * [share] は EDT 上で同期的にダイアログを出す（呼び出し側は Compose のクリックハンドラ）。
 */
private object DesktopShare {
    fun share(text: String) {
        runCatching { showDialogOnEdt(text) }
    }

    private fun showDialogOnEdt(text: String) {
        val task =
            Runnable {
                val url = extractUrl(text)
                val options = mutableListOf<String>()
                val actions = mutableListOf<() -> Unit>()
                if (url != null) {
                    options += "URL を開く"
                    actions += { DesktopBrowser.open(url) }
                }
                options += "クリップボードにコピー"
                actions += {
                    Toolkit
                        .getDefaultToolkit()
                        .systemClipboard
                        .setContents(StringSelection(text), null)
                }
                val supportsMail =
                    runCatching {
                        Desktop.isDesktopSupported() &&
                            Desktop.getDesktop().isSupported(
                                Desktop.Action.MAIL,
                            )
                    }.getOrDefault(false)
                if (supportsMail) {
                    options += "メールで送る"
                    actions += {
                        runCatching { Desktop.getDesktop().mail(URI("mailto:?body=${encodeMailBody(text)}")) }
                    }
                }
                val choice =
                    javax.swing.JOptionPane.showOptionDialog(
                        null,
                        text,
                        "共有",
                        javax.swing.JOptionPane.DEFAULT_OPTION,
                        javax.swing.JOptionPane.PLAIN_MESSAGE,
                        null,
                        options.toTypedArray(),
                        options.first(),
                    )
                actions.getOrNull(choice)?.invoke()
            }
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            task.run()
        } else {
            javax.swing.SwingUtilities.invokeLater(task)
        }
    }

    private fun extractUrl(text: String): String? =
        text
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }

    private fun encodeMailBody(text: String): String = java.net.URLEncoder.encode(text, "UTF-8")
}

private object DesktopBrowser {
    fun open(url: String) {
        if (openWithAwt(url)) return
        // AWT の Desktop が使えない最小構成の Linux では xdg-open に委譲する。
        if (openWithCommand("xdg-open", url)) return
        openWithCommand("gio", "open", url)
    }

    private fun openWithAwt(url: String): Boolean =
        runCatching {
            if (!Desktop.isDesktopSupported()) return false
            val desktop = Desktop.getDesktop()
            if (!desktop.isSupported(Desktop.Action.BROWSE)) return false
            desktop.browse(URI(url))
            true
        }.getOrDefault(false)

    private fun openWithCommand(
        command: String,
        vararg args: String,
    ): Boolean =
        runCatching {
            ProcessBuilder(command, *args).start()
            true
        }.getOrDefault(false)
}

/** Coil を使った画像描画。Pixiv の Referer は共有の ImageLoader 側で付く。 */
private class DesktopPixivImageRenderer(
    private val proxyBaseUrl: String,
) : PixivImageRenderer {
    @Composable
    override fun Render(spec: PixivImageSpec) {
        val effectiveUrl = remember(spec.url, proxyBaseUrl) { proxyPixivImageUrl(spec.url, proxyBaseUrl) }
        if (spec.showLoadingSpinner) {
            Box(modifier = spec.modifier, contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = effectiveUrl,
                    contentDescription = spec.contentDescription,
                    contentScale = spec.contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
                com.yunfie.illustia.ui.components
                    .LoadingIndicator(modifier = Modifier.fillMaxSize(0.15f))
            }
        } else {
            AsyncImage(
                model = effectiveUrl,
                contentDescription = spec.contentDescription,
                contentScale = spec.contentScale,
                modifier = spec.modifier,
            )
        }
    }
}

private class DesktopPrefetchRenderer(
    private val proxyBaseUrl: String,
) : PixivPrefetchRenderer {
    @Composable
    override fun Prefetch(
        urls: List<String>,
        limit: Int,
    ) {
        androidx.compose.runtime.LaunchedEffect(urls, proxyBaseUrl) {
            urls
                .filter { it.isNotBlank() }
                .take(limit)
                .forEach { JvmImageLoader.prefetch(proxyPixivImageUrl(it, proxyBaseUrl)) }
        }
    }
}

/** 作品カードの右クリックメニュー。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.desktopArtworkMenu(
    illust: Illust,
    actions: DesktopArtworkMenuActions,
): Modifier {
    var menuPosition by remember(illust.id) { mutableStateOf<Offset?>(null) }
    val menuModifier =
        this.pointerInput(illust.id) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                        event.changes.forEach { it.consume() }
                        menuPosition = event.changes.first().position
                    }
                }
            }
        }
    val position = menuPosition
    if (position != null) {
        Popup(
            popupPositionProvider =
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset =
                        IntOffset(
                            (anchorBounds.left + position.x).toInt(),
                            (anchorBounds.top + position.y).toInt(),
                        )
                },
            onDismissRequest = { menuPosition = null },
            properties = PopupProperties(focusable = true),
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(min = 200.dp)
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                        .padding(vertical = 6.dp),
            ) {
                DesktopMenuItem(stringResource(Res.string.desktop_bookmark_private)) {
                    menuPosition = null
                    actions.bookmarkPrivately(illust)
                }
                DesktopMenuItem(stringResource(Res.string.action_copy_image)) {
                    menuPosition = null
                    actions.copyImage(illust)
                }
                DesktopMenuItem(stringResource(Res.string.desktop_save_as)) {
                    menuPosition = null
                    actions.saveAs(illust)
                }
            }
        }
    }
    return menuModifier
}

@Composable
private fun DesktopMenuItem(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .combinedClickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text = label, color = MiuixTheme.colorScheme.onSurface)
    }
}
