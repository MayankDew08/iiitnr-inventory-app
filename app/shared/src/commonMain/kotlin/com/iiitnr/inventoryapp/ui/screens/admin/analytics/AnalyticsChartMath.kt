package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.models.RestockRow
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

private const val FULL_CIRCLE = 360f

/**
 * How long ago a dead-stock component was last asked for: "Never requested",
 * "Last asked today", "Last asked yesterday", "Last asked 47 days ago".
 */
fun lastRequestedLabel(
    lastRequestedAt: String?,
    now: Instant,
): String {
    val at = lastRequestedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val days = at?.let { ((now - it) / 1.days).toInt() }
    return when {
        lastRequestedAt == null -> "Never requested"
        days == null -> "Last asked: unknown"
        days == 0 -> "Last asked today"
        days == 1 -> "Last asked yesterday"
        else -> "Last asked $days days ago"
    }
}

/** Sweep angle in degrees for each value, sharing a full circle; all zero when there is nothing. */
fun donutSweeps(values: List<Int>): List<Float> {
    val total = values.sum()
    return values.map { if (total <= 0) 0f else it * FULL_CIRCLE / total }
}

/**
 * The slice under [angle], measured clockwise from 12 o'clock where the
 * first slice starts; null when there are no slices.
 */
fun sliceIndexAt(
    angle: Float,
    sweeps: List<Float>,
): Int? {
    if (sweeps.isEmpty()) return null
    val normalised = ((angle % FULL_CIRCLE) + FULL_CIRCLE) % FULL_CIRCLE
    var end = 0f
    val index =
        sweeps.indexOfFirst { sweep ->
            end += sweep
            normalised < end
        }
    // Rounding can leave the last sliver of the circle unclaimed; it belongs to the last slice.
    return if (index >= 0) index else sweeps.lastIndex
}

/** Cuts [text] to [max] characters with an ellipsis, for chart axis labels. */
fun shortLabel(
    text: String,
    max: Int,
): String = if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"

/** How many restock rows fall into each urgency, for the summary chips. */
fun urgencyCounts(rows: List<RestockRow>): Map<CoverUrgency, Int> = rows.groupingBy(::coverUrgency).eachCount()
