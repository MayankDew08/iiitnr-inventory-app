package com.iiitnr.inventoryapp.data.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Date windows the dashboard offers; the backend accepts any `from`. */
enum class AnalyticsRange(
    val label: String,
    val days: Int,
) {
    LAST_7_DAYS("7 days", 7),
    LAST_30_DAYS("30 days", 30),
    LAST_90_DAYS("90 days", 90),
    LAST_YEAR("1 year", 365),
}

/** Wire-level query shared by every analytics endpoint. `to` is always "now". */
data class AnalyticsQuery(
    val from: String,
    val lab: String?,
    val category: String?,
)

@Serializable
data class OverdueSummary(
    val items: Int,
    val requests: Int,
)

@Serializable
data class AnalyticsSummary(
    val pendingApproval: Int,
    val activeLoans: Int,
    val overdue: OverdueSummary,
    val lowStock: Int,
    /** Labs the caller may filter by (admin: all; LA: assigned labs). */
    val scopeLabs: List<String> = emptyList(),
)

@Serializable
data class ComponentDemand(
    val componentId: String,
    val name: String,
    val lab: String,
    val category: String? = null,
    val requested: Int,
)

@Serializable
data class TrendPoint(
    /** First day of the week or month, `YYYY-MM-DD`. */
    val start: String,
    val requested: Int,
)

@Serializable
enum class TrendBucket {
    @SerialName("week")
    WEEK,

    @SerialName("month")
    MONTH,
}

@Serializable
data class DemandTrend(
    val bucket: TrendBucket,
    val points: List<TrendPoint>,
)

@Serializable
data class CategoryDemand(
    val category: String? = null,
    val requested: Int,
    /** Every component in this category asked for in the period, most requested first. */
    val components: List<ComponentDemand> = emptyList(),
)

@Serializable
data class LabDemand(
    val lab: String,
    val requested: Int,
)

@Serializable
data class AnalyticsDemand(
    val topComponents: List<ComponentDemand>,
    val trend: DemandTrend,
    val byCategory: List<CategoryDemand>,
    val byLab: List<LabDemand>,
)

@Serializable
data class RestockRow(
    val componentId: String,
    val name: String,
    val lab: String,
    val category: String? = null,
    val available: Int,
    val total: Int,
    /** Units requested in the window, any outcome. Context only — never drives urgency. */
    val requested: Int,
    /** Units actually issued in the window. Drives daysOfCover and low-stock urgency. */
    val issued: Int,
    /** Units asked for on issued requests but never handed over. */
    val unmet: Int,
    /** Days the shelf lasts at the window's average daily demand. */
    val daysOfCover: Double,
)

@Serializable
data class RestockResponse(
    val components: List<RestockRow>,
)

@Serializable
data class DeadStockRow(
    val componentId: String,
    val name: String,
    val lab: String,
    val category: String? = null,
    val total: Int,
    val available: Int,
    /** When anyone last asked for it, in any period (ISO-8601); null if never. */
    val lastRequestedAt: String? = null,
)

@Serializable
data class LabTimeOut(
    val lab: String,
    val medianDays: Double? = null,
    val loans: Int,
)

@Serializable
data class ComponentTimeOut(
    val componentId: String,
    val name: String,
    val lab: String,
    val medianDays: Double? = null,
    val loans: Int,
)

/** Days from issue to return, for loans returned in the window. */
@Serializable
data class TimeOut(
    val medianDays: Double? = null,
    val loans: Int,
    val byLab: List<LabTimeOut>,
    val byComponent: List<ComponentTimeOut>,
)

/** Loans due in the window that have come back or expired. */
@Serializable
data class Lateness(
    val dueLoans: Int,
    val lateLoans: Int,
    /** `lateLoans / dueLoans`; null when nothing was due. */
    val lateShare: Double? = null,
    val medianDaysLate: Double? = null,
)

@Serializable
data class AnalyticsUtilisation(
    val deadStock: List<DeadStockRow>,
    val timeOut: TimeOut,
    val lateness: Lateness,
)

/** Which loans a drill-down list shows, as the backend's `state` parameter. */
enum class LoanState(
    val apiValue: String,
) {
    ACTIVE("active"),
    OVERDUE("overdue"),
}

@Serializable
data class LoanHolder(
    val id: String,
    val name: String? = null,
    val email: String,
    val role: String,
)

/** One component still held on one request, and who holds it. */
@Serializable
data class LoanRow(
    val requestId: String,
    val componentId: String,
    val componentName: String,
    val lab: String,
    val category: String? = null,
    /** Units still out. */
    val quantity: Int,
    val holder: LoanHolder,
    val issuedAt: String? = null,
    val dueAt: String? = null,
    /** Whole days past due; null unless the loan is overdue. */
    val daysOverdue: Int? = null,
)

@Serializable
data class LoansResponse(
    val loans: List<LoanRow>,
)
