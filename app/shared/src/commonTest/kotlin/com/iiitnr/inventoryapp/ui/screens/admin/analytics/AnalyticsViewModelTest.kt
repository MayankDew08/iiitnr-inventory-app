package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.api.AnalyticsApi
import com.iiitnr.inventoryapp.data.models.AnalyticsDemand
import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AnalyticsRange
import com.iiitnr.inventoryapp.data.models.AnalyticsSummary
import com.iiitnr.inventoryapp.data.models.AnalyticsUtilisation
import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.data.models.ComponentDemand
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.DemandTrend
import com.iiitnr.inventoryapp.data.models.Lateness
import com.iiitnr.inventoryapp.data.models.OverdueSummary
import com.iiitnr.inventoryapp.data.models.RestockResponse
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.data.models.TimeOut
import com.iiitnr.inventoryapp.data.models.TrendBucket
import com.iiitnr.inventoryapp.data.models.TrendPoint
import com.iiitnr.inventoryapp.data.storage.TokenManager
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModelTest {
    private lateinit var api: FakeAnalyticsApi
    private val now = Instant.parse("2026-12-23T10:00:00Z")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        api = FakeAnalyticsApi()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AnalyticsViewModel(FakeTokenManager(), api, now = { now })

    @Test
    fun loadsTheLast30DaysForAllLabsOnInit() {
        val viewModel = viewModel()

        assertEquals(AnalyticsQuery(from = "2026-11-23T10:00:00Z", lab = null, category = null), api.queries.single())
        assertEquals(3, viewModel.summary?.pendingApproval)
        assertFalse(viewModel.isLoading)
        assertNull(viewModel.errorMessage)
    }

    @Test
    fun exposesTheLabsTheBackendSaysAreInScope() {
        api.summary = summary(scopeLabs = listOf("IoT_Lab"))

        val viewModel = viewModel()

        assertEquals(listOf(ComponentLocation.IOT_LAB), viewModel.labOptions)
    }

    @Test
    fun changingAFilterRefetchesWithThatFilter() {
        val viewModel = viewModel()

        viewModel.selectLab(ComponentLocation.ROBO_LAB)
        viewModel.selectCategory(ComponentCategory.SENSORS)
        viewModel.selectRange(AnalyticsRange.LAST_7_DAYS)

        assertEquals(
            AnalyticsQuery(from = "2026-12-16T10:00:00Z", lab = "Robo_Lab", category = "Sensors"),
            api.queries.last(),
        )
        assertEquals(4, api.queries.size)
    }

    @Test
    fun aFailedLoadShowsAnErrorAndKeepsNoStaleNumbers() {
        api.failWith = IllegalStateException("boom")

        val viewModel = viewModel()

        assertNull(viewModel.summary)
        assertEquals(false, viewModel.errorMessage.isNullOrBlank())
        assertFalse(viewModel.isLoading)
    }

    @Test
    fun aFailedFilterKeepsTheLabChoicesSoTheUserCanResetIt() {
        val viewModel = viewModel()
        api.failWith = IllegalStateException("lab no longer assigned")

        viewModel.selectLab(ComponentLocation.ROBO_LAB)

        assertNull(viewModel.summary)
        assertEquals(
            listOf(ComponentLocation.IOT_LAB, ComponentLocation.ROBO_LAB, ComponentLocation.VLSI_LAB),
            viewModel.labOptions,
        )
    }

    @Test
    fun loadsDemandForTheSameFiltersAsTheCards() {
        val viewModel = viewModel()

        viewModel.selectCategory(ComponentCategory.SENSORS)

        assertEquals(api.queries, api.demandQueries)
        assertEquals(
            "Relay",
            viewModel.demand
                ?.topComponents
                ?.single()
                ?.name,
        )
    }

    @Test
    fun aFailedDemandLoadShowsTheErrorInsteadOfHalfAScreen() {
        api.failDemandWith = IllegalStateException("boom")

        val viewModel = viewModel()

        assertNull(viewModel.summary)
        assertNull(viewModel.demand)
        assertEquals(false, viewModel.errorMessage.isNullOrBlank())
    }

    @Test
    fun keepsTheRestockListInTheOrderTheBackendRankedIt() {
        api.restock = listOf(restockRow("c-empty", daysOfCover = 0.0), restockRow("c-low", daysOfCover = 10.0))

        val viewModel = viewModel()

        assertEquals(listOf("c-empty", "c-low"), viewModel.restock.map { it.componentId })
        assertEquals(api.queries, api.restockQueries)
    }

    @Test
    fun exportsTheRestockCsvForTheCurrentFilters() {
        val viewModel = viewModel()
        viewModel.selectLab(ComponentLocation.IOT_LAB)
        var exported: CsvExport? = null

        viewModel.exportRestockCsv { exported = it }

        assertEquals(CsvExport.Ready("csv-for-IoT_Lab"), exported)
    }

    @Test
    fun aFailedExportSaysWhyInsteadOfSaving() {
        val viewModel = viewModel()
        api.failCsvWith = IllegalStateException("boom")
        var exported: CsvExport? = null

        viewModel.exportRestockCsv { exported = it }

        val failure = exported as? CsvExport.Failed
        assertEquals(false, failure?.message.isNullOrBlank())
    }

    @Test
    fun loadsUtilisationForTheSameFilters() {
        val viewModel = viewModel()

        viewModel.selectRange(AnalyticsRange.LAST_90_DAYS)

        assertEquals(api.queries, api.utilisationQueries)
        assertEquals(0.5, viewModel.utilisation?.lateness?.lateShare)
    }

    private class FakeTokenManager : TokenManager {
        private val _token = MutableStateFlow<String?>("token")
        override val token: Flow<String?> = _token

        override suspend fun saveToken(token: String) {
            _token.value = token
        }

        override suspend fun clearToken() {
            _token.value = null
        }
    }

    private class FakeAnalyticsApi : AnalyticsApi(HttpClient {}, "http://localhost") {
        val queries = mutableListOf<AnalyticsQuery>()
        var summary: AnalyticsSummary = summary()
        var failWith: Throwable? = null
        val demandQueries = mutableListOf<AnalyticsQuery>()
        val restockQueries = mutableListOf<AnalyticsQuery>()
        val utilisationQueries = mutableListOf<AnalyticsQuery>()

        override suspend fun getUtilisation(
            token: String,
            query: AnalyticsQuery,
        ): AnalyticsUtilisation {
            utilisationQueries += query
            return AnalyticsUtilisation(
                deadStock = emptyList(),
                timeOut = TimeOut(medianDays = 4.0, loans = 3, byLab = emptyList(), byComponent = emptyList()),
                lateness = Lateness(dueLoans = 4, lateLoans = 2, lateShare = 0.5, medianDaysLate = 4.5),
            )
        }

        var restock: List<RestockRow> = emptyList()
        var failCsvWith: Throwable? = null

        override suspend fun getRestock(
            token: String,
            query: AnalyticsQuery,
        ): RestockResponse {
            restockQueries += query
            return RestockResponse(restock)
        }

        override suspend fun exportRestockCsv(
            token: String,
            query: AnalyticsQuery,
        ): String {
            failCsvWith?.let { throw it }
            return "csv-for-${query.lab}"
        }

        var failDemandWith: Throwable? = null

        override suspend fun getDemand(
            token: String,
            query: AnalyticsQuery,
        ): AnalyticsDemand {
            demandQueries += query
            failDemandWith?.let { throw it }
            return demand()
        }

        override suspend fun getSummary(
            token: String,
            query: AnalyticsQuery,
        ): AnalyticsSummary {
            queries += query
            failWith?.let { throw it }
            return summary
        }
    }
}

private fun summary(scopeLabs: List<String> = listOf("IoT_Lab", "Robo_Lab", "VLSI_Lab")) =
    AnalyticsSummary(
        pendingApproval = 3,
        activeLoans = 5,
        overdue = OverdueSummary(items = 4, requests = 2),
        lowStock = 1,
        scopeLabs = scopeLabs,
    )

private fun demand() =
    AnalyticsDemand(
        topComponents =
            listOf(
                ComponentDemand(
                    componentId = "c1",
                    name = "Relay",
                    lab = "IoT_Lab",
                    category = "Actuators",
                    requested = 7,
                ),
            ),
        trend =
            DemandTrend(
                bucket = TrendBucket.WEEK,
                points = listOf(TrendPoint(start = "2026-11-02", requested = 7)),
            ),
        byCategory = emptyList(),
        byLab = emptyList(),
    )

private fun restockRow(
    id: String,
    daysOfCover: Double,
) = RestockRow(
    componentId = id,
    name = id,
    lab = "IoT_Lab",
    category = null,
    available = 1,
    total = 5,
    requested = 3,
    shortfall = 2,
    unmet = 0,
    daysOfCover = daysOfCover,
)
