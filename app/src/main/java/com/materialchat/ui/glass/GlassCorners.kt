// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Per-corner radii of a glass rounded rect, relative to layout direction like
 * [androidx.compose.foundation.shape.RoundedCornerShape]: start/end flip in
 * RTL. A radius past half the shape's shortest side clamps, so a large value
 * gives a stadium edge.
 */
@Immutable
data class GlassCorners(
    val topStart: Dp,
    val topEnd: Dp,
    val bottomEnd: Dp,
    val bottomStart: Dp,
) {
    constructor(all: Dp) : this(all, all, all, all)
}

/**
 * A round glass shape whose edge moves in and out, like Material's cookies, clover and flower.
 *
 * @param depth how deep the waves are, as a share of the radius.
 * @param angle degrees the shape is turned by.
 * @param amount 1 = this shape, 0 = the glass's rounded rect, in between = on the way.
 */
@Immutable
data class GlassWave(val lobes: Int, val depth: Float, val angle: Float = 0f, val amount: Float = 1f) {
    /**
     * How much bigger than its circle the shape is drawn, to be as wide or as high as the button. A
     * cookie with its lobes in the corners would otherwise look smaller than the round button next to it.
     */
    internal val fill: Float = run {
        var reach = 0f
        for (degrees in 0 until 360 step 3) {
            val at = Math.toRadians(degrees.toDouble())
            val edge = 1f - depth + depth * cos(lobes * (at - Math.toRadians(angle.toDouble()))).toFloat()
            reach = maxOf(reach, edge * abs(cos(at)).toFloat(), edge * abs(sin(at)).toFloat())
        }
        1f / reach
    }
}

/**
 * [GlassCorners] resolved to physical corners in px, in the order the shader
 * takes them: top-left, top-right, bottom-right, bottom-left.
 */
internal data class GlassCornerRadii(
    val topLeft: Float,
    val topRight: Float,
    val bottomRight: Float,
    val bottomLeft: Float,
) {
    operator fun times(scale: Float) =
        GlassCornerRadii(topLeft * scale, topRight * scale, bottomRight * scale, bottomLeft * scale)
}

internal fun GlassCorners.resolve(layoutDirection: LayoutDirection, toPx: (Dp) -> Float): GlassCornerRadii {
    val ltr = layoutDirection == LayoutDirection.Ltr
    return GlassCornerRadii(
        topLeft = toPx(if (ltr) topStart else topEnd),
        topRight = toPx(if (ltr) topEnd else topStart),
        bottomRight = toPx(if (ltr) bottomEnd else bottomStart),
        bottomLeft = toPx(if (ltr) bottomStart else bottomEnd),
    )
}
