package com.iiitnr.inventoryapp.ui.screens.admin.analytics

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/**
 * Axis label for a trend point starting on [start] (`YYYY-MM-DD`):
 * "2 Nov" for a week, "Nov 2026" for a month. Falls back to [start] if it
 * cannot be read.
 */
fun trendLabel(
    start: String,
    bucket: String,
): String {
    val parts = start.split("-")
    val year = parts.getOrNull(0)
    val month = parts.getOrNull(1)?.toIntOrNull()?.let { MONTHS.getOrNull(it - 1) }
    val day = parts.getOrNull(2)?.toIntOrNull()
    return when {
        year == null || month == null || day == null -> start
        bucket == "month" -> "$month $year"
        else -> "$day $month"
    }
}

/** Width of a bar relative to the largest value in its chart, in `0f..1f`. */
fun shareOfMax(
    value: Int,
    max: Int,
): Float = if (max <= 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f)
