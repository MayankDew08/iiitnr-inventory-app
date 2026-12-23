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
