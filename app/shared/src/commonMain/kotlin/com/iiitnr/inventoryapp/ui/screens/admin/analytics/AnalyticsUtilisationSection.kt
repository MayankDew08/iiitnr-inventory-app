package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.AnalyticsUtilisation
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.DeadStockRow
import com.iiitnr.inventoryapp.data.models.Lateness
import com.iiitnr.inventoryapp.data.models.TimeOut
import com.iiitnr.inventoryapp.ui.theme.inventoryColors
import kotlin.time.Clock

/** Dead-stock rows shown on screen. */
private const val DEAD_STOCK_ROWS_SHOWN = 8

/** A late share at or above this reads as a problem (red); below it, a warning. */
private const val LATE_SHARE_ALARM = 0.25

@Composable
internal fun UtilisationSection(
    utilisation: AnalyticsUtilisation,
    isCompact: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionGrid(
            isCompact = isCompact,
            sections =
                listOf(
                    { m -> LatenessCard(utilisation.lateness, m) },
                    { m -> TimeOutCard(utilisation.timeOut, m) },
                ),
        )
        DeadStockCard(utilisation.deadStock)
    }
}

@Composable
private fun LatenessCard(
    lateness: Lateness,
    modifier: Modifier,
) {
    SectionCard("Late returns", modifier, subtitle = "Loans due in this period that came back late or are still out") {
        if (lateness.dueLoans == 0) {
            EmptyNote("No loans fell due in this period.")
            return@SectionCard
        }
        val colors = MaterialTheme.inventoryColors
        val share = lateness.lateShare ?: 0.0
        val color =
            when {
                lateness.lateLoans == 0 -> colors.success
                share >= LATE_SHARE_ALARM -> colors.danger
                else -> colors.warning
            }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            RingGauge(
                fraction = share.toFloat(),
                color = color,
                headline = percentLabel(lateness.lateShare),
                caption = "late",
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Headline(value = "${lateness.lateLoans} of ${lateness.dueLoans}", label = "loans late", color = color)
                if (lateness.lateLoans > 0) {
                    Headline(value = daysLabel(lateness.medianDaysLate), label = "typically late by")
                } else {
                    Headline(value = "All on time", label = "no late returns", color = colors.success)
                }
            }
        }
    }
}

@Composable
private fun TimeOutCard(
    timeOut: TimeOut,
    modifier: Modifier,
) {
    SectionCard("Time out", modifier, subtitle = "Median days from issue to return · tap a bar") {
        if (timeOut.loans == 0) {
            EmptyNote("No loans came back in this period.")
            return@SectionCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Headline(value = daysLabel(timeOut.medianDays), label = "typical loan")
            Headline(value = timeOut.loans.toString(), label = "loans returned")
        }
        if (timeOut.byComponent.isNotEmpty()) {
            RankedColumnChart(
                axisLabels = timeOut.byComponent.map { shortLabel(it.name, AXIS_LABEL_CHARS) },
                fullLabels = timeOut.byComponent.map { it.name },
                values = timeOut.byComponent.map { it.medianDays ?: 0.0 },
                unit = "days",
                color = MaterialTheme.inventoryColors.actionPurple,
            )
        }
        // Per-lab medians only help when there is more than one lab to compare.
        if (timeOut.byLab.size > 1) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            timeOut.byLab.forEach {
                ValueRow(label = ComponentLocation.labelOf(it.lab), value = daysLabel(it.medianDays))
            }
        }
    }
}

@Composable
private fun DeadStockCard(rows: List<DeadStockRow>) {
    val now = remember { Clock.System.now() }
    SectionCard(
        "Dead stock",
        Modifier.fillMaxWidth(),
        subtitle = "In stock, but nobody asked for these in this period",
    ) {
        if (rows.isEmpty()) {
            EmptyNote("Everything in stock was requested at least once.")
            return@SectionCard
        }
        Headline(
            value = rows.sumOf { it.available }.toString(),
            label = "idle units across ${rows.size} components",
            color = MaterialTheme.inventoryColors.neutral,
        )
        rows.take(DEAD_STOCK_ROWS_SHOWN).forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DeadStockItem(row, lastRequestedLabel(row.lastRequestedAt, now))
        }
        if (rows.size > DEAD_STOCK_ROWS_SHOWN) {
            EmptyNote("And ${rows.size - DEAD_STOCK_ROWS_SHOWN} more.")
        }
    }
}

@Composable
private fun DeadStockItem(
    row: DeadStockRow,
    lastAsked: String,
) {
    val colors = MaterialTheme.inventoryColors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${ComponentLocation.labelOf(row.lab)} · ${row.available} of ${row.total} on the shelf",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(contentAlignment = Alignment.CenterEnd) {
            StatusPill(
                text = lastAsked,
                color = if (row.lastRequestedAt == null) colors.danger else colors.neutral,
            )
        }
    }
}

@Composable
private fun ValueRow(
    label: String,
    value: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
