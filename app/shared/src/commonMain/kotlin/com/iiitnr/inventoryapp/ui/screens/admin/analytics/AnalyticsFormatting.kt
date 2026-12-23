package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.data.models.TrendBucket
import kotlinx.datetime.LocalDate

/**
 * Axis label for a trend point starting on [start] (`YYYY-MM-DD`):
 * "2 Nov" for a week, "Nov 2026" for a month. Falls back to [start] if it
 * cannot be read.
 */
fun trendLabel(
    start: String,
    bucket: TrendBucket,
): String {
    val date = runCatching { LocalDate.parse(start) }.getOrNull() ?: return start
    val month =
        date.month.name
            .lowercase()
            .replaceFirstChar { it.uppercase() }
            .take(3)
    return when (bucket) {
        TrendBucket.MONTH -> "$month ${date.year}"
        TrendBucket.WEEK -> "${date.day} $month"
    }
}

/** Width of a bar relative to the largest value in its chart, in `0f..1f`. */
fun shareOfMax(
    value: Int,
    max: Int,
): Float = if (max <= 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f)

/** How long the shelf lasts, for the restock list: "Out of stock", "Under 1 day", "1 day", "12 days". */
fun coverLabel(daysOfCover: Double): String =
    when {
        daysOfCover <= 0.0 -> "Out of stock"
        daysOfCover < 1.0 -> "Under 1 day"
        else -> {
            val days = daysOfCover.toInt()
            if (days == 1) "1 day" else "$days days"
        }
    }

/** Below this many days of cover a component is flagged as urgent in the restock list. */
const val URGENT_COVER_DAYS = 7.0

/** How worried the restock list should look about one component. */
enum class CoverUrgency {
    /** Under [URGENT_COVER_DAYS] of stock left. */
    URGENT,

    /** Enough for a while, but below what was asked for in the period. */
    SHORT,
    OK,
}

fun coverUrgency(row: RestockRow): CoverUrgency =
    when {
        row.daysOfCover < URGENT_COVER_DAYS -> CoverUrgency.URGENT
        row.shortfall > 0 -> CoverUrgency.SHORT
        else -> CoverUrgency.OK
    }

/** Second line of a restock row: where it is, what is left and what is missing. */
fun restockDetail(row: RestockRow): String =
    buildString {
        append(ComponentLocation.labelOf(row.lab))
        row.category?.let { append(" · $it") }
        append(" · ${row.available} of ${row.total} on the shelf · ${row.requested} requested")
        if (row.shortfall > 0) append(" · ${row.shortfall} short")
        if (row.unmet > 0) append(" · ${row.unmet} not handed over")
    }

/** "4.5 days", "1 day", or "—" when there is nothing to measure. */
fun daysLabel(days: Double?): String =
    when {
        days == null -> "—"
        days == 1.0 -> "1 day"
        days % 1.0 == 0.0 -> "${days.toInt()} days"
        else -> "${(days * 10).toInt() / 10.0} days"
    }

/** "50%" for 0.5; "—" when nothing was due. Rounded to the nearest whole percent. */
fun percentLabel(share: Double?): String = share?.let { "${(it * 100 + 0.5).toInt()}%" } ?: "—"
