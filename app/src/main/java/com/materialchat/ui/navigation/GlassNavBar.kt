package com.materialchat.ui.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material.ripple.RippleAlpha
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.Stable
import androidx.compose.animation.core.AnimationSpec
import com.materialchat.ui.glass.glassPiece
import com.materialchat.ui.glass.GlassNeighbours
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.glass.GlassAppearance
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.GlassScope
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.theme.LocalNavigationHapticsEnabled
import kotlin.math.roundToInt

private fun between(start: Float, end: Float, fraction: Float) = start + (end - start) * fraction

private val BarHeight = 64.dp
private val FabSize = 56.dp
/** What the + button grows to while the bar is folded into it, like M3's floating toolbar. */
private val FabSizeAlone = 80.dp
/** M3's corner of a 56dp FAB. */
private val FabCorner = 16.dp
private val FabGap = 8.dp
/** Where M3 puts a lone FAB. */
private val FabEndMargin = 16.dp
/** How far the bar and the + button reach for each other halfway through folding; 0 at rest. */
private val TravelMerge = 60.dp

/** A tapped tab has no dark spot of its own: the pill comes to it. A keyboard's focus and a mouse still show. */
private val TabRipple = RippleConfiguration(
    rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.1f, hoveredAlpha = 0.08f, pressedAlpha = 0f)
)

/**
 * The chosen tab's pill. The end that leads the way is quick and the other one catches up, so the pill
 * stretches towards the new tab.
 */
@Stable
private class TabPill {
    var row: LayoutCoordinates? = null
    private val tabs = mutableStateMapOf<TopLevelTab, Rect>()

    /** Where the chosen tab is; the pill has its height. */
    var line by mutableStateOf(Rect.Zero)
        private set
    val start = Animatable(0f)
    val end = Animatable(0f)

    fun place(tab: TopLevelTab, at: LayoutCoordinates) {
        val row = row?.takeIf { it.isAttached } ?: return
        val bounds = row.localBoundingBoxOf(at, clipBounds = false)
        if (tabs[tab] != bounds) tabs[tab] = bounds
    }

    /** How much of [tab] is on the pill. */
    fun covers(tab: TopLevelTab): Float {
        val at = tabs[tab] ?: return 0f
        val shared = minOf(at.right, end.value) - maxOf(at.left, start.value)
        return if (at.width > 0f) (shared / at.width).coerceIn(0f, 1f) else 0f
    }

    suspend fun follow(chosen: () -> TopLevelTab?) = coroutineScope {
        var last: TopLevelTab? = null
        var forward = true
        snapshotFlow { chosen()?.let { tab -> tabs[tab]?.let { tab to it } } }
            .filterNotNull()
            .collect { (tab, at) ->
                line = at
                if (last == null) {
                    start.snapTo(at.left)
                    end.snapTo(at.right)
                } else {
                    // The tabs change their width on the way, so the direction is decided once.
                    if (tab != last) forward = at.center.x > (start.value + end.value) / 2f
                    launch { start.animateTo(at.left, if (forward) Behind else Ahead) }
                    launch { end.animateTo(at.right, if (forward) Ahead else Behind) }
                }
                last = tab
            }
    }

    private companion object {
        val Ahead: AnimationSpec<Float> = spring(dampingRatio = 0.7f, stiffness = 700f)
        val Behind: AnimationSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 300f)
    }
}

/**
 * [MaterialChatNavBar] made of glass. Bar and + button are two shapes of one surface: scrolling down
 * folds the bar into the button, which slides to the end corner, and scrolling up pours it out again.
 *
 * @param visible false shrinks the whole bar away (inside a chat).
 */
