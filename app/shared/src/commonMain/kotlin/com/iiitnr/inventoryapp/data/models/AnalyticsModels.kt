package com.iiitnr.inventoryapp.data.models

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
data class DemandTrend(
    /** `week` or `month`. */
    val bucket: String,
    val points: List<TrendPoint>,
)

@Serializable
data class CategoryDemand(
    val category: String? = null,
    val requested: Int,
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
    /** Units requested in the window, any outcome. */
    val requested: Int,
    /** How far the shelf is below that demand. */
    val shortfall: Int,
    /** Units asked for on issued requests but never handed over. */
    val unmet: Int,
    /** Days the shelf lasts at the window's average daily demand. */
    val daysOfCover: Double,
)

@Serializable
data class RestockResponse(
    val components: List<RestockRow>,
)
