package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/** Rows shown on screen; the CSV export always has the full list. */
private const val RESTOCK_ROWS_SHOWN = 12

@Composable
internal fun urgencyColor(urgency: CoverUrgency): Color {
    val colors = MaterialTheme.inventoryColors
    return when (urgency) {
        CoverUrgency.URGENT -> colors.danger
        CoverUrgency.SHORT -> colors.warning
        CoverUrgency.OK -> colors.success
    }
}

private fun urgencyName(urgency: CoverUrgency) =
    when (urgency) {
        CoverUrgency.URGENT -> "Urgent"
        CoverUrgency.SHORT -> "Short"
        CoverUrgency.OK -> "OK"
    }

@Composable
internal fun RestockSection(
    rows: List<RestockRow>,
    canExport: Boolean,
    isExporting: Boolean,
    onExport: () -> Unit,
) {
    var filter by remember(rows) { mutableStateOf<CoverUrgency?>(null) }
    val counts = remember(rows) { urgencyCounts(rows) }
    val shown = rows.filter { filter == null || coverUrgency(it) == filter }
    SectionCard(
        title = "Restock",
        subtitle = "What will run out first, at this period's demand",
        modifier = Modifier.fillMaxWidth(),
        action =
            if (canExport) {
                { ExportCsvButton(enabled = rows.isNotEmpty(), isExporting = isExporting, onClick = onExport) }
            } else {
                null
            },
    ) {
        if (rows.isEmpty()) {
            EmptyNote("Nothing was requested in this period.")
            return@SectionCard
        }
        UrgencyFilter(counts, filter, onSelect = { filter = if (filter == it) null else it })
        RestockRows(shown)
    }
}

/** Urgent / Short / OK pills with counts; tapping one shows only that group, tapping it again shows all. */
@Composable
internal fun UrgencyFilter(
    counts: Map<CoverUrgency, Int>,
    selected: CoverUrgency?,
    onSelect: (CoverUrgency) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CoverUrgency.entries.forEach { urgency ->
            UrgencyPill(
                urgency = urgency,
                count = counts[urgency] ?: 0,
                isSelected = selected == urgency,
                onClick = { onSelect(urgency) },
            )
        }
    }
}

@Composable
private fun RestockRows(rows: List<RestockRow>) {
    if (rows.isEmpty()) EmptyNote("No components in this group.")
    rows.take(RESTOCK_ROWS_SHOWN).forEachIndexed { index, row ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RestockRowItem(row)
    }
    if (rows.size > RESTOCK_ROWS_SHOWN) {
        EmptyNote("Showing $RESTOCK_ROWS_SHOWN of ${rows.size}. Export the CSV for the full list.")
    }
}

/** A borderless pill filter (docs/ui-conventions.md) with a coloured dot and count. */
@Composable
private fun UrgencyPill(
    urgency: CoverUrgency,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val color = urgencyColor(urgency)
    TextButton(onClick = onClick, modifier = Modifier.handCursor()) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(
            text = "${urgencyName(urgency)} $count",
            color = if (isSelected) color else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
internal fun ExportCsvButton(
    enabled: Boolean,
    isExporting: Boolean,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled && !isExporting, modifier = Modifier.handCursor()) {
        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (isExporting) "Exporting…" else "Export CSV")
    }
}

@Composable
internal fun RestockRowItem(row: RestockRow) {
    val urgency = coverUrgency(row)
    val color = urgencyColor(urgency)
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(ComponentLocation.labelOf(row.lab), row.category).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // How much of this period's issued demand the shelf could cover.
            MiniBar(value = row.available, max = row.issued, color = color, modifier = Modifier.fillMaxWidth())
            Text(
                text = stockLine(row),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StatusPill(text = coverLabel(row.daysOfCover), color = color)
    }
}

@Composable
internal fun StatusPill(
    text: String,
    color: Color,
) {
    val isDark = LocalIsDarkTheme.current
    Box(
        modifier =
            Modifier
                .widthIn(min = 72.dp)
                .background(color.copy(alpha = if (isDark) 0.24f else 0.14f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}
