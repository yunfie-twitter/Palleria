package com.yunfie.illustia.ui.screens.home

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeLargeTitleTest {
    @Test
    fun januaryFirstShowsNewYearGreeting() {
        assertTrue(HomeLargeTitle.isNewYear(LocalDate(2027, 1, 1)))
        assertEquals(
            "Happy New Year!",
            HomeLargeTitle.forDate(LocalDate(2027, 1, 1), "ホーム"),
        )
    }

    @Test
    fun neighbouringDaysKeepNormalTitle() {
        assertFalse(HomeLargeTitle.isNewYear(LocalDate(2026, 12, 31)))
        assertFalse(HomeLargeTitle.isNewYear(LocalDate(2027, 1, 2)))
        assertEquals("ホーム", HomeLargeTitle.forDate(LocalDate(2026, 12, 31), "ホーム"))
        assertEquals("ホーム", HomeLargeTitle.forDate(LocalDate(2027, 1, 2), "ホーム"))
    }

    @Test
    fun firstDayOfOtherMonthsKeepsNormalTitle() {
        assertFalse(HomeLargeTitle.isNewYear(LocalDate(2027, 2, 1)))
        assertFalse(HomeLargeTitle.isNewYear(LocalDate(2027, 12, 1)))
        assertEquals("ホーム", HomeLargeTitle.forDate(LocalDate(2027, 2, 1), "ホーム"))
    }
}
