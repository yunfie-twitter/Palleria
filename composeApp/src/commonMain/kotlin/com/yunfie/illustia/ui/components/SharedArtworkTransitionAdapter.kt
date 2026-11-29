package com.yunfie.illustia.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * 現在のエントリの animated visibility スコープを配る。
 *
 * そのエントリ内で描かれるカードと詳細ヘッダーが、共有要素トランジションへ参加できるようにする。
 * `androidx.navigation3:navigation3-runtime` は iOS 向けネイティブバリアントも公開しているため、
 * この糊も共通ソースに置ける。
 */
@Composable
fun ProvideEntrySharedTransitionScope(content: @Composable () -> Unit) {
    val visibilityScope = LocalNavAnimatedContentScope.current
    CompositionLocalProvider(LocalNavEntryAnimatedVisibilityScope provides visibilityScope) {
        content()
    }
}
