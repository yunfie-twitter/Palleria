package com.yunfie.illustia.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunfie.illustia.ConnectionTestState
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.data.PixivImageProxyOptions
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.app_name
import com.yunfie.illustia.resources.general_language
import com.yunfie.illustia.resources.image_pixiv_network_mode
import com.yunfie.illustia.resources.image_proxy_custom
import com.yunfie.illustia.resources.image_proxy_custom_dialog_summary
import com.yunfie.illustia.resources.image_proxy_custom_dialog_title
import com.yunfie.illustia.resources.image_proxy_title
import com.yunfie.illustia.resources.setup_compat
import com.yunfie.illustia.resources.setup_compat_desc
import com.yunfie.illustia.resources.setup_ech
import com.yunfie.illustia.resources.setup_ech_desc
import com.yunfie.illustia.resources.setup_help
import com.yunfie.illustia.resources.setup_help_title
import com.yunfie.illustia.resources.setup_intro
import com.yunfie.illustia.resources.setup_language_title
import com.yunfie.illustia.resources.setup_network_ping_checking
import com.yunfie.illustia.resources.setup_network_ping_failed
import com.yunfie.illustia.resources.setup_network_ping_ok
import com.yunfie.illustia.resources.setup_network_suggest_ech
import com.yunfie.illustia.resources.setup_network_switch_ech_button
import com.yunfie.illustia.resources.setup_network_title
import com.yunfie.illustia.resources.setup_next
import com.yunfie.illustia.resources.setup_official_images
import com.yunfie.illustia.resources.setup_previous
import com.yunfie.illustia.resources.setup_progress
import com.yunfie.illustia.resources.setup_safety_r18
import com.yunfie.illustia.resources.setup_safety_r18g
import com.yunfie.illustia.resources.setup_safety_title
import com.yunfie.illustia.resources.setup_standard
import com.yunfie.illustia.resources.setup_standard_desc
import com.yunfie.illustia.resources.setup_theme_and_safety_title
import com.yunfie.illustia.resources.setup_theme_dark
import com.yunfie.illustia.resources.setup_theme_light
import com.yunfie.illustia.resources.setup_theme_system
import com.yunfie.illustia.resources.setup_theme_title
import com.yunfie.illustia.resources.setup_welcome
import com.yunfie.illustia.settings.AppLanguage
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.appLanguageLabelRes
import com.yunfie.illustia.ui.components.AppDialog
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.screens.account.LoginActions
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val SETUP_TRANSITION_MILLIS = 300

/** 0: 言語 / 1: ネットワーク / 2: 外観と安全性 / 3: ログイン */
private const val LOGIN_PAGE = 3
private const val SETUP_PAGE_COUNT = 4

@Composable
fun OnboardingScreen(
    state: IllustiaUiState,
    actions: OnboardingActions,
    loginActions: LoginActions,
    appLogo: Painter,
    onRefreshTokenLogin: () -> Unit,
    showTokenLogin: Boolean = false,
    onTokenLoginDismiss: () -> Unit = {},
) {
    // この画面だけはトークンログインのシートに状態全体を渡すため state を受け取り続ける。
    // 言語・ネットワーク設定の子は設定だけを必要とするので settings に絞って渡す。
    val settings = state.settings
    // Start each new onboarding visit at language selection, even after settings migration.
    // Save only the current visit so rotation and language changes do not reset progress.
    var page by rememberSaveable { mutableIntStateOf(0) }
    val transition = updateTransition(page, label = "onboarding-page")
    val pageState = rememberSaveableStateHolder()
    val canNavigate = transition.currentState == page && !transition.isRunning
    val goBack: () -> Unit = {
        if (transition.currentState == page && !transition.isRunning) page = (page - 1).coerceAtLeast(0)
    }
    BackNavigationHandler(enabled = page > 0 && !showTokenLogin, onBack = goBack)
    Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)) {
        transition.AnimatedContent(
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            transitionSpec = {
                val direction =
                    if (targetState > initialState) {
                        AnimatedContentTransitionScope.SlideDirection.Start
                    } else {
                        AnimatedContentTransitionScope.SlideDirection.End
                    }
                (
                    slideIntoContainer(direction, tween(SETUP_TRANSITION_MILLIS, easing = FastOutSlowInEasing)) +
                        fadeIn(tween(SETUP_TRANSITION_MILLIS))
                ) togetherWith
                    (
                        slideOutOfContainer(direction, tween(SETUP_TRANSITION_MILLIS, easing = FastOutSlowInEasing)) +
                            fadeOut(tween(SETUP_TRANSITION_MILLIS))
                    )
            },
        ) { displayedPage ->
            pageState.SaveableStateProvider(displayedPage) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    if (displayedPage == LOGIN_PAGE) {
                        OnboardingLoginScreen(
                            state = state,
                            viewModel = loginActions,
                            onRefreshTokenLogin = onRefreshTokenLogin,
                            showTokenLogin = showTokenLogin,
                            onTokenLoginDismiss = onTokenLoginDismiss,
                            onContinueAsGuest = actions::continueAsGuest,
                        )
                    } else {
                        Column(
                            Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxSize()
                                .statusBarsPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            Text(
                                stringResource(
                                    when (displayedPage) {
                                        0 -> Res.string.setup_language_title
                                        1 -> Res.string.setup_network_title
                                        else -> Res.string.setup_theme_and_safety_title
                                    },
                                ),
                                fontSize = 32.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onBackground,
                            )
                            when (displayedPage) {
                                0 -> LanguageSetup(settings, actions, appLogo)
                                1 -> NetworkSetup(settings, actions, state.connectionTestState)
                                else -> ThemeAndSafetySetup(settings, actions)
                            }
                        }
                    }
                }
            }
        }
        SetupNavigation(page, enabled = canNavigate, onBack = goBack, onNext = {
            if (transition.currentState == page && !transition.isRunning && page < LOGIN_PAGE) {
                if (page == LOGIN_PAGE - 1) actions.completeOnboardingSetup()
                page++
            }
        })
    }
}

