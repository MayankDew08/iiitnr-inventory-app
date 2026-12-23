package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.iiitnr.inventoryapp.data.models.AnalyticsUtilisation
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.DeadStockRow
import com.iiitnr.inventoryapp.data.models.Lateness
import com.iiitnr.inventoryapp.data.models.TimeOut
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/** Dead-stock rows shown on screen. */
private const val DEAD_STOCK_ROWS_SHOWN = 10

@Composable
internal fun UtilisationSection(
    utilisation: AnalyticsUtilisation,
    isCompact: Boolean,
) {
    SectionGrid(
        isCompact = isCompact,
        sections =
            listOf(
                { m -> LatenessCard(utilisation.lateness, m) },
                { m -> TimeOutCard(utilisation.timeOut, m) },
                { m -> DeadStockCard(utilisation.deadStock, m) },
            ),
    )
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
        Text(
            text = percentLabel(lateness.lateShare),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (lateness.lateLoans > 0) colors.danger else MaterialTheme.colorScheme.onSurface,
        )
        EmptyNote("${lateness.lateLoans} of ${lateness.dueLoans} loans were late")
        if (lateness.lateLoans > 0) {
            ValueRow(label = "Typical lateness (median)", value = daysLabel(lateness.medianDaysLate))
        }
    }
}

@Composable
private fun TimeOutCard(
    timeOut: TimeOut,
    modifier: Modifier,
) {
    SectionCard("Time out", modifier, subtitle = "Median days from issue to return") {
        if (timeOut.loans == 0) {
            EmptyNote("No loans came back in this period.")
            return@SectionCard
        }
        ValueRow(label = "All labs (${timeOut.loans} loans)", value = daysLabel(timeOut.medianDays), emphasise = true)
        timeOut.byLab.forEach {
            ValueRow(label = ComponentLocation.labelOf(it.lab), value = daysLabel(it.medianDays))
        }
        if (timeOut.byComponent.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Longest out",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            timeOut.byComponent.forEach { ValueRow(label = it.name, value = daysLabel(it.medianDays)) }
        }
    }
}

@Composable
private fun DeadStockCard(
    rows: List<DeadStockRow>,
    modifier: Modifier,
) {
    SectionCard("Dead stock", modifier, subtitle = "Nobody asked for these in this period") {
        if (rows.isEmpty()) {
            EmptyNote("Everything in stock was requested at least once.")
            return@SectionCard
        }
        rows.take(DEAD_STOCK_ROWS_SHOWN).forEach {
            ValueRow(label = "${it.name} · ${ComponentLocation.labelOf(it.lab)}", value = "${it.total} units")
        }
        if (rows.size > DEAD_STOCK_ROWS_SHOWN) {
            EmptyNote("And ${rows.size - DEAD_STOCK_ROWS_SHOWN} more.")
        }
    }
}

@Composable
private fun ValueRow(
    label: String,
    value: String,
    emphasise: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasise) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
