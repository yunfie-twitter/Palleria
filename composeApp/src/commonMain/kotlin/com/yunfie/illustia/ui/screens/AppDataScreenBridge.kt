package com.yunfie.illustia.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.platform.AppServices
import com.yunfie.illustia.ui.screens.AppDataScreen as SharedAppDataScreen

/**
 * ViewModel を [AppDataActions] に橋渡しして共有の AppData 画面を描く。
 *
 * 画面本体は共通ソースにあり、[AppServices] はホスト（Android / iOS）が用意する。
 */
@Composable
fun AppDataScreen(
    state: IllustiaUiState,
    services: AppServices,
    viewModel: IllustiaViewModelCore,
    onBack: () -> Unit,
) {
    val actions =
        remember(viewModel) {
            object : AppDataActions {
                override fun clearAppCache() = viewModel.clearAppCache()

                override fun clearViewHistory() = viewModel.clearViewHistory()

                override fun clearSearchHistory() = viewModel.clearSearchHistory()

                override fun clearFavoriteTags() = viewModel.clearFavoriteTags()

                override fun clearMuteData() = viewModel.clearMuteData()
            }
        }
    SharedAppDataScreen(
        state = state,
        services = services,
        actions = actions,
        onBack = onBack,
    )
}
