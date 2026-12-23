package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarkerController
import com.patrykandpatrick.vico.compose.cartesian.marker.ColumnCartesianLayerMarkerTarget
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.LineCartesianLayerMarkerTarget
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.min

private val ChartHeight = 200.dp

/** Full labels for each x position, so the marker can name what is under the finger. */
private val FullLabelsKey = ExtraStore.Key<List<String>>()

/**
 * The tooltip shown when a point or column is tapped or clicked (tap again
 * to hide): "<label> · <value> <unit>". Tap rather than hover so phones
 * and desktop behave the same.
 */
@Composable
private fun rememberValueMarker(unit: String): DefaultCartesianMarker {
    val colors = MaterialTheme.colorScheme
    val label =
        rememberTextComponent(
            style = TextStyle(color = colors.inverseOnSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            padding = Insets(8.dp, 4.dp, 8.dp, 4.dp),
            background = rememberShapeComponent(fill = Fill(colors.inverseSurface), shape = RoundedCornerShape(6.dp)),
        )
    val formatter =
        remember(unit) {
            DefaultCartesianMarker.ValueFormatter { context, targets ->
                val target = targets.firstOrNull() ?: return@ValueFormatter ""
                val x = target.x.toInt()
                val name =
                    context.model.extraStore
                        .getOrNull(FullLabelsKey)
                        ?.getOrNull(x)
                        .orEmpty()
                val value = target.yValue()
                "$name · ${value.toInt()} $unit"
            }
        }
    return rememberDefaultCartesianMarker(
        label = label,
        valueFormatter = formatter,
        guideline = rememberLineComponent(fill = Fill(colors.outline.copy(alpha = 0.5f)), thickness = 1.dp),
    )
}

private fun CartesianMarker.Target.yValue(): Double =
    when (this) {
        is LineCartesianLayerMarkerTarget -> points.firstOrNull()?.entry?.y ?: 0.0
        is ColumnCartesianLayerMarkerTarget -> columns.firstOrNull()?.entry?.y ?: 0.0
        else -> 0.0
    }

@Composable
private fun rememberAxisLabel() =
    rememberTextComponent(
        style = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp),
        padding = Insets(4.dp, 2.dp, 4.dp, 2.dp),
    )

@Composable
private fun rememberGuideline() =
    rememberLineComponent(fill = Fill(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)), thickness = 1.dp)

/**
 * Units requested per week or month as an area line. Tap a point to read
 * its exact value.
 */
