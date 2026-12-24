package com.materialchat.ui.screens.insights.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.ExpressiveMotion
import kotlin.math.abs
import kotlin.math.roundToInt

/** Steps a line is drawn in: more than one per day of the longest daily graph, so peaks stay whole. */
private const val LINE_STEPS = 240

/** Numbers that move to new ones together. Read in a draw block, a frame only draws again. */
@Stable
internal class Morph(private val size: Int) {
    private val from = FloatArray(size)
    private val to = FloatArray(size)
    private val progress = Animatable(1f)

    operator fun get(index: Int): Float = from[index] + (to[index] - from[index]) * progress.value

    suspend fun moveTo(target: FloatArray) {
        val now = FloatArray(size) { get(it) }
        progress.snapTo(0f)
        now.copyInto(from)
        target.copyInto(to)
        progress.animateTo(1f, ExpressiveMotion.Spatial.dataReveal())
    }
}

/** Starts at zero and follows [target], which the caller remembers: a new array is a new move. */
@Composable
internal fun rememberMorph(target: FloatArray): Morph {
    val morph = remember(target.size) { Morph(target.size) }
    LaunchedEffect(morph, target) { morph.moveTo(target) }
    return morph
}

/** The points of a line: [xs] rising, one or more. Values above [top] are drawn at the top. */
@Stable
internal class LinePoints(
    val xs: FloatArray,
    ys: FloatArray,
    val top: Double = roundTop(ys.maxOrNull()?.toDouble() ?: 0.0)
) {
    val curve = FloatArray(LINE_STEPS).also { out ->
        sampleCurve(xs, FloatArray(ys.size) { (ys[it] / top).toFloat().coerceAtMost(1f) }, out)
    }

    fun fraction(index: Int): Float =
        if (xs.size < 2) 0.5f else (xs[index] - xs[0]) / (xs[xs.size - 1] - xs[0])

    fun nearest(fraction: Float): Int = xs.indices.minBy { abs(fraction(it) - fraction) }
}

/**
 * A smooth filled line. Tap it or slide along it to pick a point; TalkBack steps through the points
 * like a slider.
 *
 * @param topLabel What the upper guide line stands for
 * @param description The numbers of the whole graph in words
 * @param valueText One point in words
 */
@Composable
internal fun LineGraph(
    points: LinePoints,
    topLabel: String,
    color: Color,
    description: String,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    valueText: (Int) -> String,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val morph = rememberMorph(points.curve)
    val shown = remember(points) { intArrayOf(points.xs.size - 1) }
    if (selected != null) shown[0] = selected
    val markerX = animateFloatAsState(points.fraction(shown[0]), ExpressiveMotion.Spatial.default(), label = "markerX")
    val markerAlpha = animateFloatAsState(if (selected != null) 1f else 0f, ExpressiveMotion.Effects.alpha(), label = "markerAlpha")

    val density = LocalDensity.current
    val stroke = remember(density) {
        with(density) { Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round) }
    }
    val fill = remember(color) { Brush.verticalGradient(listOf(color.copy(alpha = 0.36f), color.copy(alpha = 0.04f))) }
    val line = remember { Path() }
    val area = remember { Path() }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val label = remember(measurer, topLabel, labelStyle) { measurer.measure(topLabel, labelStyle, maxLines = 1) }
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val guide = MaterialTheme.colorScheme.outlineVariant
    val ring = MaterialTheme.colorScheme.surfaceContainerHigh

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pickable(points.xs.size, selected, points::nearest, onSelect, description, valueText)
    ) {
        val inset = 7.dp.toPx()
        val top = label.size.height + inset
        val bottom = size.height - inset
        val width = size.width - 2 * inset
        fun yOf(value: Float) = bottom - (bottom - top) * value.coerceIn(0f, 1.05f)

        drawText(label, labelColor)
        drawLine(guide, Offset(0f, top), Offset(size.width, top), 1.dp.toPx())
        drawLine(guide, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())

        if (points.xs.size > 1) {
            line.rewind()
            area.rewind()
            area.moveTo(inset, bottom)
            for (step in 0 until LINE_STEPS) {
                val x = inset + width * step / (LINE_STEPS - 1)
                val y = yOf(morph[step])
                if (step == 0) line.moveTo(x, y) else line.lineTo(x, y)
                area.lineTo(x, y)
            }
            area.lineTo(inset + width, bottom)
            area.close()
            drawPath(area, fill)
            drawPath(line, color, style = stroke)
        }
        // With few points it matters which parts of the line were measured.
        if (points.xs.size <= 12) {
            for (index in points.xs.indices) {
                val fraction = points.fraction(index)
                drawCircle(color, 4.dp.toPx(), Offset(inset + width * fraction, yOf(morph.at(fraction))))
            }
        }
        val alpha = markerAlpha.value
        if (alpha > 0f) {
            val x = inset + width * markerX.value
            val y = yOf(morph.at(markerX.value))
            drawLine(color, Offset(x, top), Offset(x, bottom), 2.dp.toPx(), StrokeCap.Round, alpha = 0.5f * alpha)
            drawCircle(ring, 9.dp.toPx(), Offset(x, y), alpha = alpha)
            drawCircle(color, 6.dp.toPx(), Offset(x, y), alpha = alpha)
        }
    }
}

