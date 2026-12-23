package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iiitnr.inventoryapp.data.api.AnalyticsApi
import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AppError
import com.iiitnr.inventoryapp.data.models.LoanRow
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.data.storage.TokenManager
import com.iiitnr.inventoryapp.utils.toAppError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Backs the page a dashboard tile opens: the loans behind On loan / Overdue,
 * or the components behind Low stock, for the dashboard's filters.
 */
class AnalyticsDetailViewModel(
    private val tokenManager: TokenManager,
    private val api: AnalyticsApi,
    val now: () -> Instant = { Clock.System.now() },
) : ViewModel() {
    var detail by mutableStateOf<AnalyticsDetail?>(null)
        private set
    var search by mutableStateOf("")
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    /** Ranked by the backend; never re-sorted here. */
    private var loans by mutableStateOf<List<LoanRow>>(emptyList())
    private var restock by mutableStateOf<List<RestockRow>>(emptyList())
    private var filters: DashboardFilters? = null
    private var loadJob: Job? = null

    val holderGroups: List<HolderLoans> get() = groupLoansByHolder(loans, search)
    val lowStock: List<RestockRow> get() = lowStockRows(restock, search)

    /** Loads [detail] for [filters]; a repeat call with the same arguments (recomposition) is ignored. */
    fun open(
        detail: AnalyticsDetail,
        filters: DashboardFilters,
    ) {
        if (detail == this.detail && filters == this.filters) return
        this.detail = detail
        this.filters = filters
        load()
    }

    /**
     * The rows actually shown on this page (the low-stock subset, narrowed by
     * the search box) as CSV — never the full ranked restock list, so the
     * download always matches what is on screen.
     */
    fun exportRestockCsv(onResult: (CsvExport) -> Unit) {
        viewModelScope.launch { onResult(CsvExport.Ready(restockCsv(lowStock))) }
    }

    // Broad catch is deliberate: toAppError() classifies every failure centrally.
    private suspend fun fetchDetail(
        detail: AnalyticsDetail,
        query: AnalyticsQuery,
    ) {
        val token = tokenManager.token.first()
        if (token == null) {
            errorMessage = "No authentication token"
            return
        }
        val state = detail.loanState
        if (state != null) {
            loans = api.getLoans(token, state, query)
        } else {
            restock = api.getRestock(token, query).components
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun load() {
        val detail = detail ?: return
        val query = (filters ?: DashboardFilters()).toQuery(now())
        // A newer filter wins: drop the answer to the previous one.
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                isLoading = true
                errorMessage = null
                try {
                    fetchDetail(detail, query)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    loans = emptyList()
                    restock = emptyList()
                    val appError = e.toAppError()
                    if (appError !is AppError.Unauthorized) errorMessage = appError.message
                } finally {
                    // A load cancelled by a newer one must not hide the newer load's spinner.
                    if (isActive) isLoading = false
                }
            }
    }
}
