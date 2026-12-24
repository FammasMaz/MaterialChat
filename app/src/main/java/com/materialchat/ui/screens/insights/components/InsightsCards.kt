package com.materialchat.ui.screens.insights.components

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.InsightsData
import com.materialchat.domain.model.ModelSpeedItem
import com.materialchat.domain.model.SpeedPoint
import com.materialchat.domain.model.TimeStep
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveButtonStyle
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.TallSurface
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.util.ModelNameParser
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Every graph of the page, in one column or in two where there is room. Does not scroll itself. */
@Composable
internal fun InsightsCards(data: InsightsData, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val textScale = LocalDensity.current.fontScale
        val twoColumns = maxWidth / textScale >= 600.dp
        val tilesPerRow = if (maxWidth / textScale >= 520.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            Headlines(data, tilesPerRow)
            ActivityCard(data)
            if (twoColumns) {
                Row(horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(CARD_GAP)) {
                        FirstTokenCard(data)
                        ShareCard(data)
                    }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(CARD_GAP)) {
                        WritingSpeedCard(data)
                        WhenCard(data)
                    }
                }
            } else {
                FirstTokenCard(data)
                WritingSpeedCard(data)
                ShareCard(data)
                WhenCard(data)
            }
        }
    }
}

private val CARD_GAP = 12.dp

/** A pill at normal text size, but not a circle when large text makes the tile tall. */
private val ROUND_TILE = RoundedCornerShape(40.dp)
private val GRAPH_HEIGHT = 168.dp
private val TREND_HEIGHT = 112.dp

/** Models shown before "Show all". */
private const val MODELS_SHOWN = 6

/** Models with their own part of the ring; the rest share one. */
private const val SHARES_SHOWN = 5

// ---------- Headline numbers ----------

@Composable
private fun Headlines(data: InsightsData, perRow: Int) {
    val colors = MaterialTheme.colorScheme
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m -> Headline(data.messages.toDouble(), "Messages", colors.primaryContainer, colors.onPrimaryContainer, ExpressiveShapes.Card, m) { grouped(it) } },
        { m -> Headline(data.chats.toDouble(), "Chats", colors.secondaryContainer, colors.onSecondaryContainer, ROUND_TILE, m) { grouped(it) } },
        { m -> Headline(data.firstTokenMs, "To first token", colors.tertiaryContainer, colors.onTertiaryContainer, ROUND_TILE, m) { formatWait(it) } },
        { m -> Headline(data.tokensPerSecond, "Tokens per second", colors.surfaceContainerHigh, colors.onSurface, ExpressiveShapes.Card, m) { formatTokensPerSecond(it) } }
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                row.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

private fun grouped(value: Double): String = String.format(Locale.getDefault(), "%,d", Math.round(value))

