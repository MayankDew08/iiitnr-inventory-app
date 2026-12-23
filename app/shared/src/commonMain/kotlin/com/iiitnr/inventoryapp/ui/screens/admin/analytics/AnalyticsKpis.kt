package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.AnalyticsSummary
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

private class Kpi(
    val title: String,
    val value: Int,
    val caption: String,
    val icon: ImageVector,
    val accent: Color,
    /** Tint the whole tile: only when the number needs attention. */
    val alert: Boolean,
    /** The page this tile opens; null means the Requests screen (Pending). */
    val opens: AnalyticsDetail?,
)

/** The four headline numbers: 4 in a row on wide screens, 2×2 on phones. */
@Composable
internal fun KpiTiles(
    summary: AnalyticsSummary,
    isCompact: Boolean,
    onOpen: (AnalyticsDetail?) -> Unit,
) {
    val colors = MaterialTheme.inventoryColors
    val kpis =
        listOf(
            Kpi(
                "Pending",
                summary.pendingApproval,
                "awaiting approval",
                Icons.Outlined.HourglassTop,
                colors.pending,
                false,
                opens = null,
            ),
            Kpi(
                "On loan",
                summary.activeLoans,
                "requests out now",
                Icons.Outlined.Inventory2,
                colors.info,
                false,
                AnalyticsDetail.ON_LOAN,
            ),
            Kpi(
                "Overdue",
                summary.overdue.items,
                "items · ${summary.overdue.requests} requests",
                Icons.Outlined.WarningAmber,
                colors.danger,
                summary.overdue.items > 0,
                AnalyticsDetail.OVERDUE,
            ),
            Kpi(
                "Low stock",
                summary.lowStock,
                "below demand",
                Icons.AutoMirrored.Outlined.TrendingDown,
                colors.warning,
                summary.lowStock > 0,
                AnalyticsDetail.LOW_STOCK,
            ),
        )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        kpis.chunked(if (isCompact) 2 else 4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { kpi -> KpiTile(kpi, onClick = { onOpen(kpi.opens) }, modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun KpiTile(
    kpi: Kpi,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val tint = if (LocalIsDarkTheme.current) 0.14f else 0.07f
    // Only a tile that needs attention takes its accent; the rest stay neutral.
    val container = if (kpi.alert) lerp(surface, kpi.accent, tint) else surface
    val border = if (kpi.alert) kpi.accent.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
    val valueColor = if (kpi.alert) kpi.accent else MaterialTheme.colorScheme.onSurface
    Card(
        onClick = onClick,
        modifier = modifier.handCursor(),
        colors = CardDefaults.cardColors(containerColor = container),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiIcon(kpi)
                Text(
                    text = kpi.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                // Says "this opens something" without another line of text.
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Open ${kpi.title}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column {
                Text(
                    text = kpi.value.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                )
                Text(
                    text = kpi.caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The tile's icon on a soft badge of its accent colour. */
@Composable
private fun KpiIcon(kpi: Kpi) {
    val badge = kpi.accent.copy(alpha = if (LocalIsDarkTheme.current) 0.24f else 0.14f)
    Box(
        modifier = Modifier.size(32.dp).background(badge, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(kpi.icon, contentDescription = null, tint = kpi.accent, modifier = Modifier.size(18.dp))
    }
}
