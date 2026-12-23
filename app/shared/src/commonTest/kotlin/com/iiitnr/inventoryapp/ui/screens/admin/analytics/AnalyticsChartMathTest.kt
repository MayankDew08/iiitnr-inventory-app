package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.models.RestockRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class AnalyticsChartMathTest {
    private val now = Instant.parse("2026-12-23T10:00:00Z")

    @Test
    fun lastRequestedSaysNeverWhenNobodyEverAsked() {
        assertEquals("Never requested", lastRequestedLabel(null, now))
    }

    @Test
    fun lastRequestedCountsWholeDaysBack() {
        assertEquals("Last asked today", lastRequestedLabel("2026-12-23T02:00:00.000Z", now))
        assertEquals("Last asked yesterday", lastRequestedLabel("2026-12-22T09:00:00.000Z", now))
        assertEquals("Last asked 47 days ago", lastRequestedLabel("2026-11-06T10:00:00.000Z", now))
    }

    @Test
    fun anUnreadableDateIsTreatedAsUnknown() {
        assertEquals("Last asked: unknown", lastRequestedLabel("soon", now))
    }

    @Test
    fun donutSlicesShareTheCircleByValue() {
        assertEquals(listOf(180f, 90f, 90f), donutSweeps(listOf(2, 1, 1)))
        assertEquals(emptyList(), donutSweeps(listOf(0, 0)).filter { it > 0f })
    }

    @Test
    fun aTapAngleFindsItsSlice() {
        val sweeps = listOf(180f, 90f, 90f)
        // Angles are measured clockwise from 12 o'clock, where the first slice starts.
        assertEquals(0, sliceIndexAt(10f, sweeps))
        assertEquals(1, sliceIndexAt(200f, sweeps))
        assertEquals(2, sliceIndexAt(359f, sweeps))
        assertNull(sliceIndexAt(10f, emptyList()))
    }

    @Test
    fun axisLabelsAreShortenedWithAnEllipsis() {
        assertEquals("ESP32 dev…", shortLabel("ESP32 dev board", 10))
        assertEquals("Relay", shortLabel("Relay", 10))
    }

    @Test
    fun restockStatusIsCountedPerUrgency() {
        val rows =
            listOf(
                restockRow(daysOfCover = 0.0, shortfall = 2),
                restockRow(daysOfCover = 3.0, shortfall = 1),
                restockRow(daysOfCover = 20.0, shortfall = 5),
                restockRow(daysOfCover = 200.0, shortfall = 0),
            )

        assertEquals(
            mapOf(CoverUrgency.URGENT to 2, CoverUrgency.SHORT to 1, CoverUrgency.OK to 1),
            urgencyCounts(rows),
        )
    }

    private fun restockRow(
        daysOfCover: Double,
        shortfall: Int,
    ) = RestockRow(
        componentId = "c",
        name = "Part",
        lab = "IoT_Lab",
        available = 1,
        total = 5,
        requested = 3,
        shortfall = shortfall,
        unmet = 0,
        daysOfCover = daysOfCover,
    )
}