@Composable
private fun Headline(
    value: Double?,
    label: String,
    container: Color,
    content: Color,
    shape: Shape,
    modifier: Modifier,
    format: (Double) -> String
) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(value) { shown.animateTo((value ?: 0.0).toFloat(), ExpressiveMotion.Spatial.dataReveal()) }
    Column(
        modifier = modifier
            .background(container, shape)
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .clearAndSetSemantics {
                contentDescription = "$label: ${value?.let(format) ?: "not enough replies yet"}"
            },
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (value == null) "–" else format(maxOf(0.0, shown.value.toDouble())),
            style = MaterialTheme.typography.headlineSmall,
            color = content,
            maxLines = 1
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

// ---------- Cards ----------

@Composable
private fun GraphCard(title: String, caption: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Grows with the number of models, so not a Surface.
    TallSurface(shape = ExpressiveShapes.Card, color = colors.surfaceContainerHigh, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Column {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Text(caption, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            content()
        }
    }
}

@Composable
private fun NotEnough(text: String = "Not enough replies yet") {
    Text(
        text = text,
        modifier = Modifier.padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun EndLabels(first: String, last: String) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) {
        val style = MaterialTheme.typography.labelSmall
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(first, style = style, color = color)
        Text(last, style = style, color = color)
    }
}

@Composable
private fun ActivityCard(data: InsightsData) {
    val points = remember(data) {
        LinePoints(
            xs = FloatArray(data.activity.size) { data.activity[it].start.toEpochDay().toFloat() },
            ys = FloatArray(data.activity.size) { data.activity[it].messages.toFloat() }
        )
    }
    var selected by remember(data) { mutableStateOf<Int?>(null) }
    val step = data.activityStep
    fun text(index: Int) = "${stepName(data.activity[index].start, step)}: ${messages(data.activity[index].messages)}"
    val busiest = remember(data) { data.activity.maxByOrNull { it.messages } }

    GraphCard(
        title = "Messages per ${step.word}",
        caption = selected?.let(::text)
            ?: busiest?.let { "Most: ${stepName(it.start, step)}, ${messages(it.messages)}" }.orEmpty()
    ) {
        if (data.activity.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LineGraph(
                    points = points,
                    topLabel = grouped(points.top),
                    color = MaterialTheme.colorScheme.primary,
                    description = "Messages per ${step.word}. ${messages(data.messages)} in all" +
                        busiest?.let { ", most on ${stepName(it.start, step)} with ${it.messages}" }.orEmpty(),
                    selected = selected,
                    onSelect = { selected = it },
                    valueText = ::text,
                    height = GRAPH_HEIGHT
                )
                EndLabels(stepName(data.activity.first().start, step), stepName(data.activity.last().start, step))
            }
        }
    }
}

@Composable
private fun FirstTokenCard(data: InsightsData) {
    ModelBarsCard(
        title = "Time to first token",
        caption = "How long a model takes to start. Shorter is better.",
        trendTitle = "Time to first token",
        models = data.modelSpeeds,
        step = data.trendStep,
        color = MaterialTheme.colorScheme.tertiary,
        shorterIsBetter = true,
        typical = { it.firstTokenMs },
        slow = { it.slowFirstTokenMs },
        point = { it.firstTokenMs },
        format = ::formatWait
    )
}

@Composable
private fun WritingSpeedCard(data: InsightsData) {
    ModelBarsCard(
        title = "Tokens per second",
        caption = "How fast a model writes once it starts. Longer is better.",
        trendTitle = "Tokens per second",
        models = remember(data) { data.modelSpeeds.filter { it.tokensPerSecond != null } },
        step = data.trendStep,
        color = MaterialTheme.colorScheme.primary,
        shorterIsBetter = false,
        typical = { it.tokensPerSecond ?: 0.0 },
        slow = null,
        point = { it.tokensPerSecond },
        format = ::formatTokensPerSecond
    )
}

/** One bar per model, best first. A tap opens the model's own graph over time under its bar. */
@Composable
private fun ModelBarsCard(
    title: String,
    caption: String,
    trendTitle: String,
    models: List<ModelSpeedItem>,
    step: TimeStep,
    color: Color,
    shorterIsBetter: Boolean,
    typical: (ModelSpeedItem) -> Double,
    slow: ((ModelSpeedItem) -> Double)?,
    point: (SpeedPoint) -> Double?,
    format: (Double) -> String
) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var all by rememberSaveable { mutableStateOf(false) }
    val quiet = lerp(MaterialTheme.colorScheme.surfaceContainerHigh, color, 0.4f)
    GraphCard(title, caption) {
        if (models.isEmpty()) {
            NotEnough()
            return@GraphCard
        }
        // The most used ones first; those are then put in order of speed.
        val shown = remember(models, all) {
            val part = if (all) models else models.take(MODELS_SHOWN)
            if (shorterIsBetter) part.sortedBy(typical) else part.sortedByDescending(typical)
        }
        // One model with very slow replies must not press all other bars flat; its number is still
        // written out, and its bar runs off the end.
        val end = remember(shown) {
            val typicalMax = shown.maxOf(typical)
            maxOf(1.0, slow?.let { minOf(shown.maxOf(it), typicalMax * 2.5) } ?: typicalMax)
        }
        if (slow != null) {
            FlowRowLegend(listOf(color to "Typical", quiet to "Slowest 1 in 10"))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            shown.forEach { model ->
                key(model.key) {
                    ModelBar(
                        model = model,
                        value = format(typical(model)),
                        slowValue = slow?.let { format(it(model)) },
                        part = (typical(model) / end).toFloat().coerceAtMost(1f),
                        slowPart = slow?.let { (it(model) / end).toFloat().coerceAtMost(1f) } ?: 0f,
                        color = color,
                        quiet = quiet,
                        open = open == model.key,
                        onToggle = { open = if (open == model.key) null else model.key }
                    ) {
                        Trend(model, trendTitle, step, color, point, format)
                    }
                }
            }
        }
        if (models.size > MODELS_SHOWN) {
            ExpressiveButton(
                onClick = { all = !all },
                text = if (all) "Show fewer" else "Show all ${models.size} models",
                style = ExpressiveButtonStyle.Text
            )
        }
    }
}

