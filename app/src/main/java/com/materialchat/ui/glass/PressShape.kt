// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

/**
 * The press geometry every glass piece shares, taken from the split button:
 * it squishes into a small-cornered rect and scales up a little, uniformly.
 * Just the shape and size. The springs that drive them stay each
 * component's own (calm for the split button, expressive for the rest).
 *
 * - **Corners:** every corner of a pressed piece goes to [corner] for its
 *   height. Corners rounder than that tighten; tighter ones (the split
 *   button's inner corners, a connected button group's) round up to it, so
 *   the pressed piece is one even rounded rect.
 * - **Size:** the piece grows by [Scale], the same factor in width and
 *   height, so a wide piece gets wider than a narrow one but every piece of
 *   the same height gets equally taller. Neighbors give the room up along
 *   the layout axis only.
 */
internal object PressShape {
    /**
     * How much a fully pressed piece scales up. About the split button's
     * Medium label side (12dp on ~90dp).
     */
    const val Scale = 1.12f

    /** How far a side [length] long grows when fully pressed. */
    fun growth(length: Float): Float = length * (Scale - 1f)

    fun growth(length: Dp): Dp = length * (Scale - 1f)

    /** How much bigger a piece is at [press] (0 rest, 1 pressed; undershoot ignored). */
    fun scale(press: Float): Float = 1f + press.coerceAtLeast(0f) * (Scale - 1f)

    /**
     * The split button's pressed corner per size (XS 32dp → 8, S 40 → 12,
     * M 56 → 16, L 96 → 20, XL 136 → 24), with the toolbar pill's 64dp kept
     * at 16 and other heights in between.
     */
    private val Steps = listOf(
        32.dp to 8.dp,
        40.dp to 12.dp,
        56.dp to 16.dp,
        64.dp to 16.dp,
        96.dp to 20.dp,
        136.dp to 24.dp,
    )

    /** The corner a piece [height] tall presses into. */
    fun corner(height: Dp): Dp {
        if (height <= Steps.first().first) return Steps.first().second
        for (i in 1 until Steps.size) {
            val (h1, c1) = Steps[i]
            if (height <= h1) {
                val (h0, c0) = Steps[i - 1]
                return lerp(c0, c1, (height - h0) / (h1 - h0))
            }
        }
        return Steps.last().second
    }
}
