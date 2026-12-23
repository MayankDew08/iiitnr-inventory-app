package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import kotlin.test.Test
import kotlin.test.assertEquals

class AnalyticsFormattingTest {
    @Test
    fun weeklyPointsAreLabelledByDayAndMonth() {
        assertEquals("2 Nov", trendLabel("2026-11-02", "week"))
    }

    @Test
    fun monthlyPointsAreLabelledByMonthAndYear() {
        assertEquals("Nov 2026", trendLabel("2026-11-01", "month"))
    }

    @Test
    fun anUnreadableDateIsShownAsIs() {
        assertEquals("soon", trendLabel("soon", "week"))
    }

    @Test
    fun barsAreSizedAgainstTheLargestValue() {
        assertEquals(0.5f, shareOfMax(5, 10))
        assertEquals(1f, shareOfMax(10, 10))
        assertEquals(0f, shareOfMax(3, 0))
    }
}