@Composable
private fun ModelBar(
    model: ModelSpeedItem,
    value: String,
    slowValue: String?,
    part: Float,
    slowPart: Float,
    color: Color,
    quiet: Color,
    open: Boolean,
    onToggle: () -> Unit,
    trend: @Composable () -> Unit
) {
    val haptics = rememberHapticFeedback()
    val name = remember(model.modelName) { ModelNameParser.parse(model.modelName).model }
    val length = remember { Animatable(0f) }
    LaunchedEffect(part) { length.animateTo(part, ExpressiveMotion.Spatial.dataReveal()) }
    val slowLength = remember { Animatable(0f) }
    LaunchedEffect(slowPart) { slowLength.animateTo(slowPart, ExpressiveMotion.Spatial.dataReveal()) }
    val turn by animateFloatAsState(if (open) 180f else 0f, ExpressiveMotion.Spatial.default(), label = "chevron")
    val track = MaterialTheme.colorScheme.surfaceContainerLow
    Column {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ExpressiveShapes.MenuSelection)
                .clickable(onClickLabel = if (open) "Hide speed over time" else "Show speed over time") {
                    haptics.perform(HapticPattern.CLICK)
                    onToggle()
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = "$name: $value" +
                        slowValue?.let { ", 1 in 10 replies takes longer than $it" }.orEmpty()
                    stateDescription = if (open) "Open" else "Closed"
                }
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.titleMedium)
                Icon(
                    Icons.Default.KeyboardArrowDown, null,
                    Modifier.size(ExpressiveSizes.Icon).graphicsLayer { rotationZ = turn },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = radius)
                if (slowPart > 0f) {
                    drawRoundRect(quiet, Offset.Zero, Size(maxOf(size.height, size.width * slowLength.value), size.height), radius)
                }
                drawRoundRect(color, Offset.Zero, Size(maxOf(size.height, size.width * length.value), size.height), radius)
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(ExpressiveMotion.Spatial.expand()) + fadeIn(ExpressiveMotion.Effects.reveal()),
            exit = shrinkVertically(ExpressiveMotion.Spatial.collapse()) + fadeOut(ExpressiveMotion.Effects.reveal())
        ) {
            Column(Modifier.padding(top = 4.dp, bottom = 12.dp)) {
                if (slowValue != null) {
                    Text(
                        "1 in 10 replies takes longer than $slowValue",
                        Modifier.clearAndSetSemantics {},
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                trend()
            }
        }
    }
}

