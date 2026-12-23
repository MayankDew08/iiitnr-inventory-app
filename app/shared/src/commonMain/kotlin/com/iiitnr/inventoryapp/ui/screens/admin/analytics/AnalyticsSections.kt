package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.iiitnr.inventoryapp.data.models.AnalyticsDemand
import com.iiitnr.inventoryapp.data.models.CategoryDemand
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.LabDemand
import com.iiitnr.inventoryapp.data.models.TrendBucket
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/** Characters kept in a column chart's axis label; the tooltip shows the full name. */
internal const val AXIS_LABEL_CHARS = 9

/** A titled neutral card, per docs/ui-conventions.md, with an optional header action. */

@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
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
                action?.invoke()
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
                // Paired cards share a height so the grid doesn't leave a hole under the shorter one.
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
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

/** A big number with a small label under it. */
@Composable
internal fun Headline(
    value: String,
    label: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Categorical colours for charts, from the app's semantic palette. */
@Composable
internal fun chartPalette(): List<Color> {
    val c = MaterialTheme.inventoryColors
    return listOf(
        MaterialTheme.colorScheme.primary,
        c.success,
        c.warning,
        c.actionPurple,
        c.actionCyan,
        c.danger,
        c.info,
        c.neutral,
    )
}

/** A slim horizontal bar, sized against the largest value in its group. */
@Composable
internal fun MiniBar(
    value: Int,
    max: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .height(6.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(shareOfMax(value, max))
                    .background(color, RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
internal fun DemandSection(
    demand: AnalyticsDemand,
    isCompact: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionGrid(
            isCompact = isCompact,
            sections =
                listOf(
                    { m -> TrendCard(demand, m) },
                    { m -> TopRequestedCard(demand, m) },
                ),
        )
        CategoryCard(demand.byCategory, isCompact)
        // A single-lab LA already knows which lab it all came from.
        if (demand.byLab.size > 1) LabCard(demand.byLab)
    }
}

@Composable
private fun LabCard(labs: List<LabDemand>) {
    val max = labs.maxOfOrNull { it.requested } ?: 0
    val palette = chartPalette()
    SectionCard("By lab", Modifier.fillMaxWidth(), subtitle = "Units requested per lab") {
        labs.forEachIndexed { index, lab ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Text(
                        text = ComponentLocation.labelOf(lab.lab),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        lab.requested.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                MiniBar(lab.requested, max, palette[index % palette.size], Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun TrendCard(
    demand: AnalyticsDemand,
    modifier: Modifier,
) {
    val trend = demand.trend
    val per =
        when (trend.bucket) {
            TrendBucket.MONTH -> "month"
            TrendBucket.WEEK -> "week"
        }
    val total = trend.points.sumOf { it.requested }
    SectionCard("Requests over time", modifier, subtitle = "Units requested per $per · tap a point for its value") {
        if (total == 0) {
            EmptyNote("No requests in this period.")
            return@SectionCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Headline(value = total.toString(), label = "units in period")
            Headline(value = (trend.points.maxOfOrNull { it.requested } ?: 0).toString(), label = "busiest $per")
        }
        TrendChart(
            axisLabels = trend.points.map { trendLabel(it.start, trend.bucket) },
            values = trend.points.map { it.requested },
            unit = "units",
        )
    }
}

@Composable
private fun TopRequestedCard(
    demand: AnalyticsDemand,
    modifier: Modifier,
) {
    SectionCard("Most requested", modifier, subtitle = "Top components by units asked for · tap a bar") {
        val top = demand.topComponents
        if (top.isEmpty()) {
            EmptyNote("No requests in this period.")
            return@SectionCard
        }
        RankedColumnChart(
            axisLabels = top.map { shortLabel(it.name, AXIS_LABEL_CHARS) },
            fullLabels = top.map { it.name },
            values = top.map { it.requested.toDouble() },
            unit = "units",
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Demand split by category: a donut beside a list. Tapping a slice or a
 * row expands that category to show every component in it.
 */
@Composable
private fun CategoryCard(
    categories: List<CategoryDemand>,
    isCompact: Boolean,
) {
    var expanded by remember(categories) { mutableStateOf<Int?>(null) }
    val palette = chartPalette()
    val total = categories.sumOf { it.requested }
    SectionCard(
        "By category",
        Modifier.fillMaxWidth(),
        subtitle = "Share of units requested · tap a category to see its components",
    ) {
        if (categories.isEmpty()) {
            EmptyNote("No requests in this period.")
            return@SectionCard
        }
        val selected = expanded?.let { categories.getOrNull(it) }
        val donut: @Composable () -> Unit = {
            Donut(
                values = categories.map { it.requested },
                colors = palette,
                selected = expanded,
                onSelect = { expanded = it },
                centerTitle = (selected?.requested ?: total).toString(),
                centerCaption = selected?.let(::categoryName) ?: "units",
            )
        }
        val list: @Composable (Modifier) -> Unit = { m ->
            CategoryList(
                categories = categories,
                palette = palette,
                expanded = expanded,
                onToggle = { expanded = if (expanded == it) null else it },
                modifier = m,
            )
        }
        if (isCompact) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { donut() }
            list(Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                donut()
                list(Modifier.weight(1f))
            }
        }
    }
}

private fun categoryName(category: CategoryDemand) = category.category ?: "Uncategorised"

@Composable
private fun CategoryList(
    categories: List<CategoryDemand>,
    palette: List<Color>,
    expanded: Int?,
    onToggle: (Int) -> Unit,
    modifier: Modifier,
) {
    val total = categories.sumOf { it.requested }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        categories.forEachIndexed { index, category ->
            CategoryRow(
                category = category,
                color = palette[index % palette.size],
                share = if (total == 0) null else category.requested.toDouble() / total,
                isExpanded = expanded == index,
                onToggle = { onToggle(index) },
            )
        }
    }
}

@Composable
private fun CategoryRow(
    category: CategoryDemand,
    color: Color,
    share: Double?,
    isExpanded: Boolean,
    onToggle: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (isExpanded) color.copy(alpha = 0.08f) else Color.Transparent, RoundedCornerShape(8.dp)),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .handCursor()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Text(
                text = categoryName(category),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = percentLabel(share),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = category.requested.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        AnimatedVisibility(visible = isExpanded) {
            CategoryComponents(category, color)
        }
    }
}

@Composable
private fun CategoryComponents(
    category: CategoryDemand,
    color: Color,
) {
    val max = category.components.maxOfOrNull { it.requested } ?: 0
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 28.dp, end = 12.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        category.components.forEach { component ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = component.name,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = ComponentLocation.labelOf(component.lab),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    Text(
                        text = component.requested.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                MiniBar(component.requested, max, color, Modifier.fillMaxWidth())
            }
        }
    }
}
