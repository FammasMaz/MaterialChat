package com.materialchat.ui.screens.chat.components

import kotlin.math.roundToInt
import kotlin.math.pow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Decides which message bubbles get the expressive arrival animation.
 *
 * Only a message that has just been created should scale/fade in. Items that merely scroll
 * into view, the initial load of a conversation, and bulk swaps (sibling navigation, branch
 * loads) must compose at rest, otherwise every item recycled by the LazyColumn would "arrive"
 * again. The tracker therefore:
 *
 * - treats the first [sync] as the baseline (nothing animates), and any later sync that adds
 *   more than [BULK_LIMIT] ids as a bulk load (nothing animates);
 * - marks the one or two fresh ids of an ordinary send / stream start / regenerate as arriving;
 * - hands the arrival out exactly once per id, and only within [ARRIVAL_WINDOW_MS] of the sync
 *   so an item that was created off-screen does not animate when it is scrolled into view later.
 */
internal class MessageArrivalTracker(
    private val now: () -> Long = System::currentTimeMillis
) {
    private val known = HashSet<String>()
    private val arriving = HashMap<String, Long>()
    private var primed = false

    /** Called from composition whenever the list of messages changes. */
    fun sync(ids: List<String>) {
        val fresh = ids.filter { it !in known }
        known.addAll(fresh)
        if (!primed || fresh.size > BULK_LIMIT) {
            primed = true
            return
        }
        val stamp = now()
        fresh.forEach { arriving[it] = stamp }
    }

    /** True once, for a message created in the last [ARRIVAL_WINDOW_MS]. */
    fun shouldAnimate(id: String): Boolean {
        val stamp = arriving.remove(id) ?: return false
        return now() - stamp <= ARRIVAL_WINDOW_MS
    }

    companion object {
        const val BULK_LIMIT = 2
        const val ARRIVAL_WINDOW_MS = 1_500L
    }
}

/** Where the message box is, so that a message sent from it can start there. */
internal class MessageOrigin {
    var box: LayoutCoordinates? = null
    private var sent: Offset? = null

    /** Called when a message leaves the box. */
    fun send() {
        sent = box?.bottomStartInWindow()
    }

    /** The bottom left of the box a message was just sent from, once. */
    fun take(): Offset? = sent.also { sent = null }
}

private fun between(start: Float, end: Float, fraction: Float) = start + (end - start) * fraction

internal val LocalMessageOrigin = staticCompositionLocalOf<MessageOrigin?> { null }

private fun LayoutCoordinates.bottomStartInWindow(): Offset? =
    if (isAttached) localToWindow(Offset(0f, size.height.toFloat())) else null

/**
 * On its way from [from], the bottom left of the message box, to where the list has it by now.
 * Placed there, and not moved by a layer, which would first show it where it ends.
 */
internal fun Modifier.liftedFrom(from: Offset?, arrived: () -> Float): Modifier = if (from == null) this else layout { measurable, constraints ->
    val bubble = measurable.measure(constraints)
    layout(bubble.width, bubble.height) {
        val left = 1f - arrived()
        val here = if (left != 0f) coordinates?.bottomStartInWindow() else null
        val way = if (here == null) Offset.Zero else (from - here) * left
        bubble.place(way.x.roundToInt(), way.y.roundToInt())
    }
}

/**
 * A reply on its way in: at 0 a drop around the moving shape at its start, at 1 as big as the bubble.
 * The bubble clips itself to its own corners, so this may end square.
 */
internal class ReplyDropShape(private val open: Float) : Shape {
    /** The moving shape is 48 dp wide, 18 dp from the bubble's start. */
    fun middle(size: Size, layoutDirection: LayoutDirection, density: Density): Float {
        val fromStart = with(density) { 42.dp.toPx() }
        return if (layoutDirection == LayoutDirection.Ltr) fromStart else size.width - fromStart
    }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val open = open.coerceIn(0f, 1f)
        val radius = with(density) { 28.dp.toPx() }
        val middle = middle(size, layoutDirection, density)
        val whole = size.toRect()
        return Outline.Rounded(
            RoundRect(
                left = between((middle - radius).coerceAtLeast(0f), whole.left, open),
                top = between((whole.center.y - radius).coerceAtLeast(0f), whole.top, open),
                right = between((middle + radius).coerceAtMost(size.width), whole.right, open),
                bottom = between((whole.center.y + radius).coerceAtMost(size.height), whole.bottom, open),
                // Round for most of the way: the bubble's own corners take over at the end.
                cornerRadius = CornerRadius(radius * (1f - open.pow(6)))
            )
        )
    }
}

/** Scale a bubble starts from when it arrives. */
internal const val MESSAGE_ARRIVAL_SCALE = 0.96f

/** A reply's drop comes up a moment after the message it answers, and opens a moment after that. */
internal const val REPLY_DROP_DELAY_MS = 90L
internal const val REPLY_OPEN_DELAY_MS = 160L

/** One subtle settle of the container when its stream completes. */
internal const val STREAM_END_SETTLE_SCALE = 0.985f
