package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AnalyticsRange
import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.LoanHolder
import com.iiitnr.inventoryapp.data.models.LoanRow
import com.iiitnr.inventoryapp.data.models.LoanState
import com.iiitnr.inventoryapp.data.models.RestockRow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * The pages a dashboard tile opens. Pending has none: it opens the Requests screen.
 * [loanState] is set for the who-holds-what pages and null for Low stock, which
 * lists components instead and is the only one that follows the dashboard's period.
 */
enum class AnalyticsDetail(
    val title: String,
    val loanState: LoanState?,
    val searchHint: String,
) {
    ON_LOAN("On loan", LoanState.ACTIVE, "Search component, name or email"),
    OVERDUE("Overdue", LoanState.OVERDUE, "Search component, name or email"),
    LOW_STOCK("Low stock", null, "Search components"),
}

/** "IoT Lab · Sensors · last 30 days"; only Low stock depends on the period. */
fun filtersLabel(
    detail: AnalyticsDetail,
    filters: DashboardFilters,
): String =
    listOf(
        filters.lab?.label ?: "All my labs",
        filters.category?.label ?: "All categories",
        if (detail.loanState == null) "last ${filters.range.label}" else "right now",
    ).joinToString(" · ")

/** The dashboard's filters, carried into a detail page so its list matches the tile. */
data class DashboardFilters(
    val range: AnalyticsRange = AnalyticsRange.LAST_30_DAYS,
    val lab: ComponentLocation? = null,
    val category: ComponentCategory? = null,
) {
    fun toQuery(now: Instant) =
        AnalyticsQuery(
            from = (now - range.days.days).toString(),
            lab = lab?.apiValue,
            category = category?.label,
        )
}

/** Navigation pattern for [analyticsDetailRoute]; every filter is an optional query argument. */
const val ANALYTICS_DETAIL_ROUTE = "analytics/detail/{detail}?range={range}&lab={lab}&category={category}"

/** Route to a detail page. Enum names only, so nothing needs URL-encoding. */
fun analyticsDetailRoute(
    detail: AnalyticsDetail,
    filters: DashboardFilters,
): String =
    buildString {
        append("analytics/detail/${detail.name}?range=${filters.range.name}")
        filters.lab?.let { append("&lab=${it.name}") }
        filters.category?.let { append("&category=${it.name}") }
    }

fun analyticsDetailFrom(raw: String?): AnalyticsDetail? = AnalyticsDetail.entries.firstOrNull { it.name == raw }

/** Reads route arguments back; anything unknown falls back to the dashboard's default. */
fun dashboardFiltersFrom(
    range: String?,
    lab: String?,
    category: String?,
) = DashboardFilters(
    range = AnalyticsRange.entries.firstOrNull { it.name == range } ?: AnalyticsRange.LAST_30_DAYS,
    lab = ComponentLocation.entries.firstOrNull { it.name == lab },
    category = ComponentCategory.entries.firstOrNull { it.name == category },
)

/** Everything one person holds, for one card on the On loan / Overdue page. */
data class HolderLoans(
    val holder: LoanHolder,
    val loans: List<LoanRow>,
) {
    val items: Int get() = loans.sumOf { it.quantity }
    val worstDaysOverdue: Int? get() = loans.mapNotNull { it.daysOverdue }.maxOrNull()
}

/** The pill on a holder's card: "1 item", "5 items · up to 40 days late". */
fun holderItemsLabel(
    group: HolderLoans,
    isOverdue: Boolean,
): String {
    val items = if (group.items == 1) "1 item" else "${group.items} items"
    val worst = group.worstDaysOverdue
    return when {
        !isOverdue || worst == null -> items
        group.loans.size == 1 -> "$items · ${if (worst == 1) "1 day" else "$worst days"} late"
        else -> "$items · up to ${if (worst == 1) "1 day" else "$worst days"} late"
    }
}

/**
 * Groups loans by who holds them, keeping the backend's ranking: a holder
 * appears where their first (most urgent) loan did. [search] matches the
 * component, or the holder's name or email, ignoring case.
 */
fun groupLoansByHolder(
    loans: List<LoanRow>,
    search: String,
): List<HolderLoans> {
    val needle = search.trim()
    return loans
        .filter { loan ->
            needle.isEmpty() ||
                loan.componentName.contains(needle, ignoreCase = true) ||
                loan.holder.email.contains(needle, ignoreCase = true) ||
                loan.holder.name?.contains(needle, ignoreCase = true) == true
        }.groupBy { it.holder.id }
        .values
        .map { HolderLoans(it.first().holder, it) }
}

/**
 * The components behind the Low stock tile: issued in the period and under
 * LOW_STOCK_COVER_DAYS of cover left — the backend's definition, shared with
 * [coverUrgency] so this list and the tile always agree.
 */
fun lowStockRows(
    rows: List<RestockRow>,
    search: String,
): List<RestockRow> {
    val needle = search.trim()
    return rows.filter { row ->
        coverUrgency(row) != CoverUrgency.OK &&
            (needle.isEmpty() || row.name.contains(needle, ignoreCase = true))
    }
}

/** "40 days late", "Due today", "Due 3 Jan" or "No due date". */
fun loanTimingLabel(
    loan: LoanRow,
    now: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val late = loan.daysOverdue
    val due = loan.dueAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    return when {
        late != null -> if (late == 1) "1 day late" else "$late days late"
        due == null -> "No due date"
        else -> {
            val dueDate = due.toLocalDateTime(timeZone).date
            if (dueDate == now.toLocalDateTime(timeZone).date) {
                "Due today"
            } else {
                "Due ${dueDate.day} ${shortMonth(dueDate.month.name)}"
            }
        }
    }
}

private fun shortMonth(name: String) = name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