@Composable
private fun LanguageSetup(
    settings: AppSettings,
    actions: OnboardingActions,
    appLogo: Painter,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(
            appLogo,
            contentDescription = null,
            modifier = Modifier.size(88.dp).clip(RoundedCornerShape(20.dp)),
        )
        Text(
            stringResource(Res.string.setup_welcome, stringResource(Res.string.app_name)),
            style = MiuixTheme.textStyles.title3,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.setup_intro),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            style = MiuixTheme.textStyles.body1,
        )
    }
    SetupSectionLabel(stringResource(Res.string.general_language))
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(0.dp)) {
        AppLanguage.entries.forEach { language ->
            RadioButtonPreference(
                title = stringResource(appLanguageLabelRes(language.value)),
                summary = language.languageTag,
                selected = settings.appLanguage == language.value,
                onClick = { actions.updateAppLanguage(language.value) },
            )
        }
    }
}

@Composable
private fun NetworkSetup(
    settings: AppSettings,
    actions: OnboardingActions,
    connectionTestState: ConnectionTestState,
) {
    var showCustomProxyDialog by remember { mutableStateOf(false) }
    val current = settings.pixivImageProxyBaseUrl
    val isCustomActive = current.isNotBlank() && PixivImageProxyOptions.none { it.baseUrl == current }
    SetupSectionLabel(stringResource(Res.string.image_proxy_title))
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(0.dp)) {
        RadioButtonPreference(
            title = stringResource(Res.string.setup_official_images),
            summary = "i.pximg.net",
            selected = current.isEmpty(),
            onClick = { actions.updatePixivImageProxyBaseUrl("") },
        )
        PixivImageProxyOptions.forEach { proxy ->
            RadioButtonPreference(
                title = proxy.name,
                summary = proxy.baseUrl,
                selected = current == proxy.baseUrl,
                onClick = { actions.updatePixivImageProxyBaseUrl(proxy.baseUrl) },
            )
        }
        RadioButtonPreference(
            title = stringResource(Res.string.image_proxy_custom),
            summary = if (isCustomActive) current else "",
            selected = isCustomActive,
            onClick = { showCustomProxyDialog = true },
        )
    }
    SetupSectionLabel(stringResource(Res.string.image_pixiv_network_mode))
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(0.dp)) {
        listOf(
            Triple("standard", Res.string.setup_standard, Res.string.setup_standard_desc),
            Triple("compat", Res.string.setup_compat, Res.string.setup_compat_desc),
            Triple("ech", Res.string.setup_ech, Res.string.setup_ech_desc),
        ).forEach { (mode, title, summary) ->
            RadioButtonPreference(
                title = stringResource(title),
                summary = stringResource(summary),
                selected = settings.pixivNetworkMode == mode,
                onClick = { actions.updatePixivNetworkMode(mode) },
            )
        }
    }
    ConnectionTestCard(
        state = connectionTestState,
        onTest = actions::testPixivConnection,
        onSwitchToEch = { actions.updatePixivNetworkMode("ech") },
    )
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.setup_help_title), fontWeight = FontWeight.Bold, style = MiuixTheme.textStyles.title4)
            Text(stringResource(Res.string.setup_help), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
    if (showCustomProxyDialog) {
        AppDialog(
            show = showCustomProxyDialog,
            title = stringResource(Res.string.image_proxy_custom_dialog_title),
            summary = stringResource(Res.string.image_proxy_custom_dialog_summary),
            backgroundColor = MiuixTheme.colorScheme.surfaceContainerHighest,
            onDismissRequest = { showCustomProxyDialog = false },
        ) {
            CustomProxyDialogContent(
                initial = if (isCustomActive) current else "",
                onConfirm = { url ->
                    actions.updatePixivImageProxyBaseUrl(url)
                    showCustomProxyDialog = false
                },
                onCancel = { showCustomProxyDialog = false },
            )
        }
    }
}

