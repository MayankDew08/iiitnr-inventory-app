package com.iiitnr.inventoryapp.data.api

import com.iiitnr.inventoryapp.data.models.AnalyticsDemand
import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AnalyticsSummary
import com.iiitnr.inventoryapp.data.models.AnalyticsUtilisation
import com.iiitnr.inventoryapp.data.models.LoanRow
import com.iiitnr.inventoryapp.data.models.LoanState
import com.iiitnr.inventoryapp.data.models.LoansResponse
import com.iiitnr.inventoryapp.data.models.RestockResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter

/** Read-only LA/admin analytics. Open so tests can substitute a fake. */
open class AnalyticsApi(
    private val client: HttpClient,
    private val baseUrl: String,
) {
    open suspend fun getSummary(
        token: String,
        query: AnalyticsQuery,
    ): AnalyticsSummary =
        client
            .get("$baseUrl/analytics/summary") {
                bearer(token)
                applyAnalyticsQuery(query)
            }.body()

    open suspend fun getDemand(
        token: String,
        query: AnalyticsQuery,
    ): AnalyticsDemand =
        client
            .get("$baseUrl/analytics/demand") {
                bearer(token)
                applyAnalyticsQuery(query)
            }.body()

    open suspend fun getRestock(
        token: String,
        query: AnalyticsQuery,
    ): RestockResponse =
        client
            .get("$baseUrl/analytics/restock") {
                bearer(token)
                applyAnalyticsQuery(query)
            }.body()

    open suspend fun getUtilisation(
        token: String,
        query: AnalyticsQuery,
    ): AnalyticsUtilisation =
        client
            .get("$baseUrl/analytics/utilisation") {
                bearer(token)
                applyAnalyticsQuery(query)
            }.body()

    /**
     * The loans behind the On loan / Overdue tiles, one row per component
     * still held. Ranked by the backend: most late (or due soonest) first.
     */
    open suspend fun getLoans(
        token: String,
        state: LoanState,
        query: AnalyticsQuery,
    ): List<LoanRow> =
        client
            .get("$baseUrl/analytics/loans") {
                bearer(token)
                parameter("state", state.apiValue)
                applyAnalyticsQuery(query)
            }.body<LoansResponse>()
            .loans

    /** The restock list as CSV text, ranked exactly as [getRestock]. */
    open suspend fun exportRestockCsv(
        token: String,
        query: AnalyticsQuery,
    ): String =
        client
            .get("$baseUrl/analytics/restock/export/csv") {
                bearer(token)
                applyAnalyticsQuery(query)
            }.body()
}

private fun HttpRequestBuilder.applyAnalyticsQuery(query: AnalyticsQuery) {
    parameter("from", query.from)
    query.lab?.let { parameter("lab", it) }
    query.category?.let { parameter("category", it) }
}
