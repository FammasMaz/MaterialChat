// After GlassFabMenu of Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass),
// MIT licence: assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The menu's items are this high, and its button at least. */
private val PourSize = 48.dp
private val PourGap = 4.dp
private val PourGapToButton = 8.dp

/** How far an item halfway out reaches for the button and the item below it. */
private val PourMerge = 48.dp

/** Between one item setting off and the next. */
private const val POUR_STAGGER_MILLIS = 40L

/** One line of a [GlassPourMenu]. */
@Stable
internal class GlassPourItem(
    val containerColor: Color,
    val contentColor: Color,
    val onClick: () -> Unit,
    /** null: the item is not a choice that stays chosen. */
    val selected: Boolean? = null,
    val content: @Composable RowScope.() -> Unit
)

/** Whether a [GlassPourMenu] is open and how far each of its [count] items is out of the button. */
@Stable
internal class GlassPour(private val count: Int) {
    var open by mutableStateOf(false)

    /** The button and its items, one piece of glass, above the page's other glass. */
    val items = GlassNeighbours(count, vertical = true, gathered = true, inFront = true)
    val showing by derivedStateOf { open || items.pieces.any { it.out.value > 0f } }

    /** The button is one piece with its items while they are out; else it is one with the row it is in. */
    val buttonGroup: GlassGroup? get() = if (showing) items.group else null
    val buttonAppearance: GlassAppearance
        get() = if (showing) GlassMenuAppearance else GlassAppearance().sizedFor(PourSize)

    internal val bounds = Array(count) { Rect.Zero }
    internal val interactions = List(count) { MutableInteractionSource() }
    internal val choices = Array(count) { {} }
    internal var button: LayoutCoordinates? = null
    internal var topInset = 0

    /** False on a phone held sideways, where a long menu does not fit above its button. */
    fun fits(density: Density): Boolean {
        val place = button?.takeIf { it.isAttached } ?: return false
        val height = with(density) { (PourSize * count + PourGap * (count - 1) + PourGapToButton).toPx() }
        return place.positionInWindow().y - topInset >= height
    }

    internal fun itemAt(position: Offset): Int = bounds.indexOfFirst { it.contains(position) }

    /** Whether [position] on the page [root] is on an item or on the button. */
    internal fun takes(root: LayoutCoordinates?, position: Offset): Boolean {
        val button = button?.takeIf { it.isAttached } ?: return false
        if (root == null || !root.isAttached) return false
        val here = button.localPositionOf(root, position)
        return itemAt(here) >= 0 || button.size.toSize().toRect().contains(here)
    }
}

@Composable
internal fun rememberGlassPour(count: Int): GlassPour {
    val pour = remember(count) { GlassPour(count) }
    pour.topInset = WindowInsets.statusBars.getTop(LocalDensity.current)
    return pour
}

/** For the box around the button and its [GlassPourMenu]. */
internal fun Modifier.glassPourButton(pour: GlassPour): Modifier = onGloballyPositioned { pour.button = it }

/**
 * A menu that comes out of its button, which is right under it and in the same [GlassPour.items] group:
 * each item leaves as a drop that still hangs on to the button, pinches off, and unrolls into its line.
 * Closing, they go back in. A finger can slide over the items and picks the one it leaves.
 *
 * Put it in a box with the button. It takes no room of its own.
 *
 * @param items from top to bottom.
 * @param fromEnd true lines the items up with the end of the button, else with its start.
 */
@Composable
internal fun GlassScope.GlassPourMenu(
    pour: GlassPour,
    items: List<GlassPourItem>,
    fromEnd: Boolean,
    onTick: () -> Unit
) {
    LaunchedEffect(pour, pour.open) {
        val open = pour.open
        val pieces = pour.items.pieces
        pieces.forEachIndexed { index, piece ->
            // The one next to the button is the first out and the last in.
            val turn = if (open) pieces.lastIndex - index else index
            val waiting = abs(piece.out.value - (if (open) 0f else 1f)) < 0.05f
            launch {
                if (waiting) delay(turn * POUR_STAGGER_MILLIS)
                piece.out.animateTo(if (open) 1f else 0f, glassPourSpec(open))
            }
        }
    }
    if (!pour.showing) return
    BackHandler(enabled = pour.open) { pour.open = false }
    val scope = this as GlassScopeImpl
    if (pour.open) {
        DisposableEffect(scope, pour) {
            scope.menu = pour
            onDispose { if (scope.menu === pour) scope.menu = null }
        }
    }
    Layout(
        content = { items.forEachIndexed { index, item -> PourItem(pour, index, item, fromEnd, onTick) } }
    ) { measurables, _ ->
        val side = PourSize.roundToPx()
        val step = side + PourGap.roundToPx()
        val lines = measurables.mapIndexed { index, line ->
            val out = pour.items.pieces[index].out.value
            val whole = line.maxIntrinsicWidth(side).coerceAtLeast(side)
            line.measure(Constraints.fixed(between(side.toFloat(), whole.toFloat(), glassUnrolled(out)).roundToInt(), side))
        }
        val anchor = pour.button?.takeIf { it.isAttached }?.size?.width ?: side
        layout(anchor, 0) {
            lines.forEachIndexed { index, line ->
                val rest = -(PourGapToButton.roundToPx() + side + (lines.lastIndex - index) * step)
                val x = if (fromEnd) anchor - line.width else 0
                val y = (rest * pour.items.pieces[index].out.value.coerceAtLeast(0f)).roundToInt()
                line.placeRelative(x, y)
                val left = if (layoutDirection == LayoutDirection.Ltr) x else anchor - line.width - x
                pour.bounds[index] = Rect(left.toFloat(), y.toFloat(), (left + line.width).toFloat(), (y + line.height).toFloat())
            }
        }
    }
}

