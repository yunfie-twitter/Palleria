package com.yunfie.illustia.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.IllustiaViewModelCore
import com.yunfie.illustia.ui.screens.NotificationScreen as SharedNotificationScreen

/** ViewModel を [NotificationActions] に橋渡しして共有の通知画面を描く。 */
@Composable
fun NotificationScreen(
    state: IllustiaUiState,
    viewModel: IllustiaViewModelCore,
    onBack: () -> Unit,
) {
    val actions =
        remember(viewModel) {
            object : NotificationActions {
                override fun refreshNotifications() = viewModel.refreshNotifications()

                override fun loadMoreNotifications() = viewModel.loadMoreNotifications()

                override fun expandNotification(id: Long) = viewModel.expandNotification(id)

                override fun openNotificationTarget(targetUrl: String?) = viewModel.openNotificationTarget(targetUrl)
            }
        }
    SharedNotificationScreen(
        state = state,
        actions = actions,
        onBack = onBack,
    )
}
