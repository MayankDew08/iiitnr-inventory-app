package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.data.models.TrendBucket
import kotlin.test.Test
import kotlin.test.assertEquals

class AnalyticsFormattingTest {
    @Test
    fun weeklyPointsAreLabelledByDayAndMonth() {
        assertEquals("2 Nov", trendLabel("2026-11-02", TrendBucket.WEEK))
    }

    @Test
    fun monthlyPointsAreLabelledByMonthAndYear() {
        assertEquals("Nov 2026", trendLabel("2026-11-01", TrendBucket.MONTH))
    }

    @Test
    fun anUnreadableDateIsShownAsIs() {
        assertEquals("soon", trendLabel("soon", TrendBucket.WEEK))
    }

    @Test
    fun barsAreSizedAgainstTheLargestValue() {
        assertEquals(0.5f, shareOfMax(5, 10))
        assertEquals(1f, shareOfMax(10, 10))
        assertEquals(0f, shareOfMax(3, 0))
    }

    @Test
    fun coverIsDescribedInWholeDays() {
        assertEquals("Out of stock", coverLabel(0.0))
        assertEquals("Under 1 day", coverLabel(0.4))
        assertEquals("1 day", coverLabel(1.6))
        assertEquals("12 days", coverLabel(12.9))
    }

    @Test
    fun durationsDropATrailingZeroAndSayWhenThereIsNothing() {
        assertEquals("4 days", daysLabel(4.0))
        assertEquals("4.5 days", daysLabel(4.5))
        assertEquals("1 day", daysLabel(1.0))
        assertEquals("—", daysLabel(null))
    }

    @Test
    fun sharesAreWholePercentages() {
        assertEquals("50%", percentLabel(0.5))
        assertEquals("67%", percentLabel(2.0 / 3))
        assertEquals("—", percentLabel(null))
    }

    @Test
    fun restockRowsUnderAWeekOfCoverAreUrgent() {
        assertEquals(CoverUrgency.URGENT, coverUrgency(row(daysOfCover = 6.9, shortfall = 0)))
        assertEquals(CoverUrgency.SHORT, coverUrgency(row(daysOfCover = 10.0, shortfall = 4)))
        assertEquals(CoverUrgency.OK, coverUrgency(row(daysOfCover = 200.0, shortfall = 0)))
    }

    @Test
    fun restockDetailNamesLabCategoryAndWhatIsMissing() {
        assertEquals(
            "IoT Lab · Sensors · 2 of 10 on the shelf · 6 requested · 4 short · 3 not handed over",
            restockDetail(row(daysOfCover = 10.0, shortfall = 4, category = "Sensors", unmet = 3)),
        )
        assertEquals(
            "IoT Lab · 20 of 10 on the shelf · 6 requested",
            restockDetail(row(daysOfCover = 200.0, shortfall = 0, available = 20)),
        )
    }

    private fun row(
        daysOfCover: Double,
        shortfall: Int,
        category: String? = null,
        unmet: Int = 0,
        available: Int = 2,
    ) = RestockRow(
        componentId = "c1",
        name = "Part",
        lab = "IoT_Lab",
        category = category,
        available = available,
        total = 10,
        requested = 6,
        shortfall = shortfall,
        unmet = unmet,
        daysOfCover = daysOfCover,
    )
}