/** While a menu is open, a finger that comes down beside it only closes it. For the page's root. */
internal suspend fun PointerInputScope.closeMenuBesideFinger(scope: GlassScopeImpl) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val menu = scope.menu ?: return@awaitEachGesture
        if (menu.takes(scope.coordinates, down.position)) return@awaitEachGesture
        menu.open = false
        down.consume()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
private fun GlassScope.PourItem(pour: GlassPour, index: Int, item: GlassPourItem, fromEnd: Boolean, onTick: () -> Unit) {
    val piece = pour.items.pieces[index]
    val interactionSource = pour.interactions[index]
    val pressed by interactionSource.collectIsPressedAsState()
    PressSpring(interactionSource, piece.press, spring(dampingRatio = 0.6f, stiffness = 800f), piece.shove, GlassShove)
    val squish by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "glassPourSquish"
    )
    val out = piece.out.value
    val rest = lerp(PourSize / 2, if (item.selected == true) 16.dp else PourSize / 2, glassUnrolled(out))
    val tint = rememberGlassTint(item.containerColor, item.contentColor, GLASS_TEXT_CONTRAST)
    val ready = pour.open && glassContentAlpha(out) > 0f
    val isReady by rememberUpdatedState(ready)
    val current by rememberUpdatedState(item)
    val tick by rememberUpdatedState(onTick)
    DisposableEffect(pour, index) {
        pour.choices[index] = { if (isReady) current.onClick() }
        onDispose { pour.choices[index] = {} }
    }

    Box(
        modifier = Modifier
            .glassPiece(
                neighbours = pour.items,
                index = index,
                glass = Modifier.glass(
                    corners = GlassCorners(lerp(rest, PressShape.corner(PourSize), squish).coerceAtLeast(0.dp)),
                    tint = tint.copy(alpha = tint.alpha.coerceAtLeast(GLASS_FROSTED_TINT)),
                    group = pour.items.group,
                    scale = glassGrown(out),
                    appearance = GlassMenuAppearance,
                    mergeRadius = glassReachOut(out, PourMerge),
                    glow = rememberGlassGlow(interactionSource) { piece.press.value }
                )
            )
            .graphicsLayer { alpha = glassContentAlpha(piece.out.value) }
            .then(
                if (!ready) Modifier.clearAndSetSemantics { } else Modifier.semantics(mergeDescendants = true) {
                    role = if (item.selected == null) Role.Button else Role.RadioButton
                    item.selected?.let { selected = it }
                    onClick { current.onClick(); true }
                }
            )
            .pointerInput(pour, index) { sweep(pour, index, choose = { pour.choices[it]() }, tick = { tick() }) },
        contentAlignment = if (fromEnd) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        CompositionLocalProvider(
            LocalContentColor provides item.contentColor,
            LocalTextStyle provides MaterialTheme.typography.labelLarge
        ) {
            Row(
                modifier = Modifier
                    // As wide as it needs: a drop does not squash its words, they come with its width.
                    .wrapContentWidth(if (fromEnd) Alignment.End else Alignment.Start, unbounded = true)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                content = item.content
            )
        }
    }
}

/** A press that starts on item [start] and moves on to whichever item is under the finger. */
private suspend fun PointerInputScope.sweep(pour: GlassPour, start: Int, choose: (Int) -> Unit, tick: () -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        var active = start
        var press = PressInteraction.Press(down.position)
        pour.interactions[active].tryEmit(press)
        fun leave(choose: Boolean) {
            if (active < 0) return
            pour.interactions[active].tryEmit(
                if (choose) PressInteraction.Release(press) else PressInteraction.Cancel(press)
            )
        }
        var chosen = -1
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    chosen = active
                    change.consume()
                    break
                }
                change.consume()
                val position = pour.bounds[start].topLeft + change.position
                val hit = if (active >= 0 && pour.bounds[active].inflate(PourGap.toPx()).contains(position)) active else pour.itemAt(position)
                if (hit != active) {
                    leave(choose = false)
                    active = hit
                    if (hit >= 0) {
                        press = PressInteraction.Press(position - pour.bounds[hit].topLeft)
                        pour.interactions[hit].tryEmit(press)
                        tick()
                    }
                }
            }
        } finally {
            leave(choose = chosen >= 0)
        }
        if (chosen >= 0) choose(chosen)
    }
}
