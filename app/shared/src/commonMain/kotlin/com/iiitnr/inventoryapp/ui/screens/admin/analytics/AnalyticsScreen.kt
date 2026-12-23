package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.AnalyticsRange
import com.iiitnr.inventoryapp.data.models.AnalyticsSummary
import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.ui.components.common.AppTopBar
import com.iiitnr.inventoryapp.ui.components.common.ErrorContent
import com.iiitnr.inventoryapp.ui.components.common.FilterFieldWidth
import com.iiitnr.inventoryapp.ui.components.common.ResponsiveContent
import com.iiitnr.inventoryapp.ui.components.common.ScreenWidthClass
import com.iiitnr.inventoryapp.ui.components.common.WideContentWidth
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AnalyticsScreen(
    onNavigateBack: () -> Unit,
    onExportCsv: ((String) -> Boolean)? = null,
    viewModel: AnalyticsViewModel = koinViewModel(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val export = rememberRestockExport(viewModel, onExportCsv, snackbarHostState)
    ResponsiveContent(modifier = Modifier.fillMaxSize()) { widthClass ->
        val isCompact = widthClass == ScreenWidthClass.Compact
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    AppTopBar(
                        title = "Analytics",
                        onNavigateBack = onNavigateBack,
                        maxContentWidth = WideContentWidth,
                    )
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
                            .widthIn(max = WideContentWidth)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AnalyticsFilterBar(viewModel = viewModel, isCompact = isCompact)
                    AnalyticsBody(
                        viewModel = viewModel,
                        isCompact = isCompact,
                        onExportRestock = export.run,
                        isExporting = export.isExporting,
                    )
                }
            }
        }
    }
}

/** The restock CSV export: null [run] when this platform cannot save files. */
private class RestockExport(
    val run: (() -> Unit)?,
    val isExporting: Boolean,
)

@Composable
private fun rememberRestockExport(
    viewModel: AnalyticsViewModel,
    save: ((String) -> Boolean)?,
    snackbarHostState: SnackbarHostState,
): RestockExport {
    val scope = rememberCoroutineScope()
    var isExporting by remember { mutableStateOf(false) }
    val run: (() -> Unit)? =
        save?.let {
            {
                isExporting = true
                viewModel.exportRestockCsv { result ->
                    isExporting = false
                    val message =
                        when (result) {
                            is CsvExport.Failed -> "Failed to export restock.csv: ${result.message}"
                            is CsvExport.Ready ->
                                if (it(result.csv)) "Exported restock.csv" else "Failed to save restock.csv"
                        }
                    scope.launch { snackbarHostState.showSnackbar(message) }
                }
            }
        }
    return RestockExport(run, isExporting)
}

@Composable
private fun AnalyticsBody(
    viewModel: AnalyticsViewModel,
    isCompact: Boolean,
    onExportRestock: (() -> Unit)?,
    isExporting: Boolean,
) {
    val summary = viewModel.summary
    val error = viewModel.errorMessage
    when {
        error != null -> ErrorContent(errorMessage = error, onRetry = { viewModel.load() })
        summary == null ->
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        else -> {
            // Keep the previous numbers on screen while a filter change loads.
            if (viewModel.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
            SummaryCards(summary = summary, isCompact = isCompact)
            viewModel.demand?.let { DemandSection(demand = it, isCompact = isCompact) }
            RestockSection(
                rows = viewModel.restock,
                canExport = onExportRestock != null,
                isExporting = isExporting,
                onExport = { onExportRestock?.invoke() },
            )
            viewModel.utilisation?.let { UtilisationSection(utilisation = it, isCompact = isCompact) }
        }
    }
}

@Composable
private fun AnalyticsFilterBar(
    viewModel: AnalyticsViewModel,
    isCompact: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RangePills(selected = viewModel.range, onSelect = viewModel::selectRange)
        val dropdownModifier = if (isCompact) Modifier.fillMaxWidth() else Modifier.widthIn(max = FilterFieldWidth)
        val dropdowns: @Composable () -> Unit = {
            // An LA with a single lab has nothing to choose between.
            if (viewModel.labOptions.size > 1) {
                FilterDropdown(
                    label = "Lab",
                    selected = viewModel.lab,
                    options = viewModel.labOptions,
                    allLabel = "All my labs",
                    optionLabel = { it.label },
                    onSelect = viewModel::selectLab,
                    modifier = dropdownModifier,
                )
            }
            FilterDropdown(
                label = "Category",
                selected = viewModel.category,
                options = ComponentCategory.entries,
                allLabel = "All categories",
                optionLabel = { it.label },
                onSelect = viewModel::selectCategory,
                modifier = dropdownModifier,
            )
        }
        if (isCompact) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { dropdowns() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { dropdowns() }
        }
    }
}

/** Borderless pill filters, per docs/ui-conventions.md. */
@Composable
private fun RangePills(
    selected: AnalyticsRange,
    onSelect: (AnalyticsRange) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AnalyticsRange.entries.forEach { range ->
            val isSelected = selected == range
            TextButton(onClick = { onSelect(range) }, modifier = Modifier.handCursor()) {
                Text(
                    text = range.label,
                    color =
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> FilterDropdown(
    label: String,
    selected: T?,
    options: List<T>,
    allLabel: String,
    optionLabel: (T) -> String,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selected?.let(optionLabel) ?: allLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .handCursor()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(matchAnchorWidth = true),
        ) {
            DropdownMenuItem(
                text = { Text(allLabel) },
                onClick = {
                    onSelect(null)
                    expanded = false
                },
            )
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun SummaryCards(
    summary: AnalyticsSummary,
    isCompact: Boolean,
) {
    val colors = MaterialTheme.inventoryColors
    val cards: List<@Composable (Modifier) -> Unit> =
        listOf(
            { m ->
                StatCard(
                    title = "Pending approval",
                    value = summary.pendingApproval.toString(),
                    caption = "requests now",
                    tint = null,
                    modifier = m,
                )
            },
            { m ->
                StatCard(
                    title = "Active loans",
                    value = summary.activeLoans.toString(),
                    caption = "requests out now",
                    tint = null,
                    modifier = m,
                )
            },
            { m ->
                StatCard(
                    title = "Overdue",
                    value = summary.overdue.items.toString(),
                    caption = "items in ${summary.overdue.requests} expired requests",
                    tint = colors.danger.takeIf { summary.overdue.items > 0 },
                    modifier = m,
                )
            },
            { m ->
                StatCard(
                    title = "Low stock",
                    value = summary.lowStock.toString(),
                    caption = "components short of demand",
                    tint = colors.warning.takeIf { summary.lowStock > 0 },
                    modifier = m,
                )
            },
        )
    val perRow = if (isCompact) 2 else 4
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { card -> card(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    caption: String,
    tint: Color?,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val isDark = LocalIsDarkTheme.current
    Card(
        modifier = modifier,
        colors =
            CardDefaults.cardColors(
                containerColor =
                    tint?.let { lerp(start = surface, stop = it, fraction = if (isDark) 0.14f else 0.07f) }
                        ?: surface,
            ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border =
            BorderStroke(
                1.dp,
                tint?.copy(alpha = 0.35f) ?: MaterialTheme.colorScheme.outlineVariant,
            ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = tint ?: MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