@Composable
private fun CustomProxyDialogContent(
    initial: String,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = "https://",
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onCancel,
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(vertical = 12.dp),
            ) {
                Text(stringResource(Res.string.setup_previous), fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onConfirm(normalizeProxyUrl(text)) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
                insideMargin = PaddingValues(vertical = 12.dp),
            ) {
                Text("OK", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** HTTPS を強制し、末尾スラッシュを補う。空入力なら公式（空文字）に戻す。 */
private fun normalizeProxyUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val withScheme =
        when {
            trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
            else -> "https://$trimmed"
        }
    return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
}

@Composable
private fun ConnectionTestCard(
    state: ConnectionTestState,
    onTest: () -> Unit,
    onSwitchToEch: () -> Unit,
) {
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state) {
                is ConnectionTestState.Testing -> {
                    Text(
                        stringResource(Res.string.setup_network_ping_checking),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }

                is ConnectionTestState.Success -> {
                    Text(
                        stringResource(Res.string.setup_network_ping_ok),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }

                is ConnectionTestState.Failed -> {
                    Text(
                        stringResource(Res.string.setup_network_ping_failed),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (state.mode != "ech") {
                        Text(
                            stringResource(Res.string.setup_network_suggest_ech),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Button(onClick = onSwitchToEch, colors = ButtonDefaults.buttonColorsPrimary()) {
                            Text(stringResource(Res.string.setup_network_switch_ech_button))
                        }
                    }
                }

                else -> {
                }
            }
            if (state !is ConnectionTestState.Testing) {
                Button(onClick = onTest) {
                    Text(stringResource(Res.string.setup_network_title))
                }
            }
        }
    }
}

@Composable
private fun ThemeAndSafetySetup(
    settings: AppSettings,
    actions: OnboardingActions,
) {
    SetupSectionLabel(stringResource(Res.string.setup_theme_title))
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(0.dp)) {
        listOf(
            "system" to Res.string.setup_theme_system,
            "light" to Res.string.setup_theme_light,
            "dark" to Res.string.setup_theme_dark,
        ).forEach { (mode, label) ->
            RadioButtonPreference(
                title = stringResource(label),
                selected = settings.themeMode == mode,
                onClick = { actions.updateThemeMode(mode) },
            )
        }
    }
    SetupSectionLabel(stringResource(Res.string.setup_safety_title))
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, insideMargin = PaddingValues(0.dp)) {
        CheckboxPreference(
            title = stringResource(Res.string.setup_safety_r18),
            checked = settings.allowR18,
            onCheckedChange = { actions.updateAllowR18(it) },
        )
        CheckboxPreference(
            title = stringResource(Res.string.setup_safety_r18g),
            checked = settings.allowR18G,
            onCheckedChange = { actions.updateAllowR18G(it) },
        )
    }
}

@Composable
private fun SetupSectionLabel(title: String) {
    Text(
        title,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun SetupNavigation(
    page: Int,
    enabled: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val progress = stringResource(Res.string.setup_progress, page + 1, SETUP_PAGE_COUNT)
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f)) {
            if (page > 0) Button(onClick = onBack, enabled = enabled) { Text(stringResource(Res.string.setup_previous)) }
        }
        Row(Modifier.semantics { contentDescription = progress }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(SETUP_PAGE_COUNT) { index ->
                val indicatorWidth by animateDpAsState(
                    targetValue = if (page == index) 24.dp else 8.dp,
                    animationSpec = tween(SETUP_TRANSITION_MILLIS),
                    label = "onboarding-indicator-width",
                )
                val indicatorColor by animateColorAsState(
                    targetValue =
                        if (page == index) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.surfaceContainerHighest
                        },
                    animationSpec = tween(SETUP_TRANSITION_MILLIS),
                    label = "onboarding-indicator-color",
                )
                Box(Modifier.size(width = indicatorWidth, height = 8.dp).background(indicatorColor, CircleShape))
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (page < LOGIN_PAGE) {
                Button(onClick = onNext, enabled = enabled, colors = ButtonDefaults.buttonColorsPrimary()) {
                    Text(stringResource(Res.string.setup_next))
                }
            }
        }
    }
}
