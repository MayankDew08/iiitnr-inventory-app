package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import com.iiitnr.inventoryapp.data.api.AnalyticsApi
import com.iiitnr.inventoryapp.data.models.AnalyticsQuery
import com.iiitnr.inventoryapp.data.models.AnalyticsRange
import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.LoanHolder
import com.iiitnr.inventoryapp.data.models.LoanRow
import com.iiitnr.inventoryapp.data.models.LoanState
import com.iiitnr.inventoryapp.data.models.RestockResponse
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.data.storage.TokenManager
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsDetailTest {
    private val now = Instant.parse("2026-12-23T10:00:00Z")
    private lateinit var api: FakeApi

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        api = FakeApi()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- routes -------------------------------------------------------------

    @Test
    fun aDetailRouteCarriesTheDashboardFilters() {
        val filters = DashboardFilters(AnalyticsRange.LAST_7_DAYS, ComponentLocation.IOT_LAB, ComponentCategory.SENSORS)

        assertEquals(
            "analytics/detail/OVERDUE?range=LAST_7_DAYS&lab=IOT_LAB&category=SENSORS",
            analyticsDetailRoute(AnalyticsDetail.OVERDUE, filters),
        )
        assertEquals(
            "analytics/detail/ON_LOAN?range=LAST_30_DAYS",
            analyticsDetailRoute(AnalyticsDetail.ON_LOAN, DashboardFilters()),
        )
    }

    @Test
    fun routeArgumentsReadBackIntoTheSameFiltersAndUnknownValuesFallBack() {
        assertEquals(
            DashboardFilters(AnalyticsRange.LAST_7_DAYS, ComponentLocation.IOT_LAB, ComponentCategory.SENSORS),
            dashboardFiltersFrom("LAST_7_DAYS", "IOT_LAB", "SENSORS"),
        )
        assertEquals(DashboardFilters(), dashboardFiltersFrom("FOREVER", "MOON_LAB", null))
        assertEquals(AnalyticsDetail.LOW_STOCK, analyticsDetailFrom("LOW_STOCK"))
        assertNull(analyticsDetailFrom("nope"))
    }

    // --- pure helpers -------------------------------------------------------

    @Test
    fun loansAreGroupedByHolderInTheBackendsOrder() {
        val loans =
            listOf(
                loan("Servo", quantity = 2, holder = bob, daysOverdue = 40),
                loan("ESP32", quantity = 1, holder = asha, daysOverdue = 12),
                loan("Relay", quantity = 3, holder = bob, daysOverdue = 5),
            )

        val groups = groupLoansByHolder(loans, search = "")

        assertEquals(listOf("Bob", "Asha"), groups.map { it.holder.name })
        assertEquals(5, groups[0].items)
        assertEquals(listOf("Servo", "Relay"), groups[0].loans.map { it.componentName })
        assertEquals(40, groups[0].worstDaysOverdue)
    }

    @Test
    fun searchMatchesComponentHolderNameOrEmail() {
        val loans = listOf(loan("Servo", holder = bob), loan("ESP32", holder = asha))

        assertEquals(listOf("ESP32"), groupLoansByHolder(loans, "esp").flatMap { it.loans }.map { it.componentName })
        assertEquals(listOf("Bob"), groupLoansByHolder(loans, "BOB@").map { it.holder.name })
        assertEquals(emptyList(), groupLoansByHolder(loans, "zzz"))
    }

    @Test
    fun lowStockKeepsOnlyComponentsBelowThePeriodsDemand() {
        val rows =
            listOf(
                restock("Short", available = 1, issued = 3),
                restock("Exactly enough", available = 3, issued = 3),
                restock("Unasked", available = 0, issued = 0),
            )

        assertEquals(listOf("Short"), lowStockRows(rows, search = "").map { it.name })
        assertEquals(emptyList(), lowStockRows(rows, search = "relay"))
    }

    @Test
    fun loanTimingSaysHowLateOrWhenItIsDue() {
        val utc = TimeZone.UTC
        assertEquals("40 days late", loanTimingLabel(loan("A", daysOverdue = 40), now, utc))
        assertEquals("1 day late", loanTimingLabel(loan("A", daysOverdue = 1), now, utc))
        assertEquals("Due today", loanTimingLabel(loan("A", dueAt = "2026-12-23T18:00:00.000Z"), now, utc))
        assertEquals("Due 3 Jan", loanTimingLabel(loan("A", dueAt = "2027-01-03T09:00:00.000Z"), now, utc))
        assertEquals("No due date", loanTimingLabel(loan("A", dueAt = null), now, utc))
    }

    @Test
    fun holderPillCountsItemsInPlainEnglish() {
        assertEquals("1 item", holderItemsLabel(HolderLoans(bob, listOf(loan("A"))), isOverdue = false))
        assertEquals(
            "5 items · up to 40 days late",
            holderItemsLabel(
                HolderLoans(
                    bob,
                    listOf(loan("A", quantity = 2, daysOverdue = 40), loan("B", quantity = 3, daysOverdue = 1)),
                ),
                isOverdue = true,
            ),
        )
        assertEquals(
            "1 item · 1 day late",
            holderItemsLabel(HolderLoans(bob, listOf(loan("A", daysOverdue = 1))), isOverdue = true),
        )
    }

    @Test
    fun theFiltersLineNamesThePeriodOnlyForLowStock() {
        val filters = DashboardFilters(AnalyticsRange.LAST_7_DAYS, ComponentLocation.IOT_LAB, null)

        assertEquals("IoT Lab · All categories · right now", filtersLabel(AnalyticsDetail.OVERDUE, filters))
        assertEquals(
            "All my labs · Sensors · last 7 days",
            filtersLabel(
                AnalyticsDetail.LOW_STOCK,
                DashboardFilters(AnalyticsRange.LAST_7_DAYS, category = ComponentCategory.SENSORS),
            ),
        )
    }

    // --- view model ---------------------------------------------------------

    @Test
    fun onLoanAsksForActiveLoansWithTheLabAndCategory() {
        api.loans = listOf(loan("Servo", holder = bob))
        val viewModel = AnalyticsDetailViewModel(FakeTokens(), api, now = { now })

        viewModel.open(
            AnalyticsDetail.ON_LOAN,
            DashboardFilters(AnalyticsRange.LAST_7_DAYS, ComponentLocation.ROBO_LAB, ComponentCategory.SENSORS),
        )

        assertEquals(LoanState.ACTIVE, api.loanStates.single())
        assertEquals(
            AnalyticsQuery(from = "2026-12-16T10:00:00Z", lab = "Robo_Lab", category = "Sensors"),
            api.queries.single(),
        )
        assertEquals(listOf("Bob"), viewModel.holderGroups.map { it.holder.name })
    }

    @Test
    fun lowStockReadsTheRestockListAndHidesWhatIsNotShort() {
        api.restock =
            listOf(restock("Short", available = 0, issued = 2), restock("Fine", available = 9, issued = 2))
        val viewModel = AnalyticsDetailViewModel(FakeTokens(), api, now = { now })

        viewModel.open(AnalyticsDetail.LOW_STOCK, DashboardFilters())

        assertEquals(emptyList(), api.loanStates)
        assertEquals(listOf("Short"), viewModel.lowStock.map { it.name })
    }

    @Test
    fun openingTheSameDetailTwiceDoesNotRefetch() {
        val viewModel = AnalyticsDetailViewModel(FakeTokens(), api, now = { now })

        viewModel.open(AnalyticsDetail.OVERDUE, DashboardFilters())
        viewModel.open(AnalyticsDetail.OVERDUE, DashboardFilters())

        assertEquals(listOf(LoanState.OVERDUE), api.loanStates)
    }

    @Test
    fun aFailedLoadShowsTheError() {
        api.failWith = IllegalStateException("boom")
        val viewModel = AnalyticsDetailViewModel(FakeTokens(), api, now = { now })

        viewModel.open(AnalyticsDetail.OVERDUE, DashboardFilters())

        assertEquals(false, viewModel.errorMessage.isNullOrBlank())
        assertEquals(emptyList(), viewModel.holderGroups)
    }

    @Test
    fun lowStockExportsOnlyTheRowsShownOnThisPage() {
        api.restock =
            listOf(
                restock("Short", available = 1, issued = 3),
                restock("Healthy", available = 20, issued = 2),
            )
        val viewModel = AnalyticsDetailViewModel(FakeTokens(), api, now = { now })
        viewModel.open(AnalyticsDetail.LOW_STOCK, DashboardFilters(lab = ComponentLocation.IOT_LAB))
        var result: CsvExport? = null

        viewModel.exportRestockCsv { result = it }

        // Only the low-stock row is on screen, so only it is exported — never
        // the full ranked list, and never a second network round trip.
        assertEquals(
            CsvExport.Ready(
                "Component,Lab,Category,Available,Total,Requested,Issued,Unmet,Days of cover\n" +
                    "Short,IoT Lab,,1,10,3,3,0,10.0",
            ),
            result,
        )
    }

    // --- fixtures -----------------------------------------------------------

    private val bob = LoanHolder(id = "u1", name = "Bob", email = "bob@iiitnr.edu.in", role = "STUDENT")
    private val asha = LoanHolder(id = "u2", name = "Asha", email = "asha@iiitnr.edu.in", role = "FACULTY")

    private fun loan(
        component: String,
        quantity: Int = 1,
        holder: LoanHolder = bob,
        daysOverdue: Int? = null,
        dueAt: String? = "2026-12-30T00:00:00.000Z",
    ) = LoanRow(
        requestId = "r-$component",
        componentId = "c-$component",
        componentName = component,
        lab = "IoT_Lab",
        quantity = quantity,
        holder = holder,
        issuedAt = "2026-12-01T00:00:00.000Z",
        dueAt = dueAt,
        daysOverdue = daysOverdue,
    )

    // Mirrors the backend: days of cover at a 30-day window's issue rate, so
    // the Short/Exactly-enough/Unasked split below matches real thresholds.
    private fun restock(
        name: String,
        available: Int,
        issued: Int,
    ) = RestockRow(
        componentId = name,
        name = name,
        lab = "IoT_Lab",
        available = available,
        total = 10,
        requested = issued,
        issued = issued,
        unmet = 0,
        daysOfCover = if (issued == 0) 9999.0 else (available.toDouble() / issued) * 30,
    )

    private class FakeTokens : TokenManager {
        private val value = MutableStateFlow<String?>("token")
        override val token: Flow<String?> = value

        override suspend fun saveToken(token: String) {
            value.value = token
        }

        override suspend fun clearToken() {
            value.value = null
        }
    }

    private class FakeApi : AnalyticsApi(HttpClient {}, "http://localhost") {
        val loanStates = mutableListOf<LoanState>()
        val queries = mutableListOf<AnalyticsQuery>()
        var loans: List<LoanRow> = emptyList()
        var restock: List<RestockRow> = emptyList()
        var failWith: Throwable? = null
        var csv = ""

        override suspend fun getLoans(
            token: String,
            state: LoanState,
            query: AnalyticsQuery,
        ): List<LoanRow> {
            loanStates += state
            queries += query
            failWith?.let { throw it }
            return loans
        }

        override suspend fun getRestock(
            token: String,
            query: AnalyticsQuery,
        ): RestockResponse {
            queries += query
            failWith?.let { throw it }
            return RestockResponse(restock)
        }

        override suspend fun exportRestockCsv(
            token: String,
            query: AnalyticsQuery,
        ): String {
            queries += query
            return csv
        }
    }
}
