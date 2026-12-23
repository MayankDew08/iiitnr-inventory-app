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

/**
 * Below this many days of cover (and at least [URGENT_COVER_DAYS]) a
 * component reads as short, not yet urgent. Matches the backend's
 * LOW_STOCK_COVER_DAYS constant, so the dashboard's Low stock tile counts
 * exactly the components this list marks SHORT or URGENT.
 */
const val LOW_STOCK_COVER_DAYS = 30.0

/** How worried the restock list should look about one component. */
enum class CoverUrgency {
    /** Under [URGENT_COVER_DAYS] of stock left. */
    URGENT,

    /** Under [LOW_STOCK_COVER_DAYS] of stock left, but not yet urgent. */
    SHORT,
    OK,
}

fun coverUrgency(row: RestockRow): CoverUrgency =
    when {
        row.daysOfCover < URGENT_COVER_DAYS -> CoverUrgency.URGENT
        row.daysOfCover < LOW_STOCK_COVER_DAYS -> CoverUrgency.SHORT
        else -> CoverUrgency.OK
    }

/** Under a restock row's gauge: what is left on the shelf and what moved. */
fun stockLine(row: RestockRow): String =
    buildString {
        append("${row.available} of ${row.total} left · ${row.issued} issued this period")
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

private val CSV_SPECIAL_CHARS = charArrayOf(',', '"', '\n', '\r')
private const val CSV_QUOTE = '"'

/** Mirrors the backend's CSV escaping: quote a field holding a comma, quote, or newline. */
private fun escapeCsvField(value: String?): String {
    if (value == null) return ""
    return if (value.none { it in CSV_SPECIAL_CHARS }) {
        value
    } else {
        val escaped = value.replace(CSV_QUOTE.toString(), "$CSV_QUOTE$CSV_QUOTE")
        "$CSV_QUOTE$escaped$CSV_QUOTE"
    }
}

/**
 * The given restock rows as CSV, in the backend's column order. Built from
 * whatever rows are passed in — e.g. only the ones a filtered page is
 * showing — so a download always matches what is on screen.
 */
fun restockCsv(rows: List<RestockRow>): String {
    val header = "Component,Lab,Category,Available,Total,Requested,Issued,Unmet,Days of cover"
    val lines =
        rows.map { row ->
            listOf(
                escapeCsvField(row.name),
                escapeCsvField(ComponentLocation.labelOf(row.lab)),
                escapeCsvField(row.category),
                row.available.toString(),
                row.total.toString(),
                row.requested.toString(),
                row.issued.toString(),
                row.unmet.toString(),
                row.daysOfCover.toString(),
            ).joinToString(",")
        }
    return (listOf(header) + lines).joinToString("\n")
}
