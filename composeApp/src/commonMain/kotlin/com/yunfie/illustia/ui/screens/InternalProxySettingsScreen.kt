package com.yunfie.illustia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_cancel
import com.yunfie.illustia.resources.action_save
import com.yunfie.illustia.resources.field_url
import com.yunfie.illustia.resources.internal_proxy_bypass_hosts
import com.yunfie.illustia.resources.internal_proxy_bypass_hosts_desc
import com.yunfie.illustia.resources.internal_proxy_doh_adguard
import com.yunfie.illustia.resources.internal_proxy_doh_cloudflare
import com.yunfie.illustia.resources.internal_proxy_doh_custom
import com.yunfie.illustia.resources.internal_proxy_doh_custom_url
import com.yunfie.illustia.resources.internal_proxy_doh_custom_url_hint
import com.yunfie.illustia.resources.internal_proxy_doh_google
import com.yunfie.illustia.resources.internal_proxy_doh_provider
import com.yunfie.illustia.resources.internal_proxy_doh_provider_desc
import com.yunfie.illustia.resources.internal_proxy_doh_quad9
import com.yunfie.illustia.resources.internal_proxy_doh_system
import com.yunfie.illustia.resources.internal_proxy_enable
import com.yunfie.illustia.resources.internal_proxy_enable_desc
import com.yunfie.illustia.resources.internal_proxy_host
import com.yunfie.illustia.resources.internal_proxy_port
import com.yunfie.illustia.resources.internal_proxy_section_doh
import com.yunfie.illustia.resources.internal_proxy_section_proxy
import com.yunfie.illustia.resources.internal_proxy_settings_title
import com.yunfie.illustia.resources.internal_proxy_type
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.ui.components.AppDialog
import com.yunfie.illustia.ui.components.AppTopAppBar
import com.yunfie.illustia.ui.components.BackNavigationHandler
import com.yunfie.illustia.ui.components.DividerLine
import com.yunfie.illustia.ui.components.ElevatedPanel
import com.yunfie.illustia.ui.components.HeaderIcon
import com.yunfie.illustia.ui.components.MiuixSpacing
import com.yunfie.illustia.ui.components.Section
import com.yunfie.illustia.ui.components.SettingDropdownRow
import com.yunfie.illustia.ui.components.SettingLinkRow
import com.yunfie.illustia.ui.components.SettingSwitchRow
import com.yunfie.illustia.ui.components.dialogBottomInsets
import com.yunfie.illustia.ui.components.overlayActionButtonColors
import com.yunfie.illustia.ui.screens.network.InternalProxyActions
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val DOH_PROVIDERS = listOf("system", "cloudflare", "google", "quad9", "adguard", "custom")
private val PROXY_TYPES = listOf("HTTP", "SOCKS")

