package com.yunfie.illustia.ui.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * ルートのタブ Pager はタップでのみ切り替える設計（[MainSurface] 側で
 * `userScrollEnabled = false`）。しかし各タブの中には横スワイプ可能な
 * 入れ子 Pager（ホームのフィード/ブックマーク、ランキングの各モード、
 * ブックマークのタブ）がある。入れ子 Pager を端までスワイプ/フリングすると、
 * 余った水平デルタが NestedScroll で親へ伝播し、ルート Pager の PagerState が
 * 1 ページ動いて「ホーム→検索」「ランキング→ブックマーク」のようにタブが
 * 勝手に切り替わる。
 *
 * `userScrollEnabled = false` は自身のポインタ操作は止めるが、子からの
 * NestedScroll（onPostScroll / onPostFling）は止めない。そこで各ページの
 * コンテンツをこの connection で包み、子 Pager の余った水平成分だけを
 * 消費して親のルート Pager へ渡さない。垂直成分はそのまま通す。
 */
internal object RootPagerScrollBarrier : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = Offset(available.x, 0f)

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
    ): Velocity = Velocity(available.x, 0f)
}
