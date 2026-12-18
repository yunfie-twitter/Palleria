package com.yunfie.illustia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_reset
import com.yunfie.illustia.resources.feature_flags_reset
import com.yunfie.illustia.resources.feature_flags_reset_confirm
import com.yunfie.illustia.resources.feature_flags_section_desc
import com.yunfie.illustia.resources.feature_flags_title
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.descRes
import com.yunfie.illustia.settings.titleRes
import com.yunfie.illustia.ui.components.AppTopAppBar
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.components.DividerLine
import com.yunfie.illustia.ui.components.ElevatedPanel
import com.yunfie.illustia.ui.components.HeaderIcon
import com.yunfie.illustia.ui.components.MiuixConfirmDialog
import com.yunfie.illustia.ui.components.MiuixSpacing
import com.yunfie.illustia.ui.components.Section
import com.yunfie.illustia.ui.components.SettingSwitchRow
import com.yunfie.illustia.ui.screens.settings.SettingsActions
import com.yunfie.illustia.ui.screens.settings.groupedFeatureFlags
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import org.jetbrains.compose.resources.stringResource as resString

@Composable
fun FeatureFlagsScreen(
    settings: AppSettings,
    viewModel: SettingsActions,
    onBack: () -> Unit,
) {
    BackNavigationHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    var showResetDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            AppTopAppBar(
                title = resString(Res.string.feature_flags_title),
                largeTitle = resString(Res.string.feature_flags_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    HeaderIcon(MiuixIcons.Back, onClick = onBack)
                },
                actions = {
                    HeaderIcon(
                        icon = MiuixIcons.Delete,
                        contentDescription = resString(Res.string.feature_flags_reset),
                        onClick = { showResetDialog = true },
                    )
                },
            )
        },
    ) { scaffoldPadding ->
        val groups = remember { groupedFeatureFlags() }
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .background(MiuixTheme.colorScheme.surface),
            contentPadding =
                PaddingValues(
                    start = MiuixSpacing.ScreenHorizontal,
                    end = MiuixSpacing.ScreenHorizontal,
                    top = scaffoldPadding.calculateTopPadding() + MiuixSpacing.ListTop,
                    bottom = 96.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(MiuixSpacing.ItemGap),
        ) {
            item {
                Text(
                    text = resString(Res.string.feature_flags_section_desc),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = MiuixSpacing.SectionTitleGap),
                )
            }

            groups.forEach { (category, flags) ->
                item(key = category.name) {
                    Section(resString(category.titleRes)) {
                        ElevatedPanel(contentPadding = PaddingValues(0.dp)) {
                            flags.forEachIndexed { index, flag ->
                                SettingSwitchRow(
                                    title = resString(flag.titleRes),
                                    summary = resString(flag.descRes),
                                    checked = flag.resolve(settings),
                                    onCheckedChange = { enabled ->
                                        viewModel.updateFeatureFlag(flag, enabled)
                                    },
                                )
                                if (index < flags.lastIndex) {
                                    DividerLine()
                                }
                            }
                        }
                    }
                }
            }
        }

        MiuixConfirmDialog(
            show = showResetDialog,
            title = resString(Res.string.feature_flags_reset),
            summary = resString(Res.string.feature_flags_reset_confirm),
            confirmText = resString(Res.string.action_reset),
            onConfirm = {
                viewModel.resetFeatureFlags()
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false },
        )
    }
}
