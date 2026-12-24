// The way pieces trade room and leave each other is from Material Glass by Rikin Marfatia
// (https://github.com/Rahkeen/MaterialGlass), MIT licence: assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** How a neighbour gives way: later than the press, and past its size once the press ends. */
internal val GlassShove: AnimationSpec<Float> = spring(dampingRatio = 0.45f, stiffness = 180f)

/** The least and the most a pressed piece grows at each end. */
private val LeastGrowth = 4.dp
private val MostGrowth = 8.dp

internal fun between(start: Float, end: Float, fraction: Float) = start + (end - start) * fraction

/** Playful going out, calm coming in. */
internal fun glassPourSpec(out: Boolean): FiniteAnimationSpec<Float> = spring(
    dampingRatio = if (out) Spring.DampingRatioLowBouncy else Spring.DampingRatioNoBouncy,
    stiffness = 200f,
    visibilityThreshold = 0.0001f
)

/** How far a piece on its way reaches for the one it leaves: 0 at both ends, all of it halfway. */
internal fun glassReachOut(out: Float, most: Dp = 36.dp): Dp = most * (4f * out * (1f - out)).coerceIn(0f, 1f)

/** The size of a piece on its way: it is at full size before it lets go. */
internal fun glassGrown(out: Float): Float = 1f - ((1f - out - 0.35f) / 0.65f).coerceIn(0f, 1f)

/** A piece travels as a drop and unrolls into its width once it has let go. */
internal fun glassUnrolled(out: Float): Float = ((out - 0.6f) / 0.4f).coerceIn(0f, 1f)

/** What is on a piece shows at the end of its way only. */
internal fun glassContentAlpha(out: Float): Float = (1f - (1f - out) / 0.3f).coerceIn(0f, 1f)

/**
 * Glass buttons next to each other that share their room: a pressed one grows into its neighbours, and
 * they give way a moment later. What is around them does not move.
 *
 * @param gathered true when the pieces are still inside each other: see [Piece.out].
 */
@Stable
internal class GlassNeighbours(
    count: Int,
    val vertical: Boolean = false,
    gathered: Boolean = false,
    inFront: Boolean = false
) {
    /** One surface for all of them. They melt together only while one leaves another. */
    val group = GlassGroup(mergeRadius = 0.dp, inFront = inFront)

    @Stable
    class Piece(gathered: Boolean) {
        val press = Animatable(0f)
        val shove = Animatable(0f)

        /** The piece growing by itself, to be noticed. */
        val swell = Animatable(0f)

        /** 0 = still in the piece it comes out of, 1 = in its own place. */
        val out = Animatable(if (gathered) 0f else 1f)

        // From one measure to the next step of the same measure.
        internal var given = Constraints()
        internal var size = IntSize.Zero
        internal var start = 0
        internal var top = 0
    }

    val pieces = List(count) { Piece(gathered) }

    private fun Density.growth(piece: Piece): Float {
        val length = (if (vertical) piece.size.height else piece.size.width).toFloat()
        return (PressShape.growth(length) / 2f).coerceIn(LeastGrowth.toPx(), MostGrowth.toPx())
    }

    /** How far one end of piece [index] moves out, or in when that neighbour is pressed. */
    internal fun Density.reach(index: Int, end: Boolean): Float {
        val piece = pieces[index]
        val other = pieces.getOrNull(if (end) index + 1 else index - 1)
        // A neighbour's shove dips below 0 when it is let go: it comes back a little too far.
        val given = if (other == null) 0f else (other.shove.value + other.swell.value) * growth(other)
        return (piece.press.value.coerceAtLeast(0f) + piece.swell.value) * growth(piece) - given
    }
}

/**
 * Draws [glass] for piece [index], bigger or smaller than its place in the layout as it and its
 * [neighbours] are pressed.
 *
 * @param contentStays true for text, which must not move or wrap again; else it stays in the middle.
 * @param stretch px the piece is longer at one end on top of that.
 */
internal fun Modifier.glassPiece(
    neighbours: GlassNeighbours,
    index: Int,
    glass: Modifier,
    contentStays: Boolean = false,
    stretch: Density.(end: Boolean) -> Float = { 0f }
): Modifier {
    val piece = neighbours.pieces[index]
    return this
        .layout { measurable, constraints ->
            piece.given = constraints
            val grown = measurable.measure(Constraints())
            layout(piece.size.width, piece.size.height) { grown.placeRelative(-piece.start, -piece.top) }
        }
        .then(glass)
        .layout { measurable, _ ->
            val content = measurable.measure(piece.given)
            piece.size = IntSize(content.width, content.height)
            val before = with(neighbours) { reach(index, end = false) } + stretch(false)
            val after = with(neighbours) { reach(index, end = true) } + stretch(true)
            val across = (piece.press.value.coerceAtLeast(0f) + piece.swell.value) * LeastGrowth.toPx()
            piece.start = (if (neighbours.vertical) across else before).roundToInt()
            piece.top = (if (neighbours.vertical) before else across).roundToInt()
            val end = (if (neighbours.vertical) across else after).roundToInt()
            val bottom = (if (neighbours.vertical) after else across).roundToInt()
            val width = (content.width + piece.start + end).coerceAtLeast(0)
            val height = (content.height + piece.top + bottom).coerceAtLeast(0)
            layout(width, height) {
                content.placeRelative(
                    if (contentStays) piece.start else (width - content.width) / 2,
                    if (contentStays) piece.top else (height - content.height) / 2
                )
            }
        }
}

/** A glass [piece] on its way out of another one, which is [from] towards the end of its place (negative: the start). */
internal fun Modifier.glassLeaving(piece: GlassNeighbours.Piece, from: Dp): Modifier = this
    .offset { IntOffset((from.toPx() * (1f - piece.out.value)).roundToInt(), 0) }
    .glassShrink(aboutEachCenter = true) { glassGrown(piece.out.value) }