@Composable
private fun Trend(
    model: ModelSpeedItem,
    title: String,
    step: TimeStep,
    color: Color,
    point: (SpeedPoint) -> Double?,
    format: (Double) -> String
) {
    val steps = remember(model) { model.trend.filter { point(it) != null } }
    if (steps.size < 2) {
        NotEnough("Not enough replies yet to show it over time")
        return
    }
    val points = remember(steps) {
        LinePoints(
            xs = FloatArray(steps.size) { steps[it].start.toEpochDay().toFloat() },
            ys = FloatArray(steps.size) { point(steps[it])!!.toFloat() },
            top = speedTop(steps.map { point(it)!! })
        )
    }
    var selected by remember(steps) { mutableStateOf<Int?>(null) }
    fun text(index: Int) = "${stepName(steps[index].start, step)}: ${format(point(steps[index])!!)}"
    val values = remember(steps) { steps.map { point(it)!! } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            selected?.let(::text) ?: "Typical per ${step.word}, from ${counted(model.replies, "reply", "replies")}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LineGraph(
            points = points,
            topLabel = format(points.top),
            color = color,
            description = "$title per ${step.word}, from ${format(values.min())} to ${format(values.max())}, " +
                "last ${format(values.last())}",
            selected = selected,
            onSelect = { selected = it },
            valueText = ::text,
            height = TREND_HEIGHT
        )
        EndLabels(stepName(steps.first().start, step), stepName(steps.last().start, step))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowLegend(entries: List<Pair<Color, String>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.clearAndSetSemantics {}) {
        entries.forEach { (color, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Dot(color)
                Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Dot(color: Color, size: Dp = 12.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareCard(data: InsightsData) {
    val replies = remember(data) { data.modelUsage.sumOf { it.count } }
    val images = if (data.imagesMade > 0) " ${counted(data.imagesMade, "image", "images")} made, not counted here." else ""
    GraphCard(
        title = "Models you use",
        caption = "${counted(replies, "reply", "replies")} from ${counted(data.modelUsage.size, "model", "models")}.$images"
    ) {
        if (replies == 0) {
            NotEnough()
            return@GraphCard
        }
        val scheme = MaterialTheme.colorScheme
        val colors = remember(scheme) {
            listOf(
                scheme.primary,
                scheme.tertiary,
                lerp(scheme.surfaceContainerHigh, scheme.primary, 0.5f),
                lerp(scheme.surfaceContainerHigh, scheme.tertiary, 0.5f),
                scheme.secondary,
                scheme.outlineVariant
            )
        }
        val rows = remember(data) {
            val usage = data.modelUsage
            val named = if (usage.size > SHARES_SHOWN + 1) usage.take(SHARES_SHOWN) else usage
            named.map { ModelNameParser.parse(it.modelName).model to it.count } +
                if (named.size < usage.size) {
                    listOf("${usage.size - named.size} other models" to usage.drop(named.size).sumOf { it.count })
                } else {
                    emptyList()
                }
        }
        val percents = remember(rows) { wholePercents(rows.map { it.second }) }
        val shares = remember(rows) {
            FloatArray(colors.size) { index -> (rows.getOrNull(index)?.second ?: 0) / replies.toFloat() }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(136.dp).clearAndSetSemantics {}, Alignment.Center) {
                ShareRing(shares, colors, Modifier.size(136.dp))
                Text("${percents.first()}%", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.widthIn(min = 150.dp).weight(1f), Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { index, (name, _) ->
                    Row(
                        Modifier.semantics(mergeDescendants = true) {},
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically
                    ) {
                        Dot(colors[index])
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (percents[index] == 0) "<1%" else "${percents[index]}%",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WhenCard(data: InsightsData) {
    var hour by remember(data) { mutableStateOf<Int?>(null) }
    var day by remember(data) { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val hourFormat = remember(context) {
        DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h a")
    }
    fun hourName(index: Int): String = LocalTime.of(index, 0).format(hourFormat)
    fun dayName(index: Int, style: TextStyle = TextStyle.FULL): String =
        DayOfWeek.of(index + 1).getDisplayName(style, Locale.getDefault())
    val topHour = remember(data) { data.byHour.indices.maxBy { data.byHour[it] } }
    val topDay = remember(data) { data.byWeekday.indices.maxBy { data.byWeekday[it] } }
    val narrow = LocalDensity.current.fontScale > 1.3f

    GraphCard(
        title = "When you chat",
        caption = hour?.let { "${hourName(it)}: ${messages(data.byHour[it])}" }
            ?: day?.let { "${dayName(it)}: ${messages(data.byWeekday[it])}" }
            ?: "Mostly around ${hourName(topHour)}, and on ${dayName(topDay)}"
    ) {
        BarGraph(
            counts = data.byHour,
            axis = remember(hourFormat, narrow) { List(24) { if (it % (if (narrow) 12 else 6) == 0) hourName(it) else null } },
            color = MaterialTheme.colorScheme.secondary,
            description = "Messages by hour of the day, most around ${hourName(topHour)} with ${data.byHour[topHour]}",
            selected = hour,
            onSelect = { hour = it; day = null },
            valueText = { "${hourName(it)}: ${messages(data.byHour[it])}" },
            height = 128.dp
        )
        BarGraph(
            counts = data.byWeekday,
            axis = remember(narrow) { List(7) { dayName(it, if (narrow) TextStyle.NARROW else TextStyle.SHORT) } },
            color = MaterialTheme.colorScheme.tertiary,
            description = "Messages by day of the week, most on ${dayName(topDay)} with ${data.byWeekday[topDay]}",
            selected = day,
            onSelect = { day = it; hour = null },
            valueText = { "${dayName(it)}: ${messages(data.byWeekday[it])}" },
            height = 112.dp
        )
    }
}

// ---------- Words ----------

private fun messages(count: Int): String = counted(count, "message", "messages")

private val TimeStep.word: String
    get() = when (this) {
        TimeStep.DAY -> "day"
        TimeStep.WEEK -> "week"
        TimeStep.MONTH -> "month"
    }

private fun stepName(start: LocalDate, step: TimeStep): String {
    val locale = Locale.getDefault()
    fun format(skeleton: String) =
        start.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
    return when (step) {
        TimeStep.DAY -> format("dMMM")
        TimeStep.WEEK -> "Week of ${format("dMMM")}"
        TimeStep.MONTH -> format("MMMyyyy")
    }
}
