package com.yunfie.illustia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.decodeMutedTagCombo
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_add
import com.yunfie.illustia.resources.action_close
import com.yunfie.illustia.resources.mute_add_combo_label
import com.yunfie.illustia.resources.mute_add_combo_title
import com.yunfie.illustia.resources.mute_add_pattern_label
import com.yunfie.illustia.resources.mute_add_pattern_title
import com.yunfie.illustia.resources.mute_add_tag_label
import com.yunfie.illustia.resources.mute_add_tag_title
import com.yunfie.illustia.resources.mute_combo_invalid
import com.yunfie.illustia.resources.mute_combos_empty
import com.yunfie.illustia.resources.mute_illust_id
import com.yunfie.illustia.resources.mute_pattern_invalid
import com.yunfie.illustia.resources.mute_patterns_empty
import com.yunfie.illustia.resources.mute_section_combos
import com.yunfie.illustia.resources.mute_section_patterns
import com.yunfie.illustia.resources.mute_section_tags
import com.yunfie.illustia.resources.mute_section_users
import com.yunfie.illustia.resources.mute_section_works
import com.yunfie.illustia.resources.mute_settings_title
import com.yunfie.illustia.resources.mute_tags_empty
import com.yunfie.illustia.resources.mute_user_id
import com.yunfie.illustia.resources.mute_users_empty
import com.yunfie.illustia.resources.mute_works_empty
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.ui.components.AppBottomSheet
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.components.BottomSheetInsideMargin
import com.yunfie.illustia.ui.components.HeaderIcon
import com.yunfie.illustia.ui.components.LocalBottomSheetBackgroundColor
import com.yunfie.illustia.ui.components.Section
import com.yunfie.illustia.ui.components.overlayActionButtonColors
import com.yunfie.illustia.ui.screens.mute.MuteActions
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun MuteSettingsScreen(
    settings: AppSettings,
    viewModel: MuteActions,
    onBack: () -> Unit,
) {
    BackNavigationHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    var showAddTagSheet by remember { mutableStateOf(false) }
    var showAddPatternSheet by remember { mutableStateOf(false) }
    var showAddComboSheet by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.mute_settings_title),
                largeTitle = stringResource(Res.string.mute_settings_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    HeaderIcon(MiuixIcons.Back, onClick = onBack)
                },
            )
        },
    ) { scaffoldPadding ->
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .background(MiuixTheme.colorScheme.surface),
            contentPadding =
                PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = scaffoldPadding.calculateTopPadding() + 14.dp,
                    bottom = 96.dp,
                ),
        ) {
            item {
                Section(stringResource(Res.string.mute_section_users)) {
                    if (settings.mutedUsers.isEmpty()) {
                        Text(
                            stringResource(Res.string.mute_users_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            items(settings.mutedUsers, key = { "user_$it" }, contentType = { "muted_user" }) { userId ->
                MuteItemRow(text = stringResource(Res.string.mute_user_id, userId)) {
                    viewModel.unmuteUser(userId)
                }
            }

            item { Spacer(Modifier.height(24.dp)) }

            item {
                Section(stringResource(Res.string.mute_section_works)) {
                    if (settings.mutedIllusts.isEmpty()) {
                        Text(
                            stringResource(Res.string.mute_works_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            items(settings.mutedIllusts, key = { "illust_$it" }, contentType = { "muted_illust" }) { illustId ->
                MuteItemRow(text = stringResource(Res.string.mute_illust_id, illustId)) {
                    viewModel.unmuteIllust(illustId)
                }
            }

            item { Spacer(Modifier.height(24.dp)) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SmallTitle(text = stringResource(Res.string.mute_section_tags))
                        IconButton(onClick = { showAddTagSheet = true }) {
                            Icon(
                                imageVector = MiuixIcons.Add,
                                contentDescription = stringResource(Res.string.action_add),
                            )
                        }
                    }
                    if (settings.mutedTags.isEmpty()) {
                        Text(
                            stringResource(Res.string.mute_tags_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            items(settings.mutedTags, key = { "tag_$it" }, contentType = { "muted_tag" }) { tag ->
                MuteItemRow(text = "#$tag") {
                    viewModel.unmuteTag(tag)
                }
            }

            item { Spacer(Modifier.height(24.dp)) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SmallTitle(text = stringResource(Res.string.mute_section_patterns))
                        IconButton(onClick = { showAddPatternSheet = true }) {
                            Icon(
                                imageVector = MiuixIcons.Add,
                                contentDescription = stringResource(Res.string.action_add),
                            )
                        }
                    }
                    if (settings.mutedTagPatterns.isEmpty()) {
                        Text(
                            stringResource(Res.string.mute_patterns_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            items(settings.mutedTagPatterns, key = { "pattern_$it" }, contentType = { "muted_pattern" }) { pattern ->
                MuteItemRow(text = "/$pattern/") {
                    viewModel.unmuteTagPattern(pattern)
                }
            }

            item { Spacer(Modifier.height(24.dp)) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SmallTitle(text = stringResource(Res.string.mute_section_combos))
                        IconButton(onClick = { showAddComboSheet = true }) {
                            Icon(
                                imageVector = MiuixIcons.Add,
                                contentDescription = stringResource(Res.string.action_add),
                            )
                        }
                    }
                    if (settings.mutedTagCombos.isEmpty()) {
                        Text(
                            stringResource(Res.string.mute_combos_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            items(settings.mutedTagCombos, key = { "combo_$it" }, contentType = { "muted_combo" }) { combo ->
                MuteItemRow(text = decodeMutedTagCombo(combo).joinToString(" + ")) {
                    viewModel.unmuteTagCombo(combo)
                }
            }
        }
    }

    AddMuteTagSheet(
        show = showAddTagSheet,
        onDismiss = { showAddTagSheet = false },
        onAdd = { tag ->
            viewModel.muteTag(tag)
            showAddTagSheet = false
        },
    )
    AddMutePatternSheet(
        show = showAddPatternSheet,
        onDismiss = { showAddPatternSheet = false },
        onAdd = { pattern ->
            viewModel.muteTagPattern(pattern)
            showAddPatternSheet = false
        },
    )
    AddMuteComboSheet(
        show = showAddComboSheet,
        onDismiss = { showAddComboSheet = false },
        onAdd = { tags ->
            viewModel.muteTagCombo(tags)
            showAddComboSheet = false
        },
    )
}

@Composable
private fun sheetBottomInsetDp() =
    with(LocalDensity.current) {
        maxOf(
            WindowInsets.navigationBars.getBottom(this),
            WindowInsets.ime.getBottom(this),
        ).toDp()
    }

@Composable
fun MuteItemRow(
    text: String,
    onDelete: () -> Unit,
) {
    BasicComponent(
        title = text,
        modifier = Modifier.fillMaxWidth(),
        endActions = {
            HeaderIcon(MiuixIcons.Delete, onClick = onDelete)
        },
    )
}

@Composable
private fun AddMuteTagSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    if (!show) return

    val bottomInset = sheetBottomInsetDp()
    var tagInput by remember { mutableStateOf("") }

    AppBottomSheet(
        show = true,
        modifier = Modifier.scrollEndHaptic(),
        title = stringResource(Res.string.mute_add_tag_title),
        backgroundColor = LocalBottomSheetBackgroundColor.current,
        startAction = {
            IconButton(onClick = onDismiss) {
                Icon(imageVector = MiuixIcons.Close, contentDescription = stringResource(Res.string.action_close))
            }
        },
        onDismissRequest = onDismiss,
        insideMargin = BottomSheetInsideMargin,
        defaultWindowInsetsPadding = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomInset)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TextField(
                value = tagInput,
                onValueChange = { tagInput = it },
                label = stringResource(Res.string.mute_add_tag_label),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val normalized = tagInput.trim().removePrefix("#").trim()
                    if (normalized.isNotEmpty()) {
                        onAdd(normalized)
                        tagInput = ""
                    }
                },
                enabled =
                    tagInput
                        .trim()
                        .removePrefix("#")
                        .trim()
                        .isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                colors = overlayActionButtonColors(),
            ) {
                Text(stringResource(Res.string.action_add), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AddMutePatternSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    if (!show) return

    val bottomInset = sheetBottomInsetDp()
    var patternInput by remember { mutableStateOf("") }
    val pattern = patternInput.trim()
    val valid = pattern.isNotEmpty() && runCatching { Regex(pattern) }.isSuccess

    AppBottomSheet(
        show = true,
        modifier = Modifier.scrollEndHaptic(),
        title = stringResource(Res.string.mute_add_pattern_title),
        backgroundColor = LocalBottomSheetBackgroundColor.current,
        startAction = {
            IconButton(onClick = onDismiss) {
                Icon(imageVector = MiuixIcons.Close, contentDescription = stringResource(Res.string.action_close))
            }
        },
        onDismissRequest = onDismiss,
        insideMargin = BottomSheetInsideMargin,
        defaultWindowInsetsPadding = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomInset)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TextField(
                value = patternInput,
                onValueChange = { patternInput = it },
                label = stringResource(Res.string.mute_add_pattern_label),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (pattern.isNotEmpty() && !valid) {
                Text(
                    stringResource(Res.string.mute_pattern_invalid),
                    color = MiuixTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    if (valid) {
                        onAdd(pattern)
                        patternInput = ""
                    }
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
                colors = overlayActionButtonColors(),
            ) {
                Text(stringResource(Res.string.action_add), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AddMuteComboSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onAdd: (List<String>) -> Unit,
) {
    if (!show) return

    val bottomInset = sheetBottomInsetDp()
    var comboInput by remember { mutableStateOf("") }
    val tags =
        comboInput
            .split(',', '、', '，', '+', '＋', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    val valid = tags.size >= 2

    AppBottomSheet(
        show = true,
        modifier = Modifier.scrollEndHaptic(),
        title = stringResource(Res.string.mute_add_combo_title),
        backgroundColor = LocalBottomSheetBackgroundColor.current,
        startAction = {
            IconButton(onClick = onDismiss) {
                Icon(imageVector = MiuixIcons.Close, contentDescription = stringResource(Res.string.action_close))
            }
        },
        onDismissRequest = onDismiss,
        insideMargin = BottomSheetInsideMargin,
        defaultWindowInsetsPadding = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomInset)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TextField(
                value = comboInput,
                onValueChange = { comboInput = it },
                label = stringResource(Res.string.mute_add_combo_label),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (tags.isNotEmpty() && !valid) {
                Text(
                    stringResource(Res.string.mute_combo_invalid),
                    color = MiuixTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    if (valid) {
                        onAdd(tags)
                        comboInput = ""
                    }
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
                colors = overlayActionButtonColors(),
            ) {
                Text(stringResource(Res.string.action_add), fontWeight = FontWeight.Bold)
            }
        }
    }
}
