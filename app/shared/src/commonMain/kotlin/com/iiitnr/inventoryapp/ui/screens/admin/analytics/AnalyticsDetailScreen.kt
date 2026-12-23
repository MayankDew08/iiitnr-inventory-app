package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.LoanState
import com.iiitnr.inventoryapp.ui.components.common.AppTopBar
import com.iiitnr.inventoryapp.ui.components.common.ErrorContent
import com.iiitnr.inventoryapp.ui.components.common.NarrowContentWidth
import com.iiitnr.inventoryapp.ui.components.common.SearchBar
import com.iiitnr.inventoryapp.ui.theme.inventoryColors
import org.koin.compose.viewmodel.koinViewModel

/**
 * The page a dashboard tile opens: who holds what (On loan / Overdue), or
 * every component below demand (Low stock), for the dashboard's filters.
 */
@Composable
fun AnalyticsDetailScreen(
    detail: AnalyticsDetail,
    filters: DashboardFilters,
    onNavigateBack: () -> Unit,
    onExportCsv: ((String) -> Boolean)? = null,
    viewModel: AnalyticsDetailViewModel = koinViewModel(),
) {
    LaunchedEffect(detail, filters) { viewModel.open(detail, filters) }
    val snackbarHostState = remember { SnackbarHostState() }
    val export = rememberRestockExport(viewModel::exportRestockCsv, onExportCsv, snackbarHostState)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                AppTopBar(title = detail.title, onNavigateBack = onNavigateBack, maxContentWidth = NarrowContentWidth)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = NarrowContentWidth)
                        .fillMaxWidth()
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = filtersLabel(detail, filters),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SearchBar(
                    searchQuery = viewModel.search,
                    onSearchQueryChange = { viewModel.search = it },
                    placeholder = detail.searchHint,
                )
                DetailBody(viewModel, detail, export)
            }
        }
    }
}

@Composable
private fun DetailBody(
    viewModel: AnalyticsDetailViewModel,
    detail: AnalyticsDetail,
    export: RestockExport,
) {
    val error = viewModel.errorMessage
    when {
        error != null -> ErrorContent(errorMessage = error, onRetry = { viewModel.load() })
        viewModel.isLoading && viewModel.holderGroups.isEmpty() && viewModel.lowStock.isEmpty() ->
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        else -> {
            if (viewModel.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            when (val state = detail.loanState) {
                null -> LowStockList(viewModel, export)
                else -> LoansList(viewModel, isOverdue = state == LoanState.OVERDUE)
            }
        }
    }
}

@Composable
private fun LoansList(
    viewModel: AnalyticsDetailViewModel,
    isOverdue: Boolean,
) {
    val groups = viewModel.holderGroups
    val now = remember { viewModel.now() }
    val colors = MaterialTheme.inventoryColors
    val items = groups.sumOf { it.items }.toString()
    val requests = groups.sumOf { g -> g.loans.distinctBy { it.requestId }.size }.toString()
    // Lead with the number the tile shows: requests for On loan, items for Overdue.
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        if (isOverdue) {
            Headline(
                value = items,
                label = "items overdue",
                color = if (groups.isNotEmpty()) colors.danger else MaterialTheme.colorScheme.onSurface,
            )
            Headline(value = requests, label = "requests")
        } else {
            Headline(value = requests, label = "requests out")
            Headline(value = items, label = "items")
        }
        Headline(value = groups.size.toString(), label = if (groups.size == 1) "person" else "people")
    }
    if (groups.isEmpty()) {
        EmptyNote(
            when {
                viewModel.search.isNotBlank() -> "Nothing matches \"${viewModel.search}\"."
                isOverdue -> "Nothing is overdue. Every loan is back or still within its due date."
                else -> "Nothing is on loan right now."
            },
        )
    }
    groups.forEach { HolderCard(it, isOverdue, now) }
}

@Composable
private fun LowStockList(
    viewModel: AnalyticsDetailViewModel,
    export: RestockExport,
) {
    var filter by remember { mutableStateOf<CoverUrgency?>(null) }
    val rows = viewModel.lowStock
    val shown = rows.filter { filter == null || coverUrgency(it) == filter }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Headline(
            value = rows.size.toString(),
            label = "components short",
            color = if (rows.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.inventoryColors.warning,
        )
        Headline(value = rows.sumOf { it.shortfall }.toString(), label = "units short of demand")
    }
    if (rows.isEmpty()) {
        EmptyNote(
            if (viewModel.search.isNotBlank()) {
                "Nothing matches \"${viewModel.search}\"."
            } else {
                "No component is short of what was asked for in this period."
            },
        )
        return
    }
    SectionCard(
        title = "Below demand",
        subtitle = "Fewest days of stock left first",
        modifier = Modifier.fillMaxWidth(),
        action =
            export.run?.let { run ->
                { ExportCsvButton(enabled = true, isExporting = export.isExporting, onClick = run) }
            },
    ) {
        UrgencyFilter(urgencyCounts(rows), filter, onSelect = { filter = if (filter == it) null else it })
        shown.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RestockRowItem(row)
        }
    }
}
