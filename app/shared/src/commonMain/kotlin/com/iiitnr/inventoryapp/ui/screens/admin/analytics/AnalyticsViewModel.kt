package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iiitnr.inventoryapp.data.api.AnalyticsApi
import com.iiitnr.inventoryapp.data.models.AnalyticsDemand
import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AnalyticsRange
import com.iiitnr.inventoryapp.data.models.AnalyticsSummary
import com.iiitnr.inventoryapp.data.models.AnalyticsUtilisation
import com.iiitnr.inventoryapp.data.models.AppError
import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.data.storage.TokenManager
import com.iiitnr.inventoryapp.utils.toAppError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Holds the dashboard filters and the numbers for them. All aggregation is
 * done by the backend; this only turns filters into a query and keeps the
 * latest answer.
 */
class AnalyticsViewModel(
    private val tokenManager: TokenManager,
    private val api: AnalyticsApi,
    private val now: () -> Instant = { Clock.System.now() },
) : ViewModel() {
    var range by mutableStateOf(AnalyticsRange.LAST_30_DAYS)
        private set
    var lab by mutableStateOf<ComponentLocation?>(null)
        private set
    var category by mutableStateOf<ComponentCategory?>(null)
        private set

    var summary by mutableStateOf<AnalyticsSummary?>(null)
        private set
    var demand by mutableStateOf<AnalyticsDemand?>(null)
        private set

    /** Ranked by the backend (fewest days of cover first); never re-sorted here. */
    var restock by mutableStateOf<List<RestockRow>>(emptyList())
        private set
    var utilisation by mutableStateOf<AnalyticsUtilisation?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    /**
     * Labs offered in the filter: whatever the backend last said is in scope.
     * Kept across a failed load so the user can still pick another lab.
     */
    var labOptions by mutableStateOf<List<ComponentLocation>>(emptyList())
        private set

    private var loadJob: Job? = null

    init {
        load()
    }

    fun selectRange(value: AnalyticsRange) {
        range = value
        load()
    }

    fun selectLab(value: ComponentLocation?) {
        lab = value
        load()
    }

    fun selectCategory(value: ComponentCategory?) {
        category = value
        load()
    }

    /** The current filters, to carry into a tile's detail page. */
    val filters: DashboardFilters get() = DashboardFilters(range, lab, category)

    private fun query() = filters.toQuery(now())

    /** Fetches the restock CSV for the current filters. */
    @Suppress("TooGenericExceptionCaught")
    fun exportRestockCsv(onResult: (CsvExport) -> Unit) {
        val query = query()
        viewModelScope.launch { onResult(fetchRestockCsv(tokenManager, api, query)) }
    }

    // Broad catch is deliberate: toAppError() classifies every failure
    // (HTTP, network, serialization) centrally, matching the other screens.
    @Suppress("TooGenericExceptionCaught")
    fun load() {
        // A newer filter wins: drop the answer to the previous one.
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                isLoading = true
                errorMessage = null
                try {
                    val token = tokenManager.token.first()
                    if (token == null) {
                        errorMessage = "No authentication token"
                    } else {
                        val query = query()
                        // Every section answers the same filters; fetch them together.
                        coroutineScope {
                            val summaryResult = async { api.getSummary(token, query) }
                            val demandResult = async { api.getDemand(token, query) }
                            val restockResult = async { api.getRestock(token, query) }
                            val utilisationResult = async { api.getUtilisation(token, query) }
                            summary = summaryResult.await()
                            demand = demandResult.await()
                            restock = restockResult.await().components
                            utilisation = utilisationResult.await()
                        }
                        labOptions = summary?.scopeLabs.orEmpty().mapNotNull(ComponentLocation::fromRaw)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    // Show the error, not a half-updated screen.
                    summary = null
                    demand = null
                    restock = emptyList()
                    utilisation = null
                    val appError = e.toAppError()
                    // Unauthorized is handled globally by the login redirect.
                    if (appError !is AppError.Unauthorized) errorMessage = appError.message
                } finally {
                    // A load cancelled by a newer filter must not hide the newer load's spinner.
                    if (isActive) isLoading = false
                }
            }
    }
}

/**
 * Asks the backend for the restock CSV; shared by the dashboard and the Low stock page.
 * The broad catch is deliberate: toAppError() classifies every failure centrally.
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun fetchRestockCsv(
    tokenManager: TokenManager,
    api: AnalyticsApi,
    query: AnalyticsQuery,
): CsvExport =
    try {
        val token = tokenManager.token.first()
        if (token ==
            null
        ) {
            CsvExport.Failed("No authentication token")
        } else {
            CsvExport.Ready(api.exportRestockCsv(token, query))
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        CsvExport.Failed(e.toAppError().message)
    }

/** Outcome of asking the backend for a CSV export. */
sealed interface CsvExport {
    data class Ready(
        val csv: String,
    ) : CsvExport

    data class Failed(
        val message: String,
    ) : CsvExport
}
