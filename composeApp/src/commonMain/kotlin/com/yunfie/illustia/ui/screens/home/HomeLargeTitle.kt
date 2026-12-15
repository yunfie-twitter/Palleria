package com.yunfie.illustia.ui.screens.home

import kotlinx.datetime.LocalDate

/**
 * ホームの LargeTitle に出す表記を決める。
 *
 * 1月1日だけ「Happy New Year!」に差し替えるイースターエッグ。トップバーは
 * スクロールすると [title]（通常の「ホーム」）に縮むので、差し替えるのは
 * LargeTitle 側のみ。
 */
object HomeLargeTitle {
    const val NEW_YEAR_TITLE: String = "Happy New Year!"

    /** 1月1日かどうか。日付判定だけを切り出してテストできるようにしている。 */
    fun isNewYear(date: LocalDate): Boolean = date.month == kotlinx.datetime.Month.JANUARY && date.day == 1

    /** LargeTitle に表示する文字列。新年当日は祝福、それ以外は通常のタイトル。 */
    fun forDate(
        date: LocalDate,
        normalTitle: String,
    ): String = if (isNewYear(date)) NEW_YEAR_TITLE else normalTitle
}
