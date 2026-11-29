package com.yunfie.illustia.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.ui.screens.account.LoginActions
import com.yunfie.illustia.ui.screens.data.DataSettingsActions
import com.yunfie.illustia.ui.screens.download.DownloadSettingsActions

/** ViewModel を [DataSettingsActions] として使うための橋渡し。 */
@Composable
fun IllustiaViewModelCore.asDataSettingsActions(): DataSettingsActions =
    remember(this) {
        object : DataSettingsActions {
            override fun updateSaveViewHistory(value: Boolean) = this@asDataSettingsActions.updateSaveViewHistory(value)

            override fun updateSaveSearchHistory(value: Boolean) = this@asDataSettingsActions.updateSaveSearchHistory(value)

            override fun updateSendTelemetry(value: Boolean) = this@asDataSettingsActions.updateSendTelemetry(value)

            override fun exportManagedData(uri: String) = this@asDataSettingsActions.exportManagedData(uri)

            override fun importManagedData(uri: String) = this@asDataSettingsActions.importManagedData(uri)

            override fun clearAppCache() = this@asDataSettingsActions.clearAppCache()
        }
    }

/** ViewModel を [DownloadSettingsActions] として使うための橋渡し。 */
@Composable
fun IllustiaViewModelCore.asDownloadSettingsActions(): DownloadSettingsActions =
    remember(this) {
        object : DownloadSettingsActions {
            override fun updateDownloadFolderByArtist(value: Boolean) = this@asDownloadSettingsActions.updateDownloadFolderByArtist(value)

            override fun updateDownloadFolderByWork(value: Boolean) = this@asDownloadSettingsActions.updateDownloadFolderByWork(value)

            override fun updateDuplicateSaveMode(value: String) = this@asDownloadSettingsActions.updateDuplicateSaveMode(value)

            override fun updateUgoiraSaveFormat(value: String) = this@asDownloadSettingsActions.updateUgoiraSaveFormat(value)

            override fun updateSimultaneousDownloads(value: Int) = this@asDownloadSettingsActions.updateSimultaneousDownloads(value)

            override fun updateEmbedMetadata(enabled: Boolean) = this@asDownloadSettingsActions.updateEmbedMetadata(enabled)
        }
    }

/** ViewModel を [LoginActions] として使うための橋渡し。 */
@Composable
fun IllustiaViewModelCore.asLoginActions(): LoginActions =
    remember(this) {
        object : LoginActions {
            override fun openAccountLoginMethod() = this@asLoginActions.openAccountLoginMethod()

            override fun openWebLogin() = this@asLoginActions.openWebLogin()

            override fun updateSendTelemetry(value: Boolean) = this@asLoginActions.updateSendTelemetry(value)

            override fun updateRefreshToken(value: String) = this@asLoginActions.updateRefreshToken(value)

            override fun login() = this@asLoginActions.login()
        }
    }