private fun Morph.at(fraction: Float): Float =
    get((fraction * (LINE_STEPS - 1)).roundToInt().coerceIn(0, LINE_STEPS - 1))

/**
 * Rounded bars, one per count, with the highest or the picked one in full colour.
 *
 * @param axis The label under a bar, or null for none
 */
@Composable
internal fun BarGraph(
    counts: List<Int>,
    axis: List<String?>,
    color: Color,
    description: String,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    valueText: (Int) -> String,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val highest = remember(counts) { counts.indices.maxByOrNull { counts[it] } ?: 0 }
    val morph = rememberMorph(
        remember(counts) {
            val most = maxOf(1, counts.maxOrNull() ?: 1)
            FloatArray(counts.size) { counts[it] / most.toFloat() }
        }
    )
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val labels = remember(measurer, axis, labelStyle) {
        axis.map { text -> text?.let { measurer.measure(it, labelStyle, maxLines = 1) } }
    }
    val labelHeight = remember(labels) { labels.maxOf { it?.size?.height ?: 0 } }
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val quiet = lerp(MaterialTheme.colorScheme.surfaceContainerHigh, color, 0.45f)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pickable(
                counts.size, selected,
                { fraction -> (fraction * counts.size).toInt().coerceIn(0, counts.size - 1) },
                onSelect, description, valueText
            )
    ) {
        val slot = size.width / counts.size
        val barWidth = minOf(slot * 0.72f, 28.dp.toPx())
        val bottom = size.height - labelHeight - 6.dp.toPx()
        val stub = minOf(barWidth, 6.dp.toPx())
        for (index in counts.indices) {
            val center = slot * (index + 0.5f)
            // Nothing written then is a small stub: the hour is there, but it is empty.
            val barHeight = maxOf(stub, bottom * morph[index])
            drawRoundRect(
                color = if (index == (selected ?: highest)) color else quiet,
                topLeft = Offset(center - barWidth / 2, bottom - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(minOf(barWidth, barHeight) / 2)
            )
            labels[index]?.let {
                val x = (center - it.size.width / 2f).coerceIn(0f, maxOf(0f, size.width - it.size.width))
                drawText(it, labelColor, Offset(x, size.height - it.size.height))
            }
        }
    }
}

/** A ring of shares that add up to 1, clockwise from the top. */
@Composable
internal fun ShareRing(shares: FloatArray, colors: List<Color>, modifier: Modifier = Modifier) {
    val morph = rememberMorph(shares)
    val density = LocalDensity.current
    val stroke = remember(density) { with(density) { Stroke(20.dp.toPx()) } }
    val single = remember(shares) { shares.count { it > 0f } < 2 }
    Canvas(modifier) {
        val inset = stroke.width / 2
        val arc = Size(size.width - stroke.width, size.height - stroke.width)
        val gap = if (single) 0f else 3f
        var start = -90f
        for (index in shares.indices) {
            val sweep = 360f * morph[index]
            if (sweep > 0.1f) {
                drawArc(colors[index], start + gap / 2, maxOf(sweep - gap, 1f), false, Offset(inset, inset), arc, style = stroke)
            }
            start += sweep
        }
    }
}

/** Picking by tap (again to let go) or by sliding sideways, and as a slider for TalkBack. */
@Composable
private fun Modifier.pickable(
    count: Int,
    selected: Int?,
    indexAt: (Float) -> Int,
    onSelect: (Int?) -> Unit,
    description: String,
    valueText: (Int) -> String
): Modifier {
    val haptics = rememberHapticFeedback()
    val currentSelected by rememberUpdatedState(selected)
    val currentIndexAt by rememberUpdatedState(indexAt)
    val currentOnSelect by rememberUpdatedState(onSelect)
    fun pick(index: Int?) {
        if (index == currentSelected) return
        haptics.perform(HapticPattern.SEGMENT_TICK)
        currentOnSelect(index)
    }
    return this
        .pointerInput(Unit) {
            detectTapGestures { touch ->
                val index = currentIndexAt(touch.x / size.width)
                pick(if (index == currentSelected) null else index)
            }
        }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { pick(currentIndexAt(it.x / size.width)) }
            ) { change, _ ->
                change.consume()
                pick(currentIndexAt(change.position.x / size.width))
            }
        }
        .semantics {
            contentDescription = description
            stateDescription = selected?.let(valueText).orEmpty()
            if (count > 1) {
                progressBarRangeInfo = ProgressBarRangeInfo((selected ?: 0).toFloat(), 0f..(count - 1f), count - 2)
                setProgress { value ->
                    currentOnSelect(value.roundToInt().coerceIn(0, count - 1))
                    true
                }
            }
        }
}
