package com.yunfie.illustia.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunfie.illustia.IllustiaUiState
import com.yunfie.illustia.SearchUiState
import com.yunfie.illustia.models.SearchAgeRestriction
import com.yunfie.illustia.models.SearchBookmarkFilter
import com.yunfie.illustia.models.SearchDuration
import com.yunfie.illustia.models.SearchSort
import com.yunfie.illustia.models.SearchTarget
import com.yunfie.illustia.models.SearchWorkType
import com.yunfie.illustia.models.labelResId
import com.yunfie.illustia.resources.Res
import com.yunfie.illustia.resources.action_close
import com.yunfie.illustia.resources.search_age_restriction
import com.yunfie.illustia.resources.search_bookmark_count
import com.yunfie.illustia.resources.search_duration
import com.yunfie.illustia.resources.search_options
import com.yunfie.illustia.resources.search_reset_filters
import com.yunfie.illustia.resources.search_sort_order
import com.yunfie.illustia.resources.search_target
import com.yunfie.illustia.resources.search_work_type
import com.yunfie.illustia.resources.settings_hide_ai_works
import com.yunfie.illustia.resources.settings_hide_ai_works_desc
import com.yunfie.illustia.searchUiState
import com.yunfie.illustia.ui.components.AppBottomSheet
import com.yunfie.illustia.ui.components.BottomSheetInsideMargin
import com.yunfie.illustia.ui.components.ChoiceRow
import com.yunfie.illustia.ui.components.ChoiceScrollRow
import com.yunfie.illustia.ui.components.LocalBottomSheetBackgroundColor
import com.yunfie.illustia.ui.components.SettingSwitchRow
import com.yunfie.illustia.ui.screens.search.SearchOptionsActions
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val SearchSortOptions = SearchSort.entries.toList()
private val SearchTargetOptions = SearchTarget.entries.toList()

// 組み合わせチップ（イラスト／マンガ／うごくイラスト など）は廃止し、「すべて」＋4種を
// 2×2 のコンパクトなグリッドで排他選択し、小説だけを区切って全幅で置く。
private val SearchIllustWorkTypes =
    listOf(
        SearchWorkType.Artworks,
        SearchWorkType.Illustrations,
        SearchWorkType.Manga,
        SearchWorkType.Ugoira,
    )
private val SearchNovelWorkTypes = listOf(SearchWorkType.Novels)
private val SearchDurationOptions = SearchDuration.entries.toList()
private val SearchBookmarkFilterOptions = SearchBookmarkFilter.entries.toList()

@Composable
fun SearchOptionsSheet(
    show: Boolean,
    state: SearchUiState,
    viewModel: SearchOptionsActions,
    onDismiss: () -> Unit,
) {
    if (!show) return
    AppBottomSheet(
        show = true,
        modifier = Modifier.scrollEndHaptic(),
        title = stringResource(Res.string.search_options),
        startAction = {
            IconButton(onClick = onDismiss) {
                Icon(imageVector = MiuixIcons.Close, contentDescription = stringResource(Res.string.action_close))
            }
        },
        endAction = {
            IconButton(onClick = { viewModel.resetSearchOptions() }) {
                Icon(imageVector = MiuixIcons.Refresh, contentDescription = stringResource(Res.string.search_reset_filters))
            }
        },
        onDismissRequest = onDismiss,
        backgroundColor = LocalBottomSheetBackgroundColor.current,
        insideMargin = BottomSheetInsideMargin,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // ステータスバーに触れないよう、使える高さから少し余白を確保する。
            val maxContentHeight =
                if (maxHeight.value.isFinite()) maxOf(maxHeight - 20.dp, 0.dp) else maxHeight
            SearchOptionsContent(
                state = state,
                viewModel = viewModel,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxContentHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
fun SearchOptionsSheet(
    show: Boolean,
    state: IllustiaUiState,
    viewModel: SearchOptionsActions,
    onDismiss: () -> Unit,
) {
    SearchOptionsSheet(
        show = show,
        state = state.searchUiState,
        viewModel = viewModel,
        onDismiss = onDismiss,
    )
}

@Composable
fun SearchOptionsContent(
    state: SearchUiState,
    viewModel: SearchOptionsActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(Res.string.search_sort_order),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        ChoiceRow(
            values = SearchSortOptions,
            selected = state.settings.searchSort,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchSort,
        )
        Text(
            stringResource(Res.string.search_target),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        ChoiceRow(
            values = SearchTargetOptions,
            selected = state.settings.searchTarget,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchTarget,
        )
        Text(
            stringResource(Res.string.search_work_type),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        ChoiceRow(
            values = SearchIllustWorkTypes,
            selected = state.settings.searchWorkType,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchWorkType,
            columns = 2,
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            color = MiuixTheme.colorScheme.dividerLine,
        )
        ChoiceRow(
            values = SearchNovelWorkTypes,
            selected = state.settings.searchWorkType,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchWorkType,
            columns = 1,
        )
        Text(
            stringResource(Res.string.search_duration),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        ChoiceRow(
            values = SearchDurationOptions,
            selected = state.settings.searchDuration,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchDuration,
            columns = 2,
        )
        Text(
            stringResource(Res.string.search_bookmark_count),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        ChoiceScrollRow(
            values = SearchBookmarkFilterOptions,
            selected = state.settings.searchBookmarkFilter,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchBookmarkFilter,
        )
        Text(
            stringResource(Res.string.search_age_restriction),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
        )
        ChoiceRow(
            values = SearchAgeRestriction.entries,
            selected = state.settings.searchAgeRestriction,
            label = { stringResource(it.labelResId) },
            onSelect = viewModel::updateSearchAgeRestriction,
            columns = 3,
        )
        SettingSwitchRow(
            title = stringResource(Res.string.settings_hide_ai_works),
            checked = state.settings.hideAiWorks,
            onCheckedChange = viewModel::updateHideAiWorks,
            summary = stringResource(Res.string.settings_hide_ai_works_desc),
        )
        Button(
            onClick = { viewModel.resetSearchOptions() },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(stringResource(Res.string.search_reset_filters))
        }
    }
}

@Composable
fun SearchOptionsContent(
    state: IllustiaUiState,
    viewModel: SearchOptionsActions,
    modifier: Modifier = Modifier,
) {
    SearchOptionsContent(
        state = state.searchUiState,
        viewModel = viewModel,
        modifier = modifier,
    )
}
