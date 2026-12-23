package com.iiitnr.inventoryapp.data.api

import com.iiitnr.inventoryapp.data.models.AnalyticsDemand
import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AnalyticsSummary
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
}

private fun HttpRequestBuilder.applyAnalyticsQuery(query: AnalyticsQuery) {
    parameter("from", query.from)
    query.lab?.let { parameter("lab", it) }
    query.category?.let { parameter("category", it) }
}