@Composable
fun InternalProxySettingsScreen(
    settings: AppSettings,
    viewModel: InternalProxyActions,
    onBack: () -> Unit,
) {
    BackNavigationHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()

    var showCustomDohDialog by remember { mutableStateOf(false) }
    var customDohInput by remember { mutableStateOf(settings.dohCustomUrl) }

    var showProxyHostDialog by remember { mutableStateOf(false) }
    var proxyHostInput by remember { mutableStateOf(settings.internalProxyHost) }

    var showProxyPortDialog by remember { mutableStateOf(false) }
    var proxyPortInput by remember { mutableStateOf(settings.internalProxyPort.toString()) }

    var showBypassHostsDialog by remember { mutableStateOf(false) }
    var bypassHostsInput by remember { mutableStateOf(settings.internalProxyBypassHosts) }

    Scaffold(
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            AppTopAppBar(
                title = stringResource(Res.string.internal_proxy_settings_title),
                largeTitle = stringResource(Res.string.internal_proxy_settings_title),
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
                    start = 16.dp,
                    end = 16.dp,
                    top = scaffoldPadding.calculateTopPadding() + MiuixSpacing.ListTop,
                    bottom = 96.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(MiuixSpacing.ItemGap),
        ) {
            item {
                Section(stringResource(Res.string.internal_proxy_section_doh)) {
                    ElevatedPanel {
                        SettingDropdownRow(
                            title = stringResource(Res.string.internal_proxy_doh_provider),
                            summary = stringResource(Res.string.internal_proxy_doh_provider_desc),
                            values = DOH_PROVIDERS,
                            selected = settings.dohProvider,
                            label = { dohProviderLabel(it) },
                            onSelect = { selected ->
                                viewModel.updateDohProvider(selected)
                                if (selected == "custom") {
                                    customDohInput = settings.dohCustomUrl
                                    showCustomDohDialog = true
                                }
                            },
                        )
                        if (settings.dohProvider == "custom") {
                            DividerLine()
                            SettingLinkRow(
                                title = stringResource(Res.string.internal_proxy_doh_custom_url),
                                summary =
                                    settings.dohCustomUrl.ifBlank {
                                        stringResource(Res.string.internal_proxy_doh_custom_url_hint)
                                    },
                                onClick = {
                                    customDohInput = settings.dohCustomUrl
                                    showCustomDohDialog = true
                                },
                            )
                        }
                    }
                }
            }

            item {
                Section(stringResource(Res.string.internal_proxy_section_proxy)) {
                    ElevatedPanel {
                        SettingSwitchRow(
                            title = stringResource(Res.string.internal_proxy_enable),
                            summary = stringResource(Res.string.internal_proxy_enable_desc),
                            checked = settings.internalProxyEnabled,
                            onCheckedChange = viewModel::updateInternalProxyEnabled,
                        )
                        if (settings.internalProxyEnabled) {
                            DividerLine()
                            SettingDropdownRow(
                                title = stringResource(Res.string.internal_proxy_type),
                                values = PROXY_TYPES,
                                selected = settings.internalProxyType,
                                label = { it },
                                onSelect = viewModel::updateInternalProxyType,
                            )
                            DividerLine()
                            SettingLinkRow(
                                title = stringResource(Res.string.internal_proxy_host),
                                summary = settings.internalProxyHost.ifBlank { "127.0.0.1" },
                                onClick = {
                                    proxyHostInput = settings.internalProxyHost
                                    showProxyHostDialog = true
                                },
                            )
                            DividerLine()
                            SettingLinkRow(
                                title = stringResource(Res.string.internal_proxy_port),
                                summary = settings.internalProxyPort.toString(),
                                onClick = {
                                    proxyPortInput = settings.internalProxyPort.toString()
                                    showProxyPortDialog = true
                                },
                            )
                            DividerLine()
                            SettingLinkRow(
                                title = stringResource(Res.string.internal_proxy_bypass_hosts),
                                summary = settings.internalProxyBypassHosts.ifBlank { "localhost, 127.0.0.1" },
                                onClick = {
                                    bypassHostsInput = settings.internalProxyBypassHosts
                                    showBypassHostsDialog = true
                                },
                            )
                        }
                    }
                }
            }
        }

        if (showCustomDohDialog) {
            AppDialog(
                show = showCustomDohDialog,
                title = stringResource(Res.string.internal_proxy_doh_custom_url),
                onDismissRequest = { showCustomDohDialog = false },
                defaultWindowInsetsPadding = false,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(dialogBottomInsets()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TextField(
                        value = customDohInput,
                        onValueChange = { customDohInput = it },
                        label = stringResource(Res.string.field_url),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { showCustomDohDialog = false },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                        Button(
                            onClick = {
                                viewModel.updateDohCustomUrl(customDohInput.trim())
                                showCustomDohDialog = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_save), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (showProxyHostDialog) {
            AppDialog(
                show = showProxyHostDialog,
                title = stringResource(Res.string.internal_proxy_host),
                onDismissRequest = { showProxyHostDialog = false },
                defaultWindowInsetsPadding = false,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(dialogBottomInsets()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TextField(
                        value = proxyHostInput,
                        onValueChange = { proxyHostInput = it },
                        label = stringResource(Res.string.internal_proxy_host),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { showProxyHostDialog = false },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                        Button(
                            onClick = {
                                viewModel.updateInternalProxyHost(proxyHostInput.trim())
                                showProxyHostDialog = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_save), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (showProxyPortDialog) {
            AppDialog(
                show = showProxyPortDialog,
                title = stringResource(Res.string.internal_proxy_port),
                onDismissRequest = { showProxyPortDialog = false },
                defaultWindowInsetsPadding = false,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(dialogBottomInsets()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TextField(
                        value = proxyPortInput,
                        onValueChange = { proxyPortInput = it.filter { char -> char.isDigit() } },
                        label = stringResource(Res.string.internal_proxy_port),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { showProxyPortDialog = false },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                        Button(
                            onClick = {
                                val port = proxyPortInput.toIntOrNull()?.coerceIn(1, 65535) ?: 8080
                                viewModel.updateInternalProxyPort(port)
                                showProxyPortDialog = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_save), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (showBypassHostsDialog) {
            AppDialog(
                show = showBypassHostsDialog,
                title = stringResource(Res.string.internal_proxy_bypass_hosts),
                summary = stringResource(Res.string.internal_proxy_bypass_hosts_desc),
                onDismissRequest = { showBypassHostsDialog = false },
                defaultWindowInsetsPadding = false,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(dialogBottomInsets()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TextField(
                        value = bypassHostsInput,
                        onValueChange = { bypassHostsInput = it },
                        label = stringResource(Res.string.internal_proxy_bypass_hosts),
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { showBypassHostsDialog = false },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                        Button(
                            onClick = {
                                viewModel.updateInternalProxyBypassHosts(bypassHostsInput.trim())
                                showBypassHostsDialog = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = overlayActionButtonColors(),
                        ) {
                            Text(stringResource(Res.string.action_save), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun dohProviderLabel(value: String): String =
    when (value) {
        "system" -> stringResource(Res.string.internal_proxy_doh_system)
        "cloudflare" -> stringResource(Res.string.internal_proxy_doh_cloudflare)
        "google" -> stringResource(Res.string.internal_proxy_doh_google)
        "quad9" -> stringResource(Res.string.internal_proxy_doh_quad9)
        "adguard" -> stringResource(Res.string.internal_proxy_doh_adguard)
        "custom" -> stringResource(Res.string.internal_proxy_doh_custom)
        else -> value
    }
