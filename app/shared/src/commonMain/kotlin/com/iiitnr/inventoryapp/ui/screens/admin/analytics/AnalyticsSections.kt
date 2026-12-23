package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.AnalyticsDemand
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.DemandTrend
import com.iiitnr.inventoryapp.data.models.RestockRow
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/** A titled neutral card, per docs/ui-conventions.md. */
@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

/** Places sections two per row on wide screens and stacks them on compact ones. */
@Composable
internal fun SectionGrid(
    isCompact: Boolean,
    sections: List<@Composable (Modifier) -> Unit>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (isCompact) {
            sections.forEach { it(Modifier.fillMaxWidth()) }
        } else {
            sections.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { it(Modifier.weight(1f)) }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun EmptyNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One labelled horizontal bar, sized against the largest value in its chart. */
@Composable
internal fun BarRow(
    label: String,
    value: Int,
    max: Int,
    caption: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            caption?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(shareOfMax(value, max))
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
internal fun DemandSection(
    demand: AnalyticsDemand,
    isCompact: Boolean,
) {
    SectionGrid(
        isCompact = isCompact,
        sections =
            listOf(
                { m -> TopRequestedCard(demand, m) },
                { m -> TrendCard(demand.trend, m) },
                { m ->
                    SectionCard("By category", m, subtitle = "Units requested") {
                        val max = demand.byCategory.maxOfOrNull { it.requested } ?: 0
                        if (demand.byCategory.isEmpty()) EmptyNote("No requests in this period.")
                        demand.byCategory.forEach { BarRow(it.category ?: "Uncategorised", it.requested, max) }
                    }
                },
                { m ->
                    SectionCard("By lab", m, subtitle = "Units requested") {
                        val max = demand.byLab.maxOfOrNull { it.requested } ?: 0
                        if (demand.byLab.isEmpty()) EmptyNote("No requests in this period.")
                        demand.byLab.forEach { BarRow(ComponentLocation.labelOf(it.lab), it.requested, max) }
                    }
                },
            ),
    )
}

@Composable
private fun TopRequestedCard(
    demand: AnalyticsDemand,
    modifier: Modifier,
) {
    SectionCard("Most requested", modifier, subtitle = "Units requested in this period, any outcome") {
        val max = demand.topComponents.maxOfOrNull { it.requested } ?: 0
        if (demand.topComponents.isEmpty()) EmptyNote("No requests in this period.")
        demand.topComponents.forEach {
            BarRow(
                label = it.name,
                value = it.requested,
                max = max,
                caption = ComponentLocation.labelOf(it.lab),
            )
        }
    }
}

@Composable
private fun TrendCard(
    trend: DemandTrend,
    modifier: Modifier,
) {
    val perLabel = if (trend.bucket == "month") "month" else "week"
    SectionCard("Requests over time", modifier, subtitle = "Units requested per $perLabel") {
        val points = trend.points
        val max = points.maxOfOrNull { it.requested } ?: 0
        if (points.isEmpty() || max == 0) {
            EmptyNote("No requests in this period.")
            return@SectionCard
        }
        Text(
            text = "Peak: $max",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TrendLine(values = points.map { it.requested }, max = max)
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = trendLabel(points.first().start, trend.bucket),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = trendLabel(points.last().start, trend.bucket),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TrendLine(
    values: List<Int>,
    max: Int,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val baseline = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
        val stepX = if (values.size > 1) size.width / (values.size - 1) else 0f

        fun point(index: Int) =
            Offset(
                x = if (values.size > 1) index * stepX else size.width / 2,
                y = size.height * (1f - shareOfMax(values[index], max)),
            )
        drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        val path =
            Path().apply {
                values.indices.forEach { i ->
                    val p = point(i)
                    if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
            }
        drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        values.indices.forEach { i -> drawCircle(lineColor, radius = 3.dp.toPx(), center = point(i)) }
    }
}

/** Rows shown on screen; the CSV export always has the full list. */
private const val RESTOCK_ROWS_SHOWN = 15

@Composable
internal fun RestockSection(
    rows: List<RestockRow>,
    canExport: Boolean,
    isExporting: Boolean,
    onExport: () -> Unit,
) {
    SectionCard(
        title = "Restock list",
        subtitle = "Components people asked for, fewest days of stock left first",
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (canExport) ExportCsvButton(enabled = rows.isNotEmpty(), isExporting = isExporting, onClick = onExport)
        if (rows.isEmpty()) {
            EmptyNote("Nothing was requested in this period.")
            return@SectionCard
        }
        rows.take(RESTOCK_ROWS_SHOWN).forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RestockRowItem(row)
        }
        if (rows.size > RESTOCK_ROWS_SHOWN) {
            EmptyNote("Showing $RESTOCK_ROWS_SHOWN of ${rows.size}. Export the CSV for the full list.")
        }
    }
}

@Composable
private fun ExportCsvButton(
    enabled: Boolean,
    isExporting: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled && !isExporting,
        modifier = Modifier.handCursor(),
    ) {
        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (isExporting) "Exporting…" else "Export CSV")
    }
}

@Composable
private fun RestockRowItem(row: RestockRow) {
    val colors = MaterialTheme.inventoryColors
    val coverColor =
        when {
            row.daysOfCover < URGENT_COVER_DAYS -> colors.danger
            row.shortfall > 0 -> colors.warning
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = restockDetail(row),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = coverLabel(row.daysOfCover),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = coverColor,
        )
    }
}

private fun restockDetail(row: RestockRow): String =
    buildString {
        append(ComponentLocation.labelOf(row.lab))
        append(" · ${row.available} of ${row.total} on the shelf · ${row.requested} requested")
        if (row.shortfall > 0) append(" · ${row.shortfall} short")
        if (row.unmet > 0) append(" · ${row.unmet} not handed over")
    }