@Composable
internal fun TrendChart(
    axisLabels: List<String>,
    values: List<Int>,
    unit: String,
    modifier: Modifier = Modifier,
) {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(axisLabels, values) {
        producer.runTransaction {
            lineModel { series(values.ifEmpty { listOf(0) }) }
            extras { it[FullLabelsKey] = axisLabels }
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val line =
        LineCartesianLayer.rememberLine(
            fill = remember(primary) { LineCartesianLayer.LineFill.single(Fill(primary)) },
            areaFill =
                remember(primary) {
                    LineCartesianLayer.AreaFill.single(
                        Fill(Brush.verticalGradient(listOf(primary.copy(alpha = 0.35f), Color.Transparent))),
                    )
                },
            // Straight segments: a smoothed curve overshoots and suggests values that were never there.
            pointProvider =
                LineCartesianLayer.PointProvider.single(
                    LineCartesianLayer.Point(
                        rememberShapeComponent(
                            fill = Fill(MaterialTheme.colorScheme.surfaceContainerLow),
                            shape = CircleShape,
                            strokeFill = Fill(primary),
                            strokeThickness = 2.dp,
                        ),
                        size = 8.dp,
                    ),
                ),
        )
    CartesianChartHost(
        chart =
            rememberCartesianChart(
                rememberLineCartesianLayer(lineProvider = LineCartesianLayer.LineProvider.series(line)),
                startAxis =
                    VerticalAxis.rememberStart(
                        label = rememberAxisLabel(),
                        line = null,
                        tick = null,
                        guideline = rememberGuideline(),
                    ),
                bottomAxis =
                    HorizontalAxis.rememberBottom(
                        label = rememberAxisLabel(),
                        guideline = null,
                        tick = null,
                        line = rememberGuideline(),
                        valueFormatter = labelFormatter(),
                    ),
                marker = rememberValueMarker(unit),
                markerController = CartesianMarkerController.rememberToggleOnTap(),
            ),
        modelProducer = producer,
        modifier = modifier.fillMaxWidth().height(ChartHeight),
        scrollState = rememberVicoScrollState(scrollEnabled = false),
    )
}

/**
 * One column per item, tallest first as given. [axisLabels] are the short
 * names under each column; [fullLabels] are shown in the tooltip.
 */
@Composable
internal fun RankedColumnChart(
    axisLabels: List<String>,
    fullLabels: List<String>,
    values: List<Double>,
    unit: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(axisLabels, values) {
        producer.runTransaction {
            columnModel { series(values.ifEmpty { listOf(0.0) }) }
            extras {
                it[FullLabelsKey] = fullLabels
                it[AxisLabelsKey] = axisLabels
            }
        }
    }
    val column =
        rememberLineComponent(
            // Solid, not a gradient: Vico takes the tooltip colour from this fill and
            // shows no tooltip at all when it cannot read one from a brush.
            fill = Fill(color.copy(alpha = 0.85f)),
            thickness = 22.dp,
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
        )
    CartesianChartHost(
        chart =
            rememberCartesianChart(
                rememberColumnCartesianLayer(columnProvider = ColumnCartesianLayer.ColumnProvider.series(column)),
                startAxis =
                    VerticalAxis.rememberStart(
                        label = rememberAxisLabel(),
                        line = null,
                        tick = null,
                        guideline = rememberGuideline(),
                    ),
                bottomAxis =
                    HorizontalAxis.rememberBottom(
                        label = rememberAxisLabel(),
                        labelRotationDegrees = -45f,
                        guideline = null,
                        tick = null,
                        line = rememberGuideline(),
                        valueFormatter = labelFormatter(AxisLabelsKey),
                    ),
                marker = rememberValueMarker(unit),
                markerController = CartesianMarkerController.rememberToggleOnTap(),
            ),
        modelProducer = producer,
        modifier = modifier.fillMaxWidth().height(ChartHeight + 40.dp),
        scrollState = rememberVicoScrollState(scrollEnabled = false),
    )
}

/** Short x-axis labels for column charts (the tooltip uses the full ones). */
private val AxisLabelsKey = ExtraStore.Key<List<String>>()

@Composable
private fun labelFormatter(key: ExtraStore.Key<List<String>> = FullLabelsKey): CartesianValueFormatter =
    remember(key) {
        CartesianValueFormatter { context, x, _ ->
            context.model.extraStore
                .getOrNull(key)
                ?.getOrNull(x.toInt())
                .orEmpty()
        }
    }

/**
 * A donut with one slice per value. Tapping a slice selects it (tap it
 * again to clear); the selected slice is drawn thicker and the rest fade.
 */
@Composable
internal fun Donut(
    values: List<Int>,
    colors: List<Color>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    centerTitle: String,
    centerCaption: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 168.dp,
) {
    val sweeps = remember(values) { donutSweeps(values) }
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(
            modifier =
                Modifier
                    .size(diameter)
                    .pointerInput(sweeps, selected) {
                        detectTapGestures { tap ->
                            val index = sliceIndexAt(clockAngle(tap, Offset(size.width / 2f, size.height / 2f)), sweeps)
                            onSelect(if (index == selected) null else index)
                        }
                    },
        ) { drawDonut(sweeps, colors, selected, track) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                centerCaption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A 270° gauge filled to [fraction] (0..1), with a headline and caption in the middle. */
@Composable
internal fun RingGauge(
    fraction: Float,
    color: Color,
    headline: String,
    caption: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 148.dp,
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(diameter)) {
            val stroke = min(size.width, size.height) * 0.11f
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(
                track,
                135f,
                270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            if (fraction > 0f) {
                drawArc(
                    color,
                    135f,
                    270f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                headline,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = color,
            )
            Text(
                caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Degrees clockwise from 12 o'clock of [point] around [center], in -180..180. */
private fun clockAngle(
    point: Offset,
    center: Offset,
): Float = (atan2((point.x - center.x).toDouble(), (center.y - point.y).toDouble()) * 180.0 / PI).toFloat()

/** Draws the track, then one arc per non-empty slice; the selected one thicker, the rest faded. */
private fun DrawScope.drawDonut(
    sweeps: List<Float>,
    colors: List<Color>,
    selected: Int?,
    track: Color,
) {
    val stroke = size.minDimension * 0.16f
    val inset = stroke / 2f + 4.dp.toPx()
    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
    val topLeft = Offset(inset, inset)
    drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
    // A hairline gap between slices, unless one slice is the whole ring.
    val gap = if (sweeps.count { it > 0f } > 1) 1.5f else 0f
    var start = -90f
    sweeps.forEachIndexed { index, sweep ->
        if (sweep > 0f) {
            val faded = selected != null && index != selected
            drawArc(
                color = colors[index % colors.size].copy(alpha = if (faded) 0.35f else 1f),
                startAngle = start + gap / 2,
                sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(if (index == selected) stroke * 1.25f else stroke, cap = StrokeCap.Butt),
            )
        }
        start += sweep
    }
}