@Composable
internal fun GlassScope.GlassNavBar(
    visible: Boolean,
    currentRoute: String?,
    onTabSelected: (TopLevelTab) -> Unit,
    onNewChat: () -> Unit,
    onNewChatLongPress: () -> Unit,
    expanded: Boolean,
    modifier: Modifier = Modifier
) {
    val shown = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "glassNavBarShown"
    )
    val gone by remember { derivedStateOf { shown.value < 0.01f } }
    if (!visible && gone) return

    val haptics = rememberHapticFeedback()
    val hapticsEnabled = LocalNavigationHapticsEnabled.current
    val scheme = MaterialTheme.colorScheme
    val appearance = remember { GlassAppearance().sizedFor(FabSize) }
    // The bar and the + button. A pressed + pushes the bar's end in for a moment.
    val pieces = remember { GlassNeighbours(2) }
    val group = pieces.group
    // 1 = bar and button side by side, 0 = the bar is inside the button.
    val expansion = remember { Animatable(if (expanded) 1f else 0f) }
    LaunchedEffect(expanded) {
        expansion.animateTo(
            targetValue = if (expanded) 1f else 0f,
            // Playful going out, calm coming in.
            animationSpec = spring(
                dampingRatio = if (expanded) Spring.DampingRatioLowBouncy else Spring.DampingRatioNoBouncy,
                stiffness = 160f,
                visibilityThreshold = 0.0001f
            )
        )
    }
    LaunchedEffect(group) {
        snapshotFlow { expansion.value.coerceIn(0f, 1f) }
            .collect { e -> group.mergeRadius = TravelMerge * (4f * e * (1f - e)) }
    }
    val pill = remember { TabPill() }
    val chosen by rememberUpdatedState(TopLevelTab.entries.firstOrNull { it.route == currentRoute })
    LaunchedEffect(pill) { pill.follow { chosen } }
    // The bar's full width, for the button's place next to it while the bar is narrower.
    val fullBarWidth = remember { IntArray(1) }

    Layout(
        modifier = modifier.glassShrink { shown.value },
        content = {
            Row(
                modifier = Modifier
                    // Keeps its size for the first third of the way, then shrinks away inside the button.
                    .glassShrink(aboutEachCenter = true) {
                        1f - ((1f - expansion.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    }
                    .glassPiece(
                        neighbours = pieces,
                        index = 0,
                        glass = Modifier.glass(
                            cornerRadius = BarHeight / 2,
                            tint = rememberGlassTint(scheme.primaryContainer, scheme.onPrimaryContainer),
                            group = group,
                            appearance = appearance
                        )
                    )
                    .clip(CircleShape)
                    // The icons leave before the shapes touch.
                    .graphicsLayer { alpha = (1f - (1f - expansion.value) / 0.2f).coerceIn(0f, 1f) }
                    .then(if (expanded) Modifier else Modifier.clearAndSetSemantics { })
                    .layout { measurable, constraints ->
                        val bar = measurable.measure(constraints.copy(minWidth = 0))
                        fullBarWidth[0] = bar.width
                        val width = between(FabSizeAlone.toPx(), bar.width.toFloat(), expansion.value.coerceIn(0f, 1f)).roundToInt()
                        layout(width, bar.height) { bar.place((width - bar.width) / 2, 0) }
                    }
                    .height(BarHeight)
                    .padding(horizontal = 8.dp)
                    .onPlaced { pill.row = it }
                    .drawBehind {
                        val line = pill.line
                        val start = pill.start.value
                        drawRoundRect(
                            color = scheme.surfaceContainer,
                            topLeft = Offset(start, line.top),
                            size = Size((pill.end.value - start).coerceAtLeast(0f), line.height),
                            cornerRadius = CornerRadius(line.height / 2f)
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompositionLocalProvider(LocalRippleConfiguration provides TabRipple) {
                    TopLevelTab.entries.forEach { tab ->
                        ToolbarDestinationPill(
                            tab = tab,
                            selected = currentRoute == tab.route,
                            expanded = true,
                            onClick = { if (expanded && visible) onTabSelected(tab) },
                            modifier = Modifier.onGloballyPositioned { pill.place(tab, it) },
                            covered = pill.covers(tab)
                        )
                    }
                }
            }
            GlassButton(
                onClick = {
                    haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                    onNewChat()
                },
                onLongClickLabel = "Choose a persona",
                onLongClick = {
                    haptics.perform(HapticPattern.LONG_PRESS, hapticsEnabled)
                    onNewChatLongPress()
                },
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary,
                enabled = visible,
                size = FabSize,
                cornerRadius = FabCorner,
                neighbours = pieces,
                place = 1,
                appearance = appearance,
                modifier = Modifier.semantics { contentDescription = "New chat" }
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null)
            }
        }
    ) { measurables, constraints ->
        val gap = FabGap.roundToPx()
        val fabSize = FabSize.roundToPx()
        val bar = measurables[0].measure(
            Constraints(maxWidth = (constraints.maxWidth - gap - fabSize).coerceAtLeast(0))
        )
        val fold = 1f - expansion.value
        val fab = measurables[1].measure(
            // Pouring out bounces a little past its end; the button must not get too small to tap.
            between(FabSize.toPx(), FabSizeAlone.toPx(), fold).coerceAtLeast(48.dp.toPx()).roundToInt()
                .let { Constraints.fixed(it, it) }
        )
        // Its end edge travels, so it grows up and away from the corner.
        val beside = (constraints.maxWidth + fullBarWidth[0] + gap + fabSize) / 2f
        val corner = (constraints.maxWidth - FabEndMargin.roundToPx()).toFloat()
        val fabX = between(beside, corner, fold) - fab.width
        val barEnd = between(fabX - gap, fabX + fab.width, fold)
        val height = FabSizeAlone.roundToPx()
        layout(constraints.maxWidth, height) {
            bar.placeRelative((barEnd - bar.width).roundToInt(), (height - bar.height) / 2)
            // Last, so a folded bar never takes its touches.
            fab.placeRelative(fabX.roundToInt(), (height - fab.height) / 2)
        }
    }
}
