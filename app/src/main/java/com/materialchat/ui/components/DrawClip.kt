package com.materialchat.ui.components

import com.materialchat.ui.glass.glassSheen
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics

/**
 * Clips what is drawn to [shape] without clipping touches.
 *
 * `Modifier.clip` (and `Surface`) also hit-test against the shape. For any shape that is not a
 * rectangle or an equal-corner round rect, Compose does that by intersecting a 0.01px square
 * with the outline path, and more than ~8192px down a tall node that square rounds away to
 * nothing: every touch there misses, so nothing inside responds. Use this instead of `clip` on
 * containers that grow with a message and hold something to tap or scroll.
 */
internal fun Modifier.drawClip(shape: Shape): Modifier = drawWithCache {
    val path = Path().apply {
        addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache))
    }
    onDrawWithContent {
        clipPath(path) { this@onDrawWithContent.drawContent() }
    }
}

/**
 * A plain Material container (fill, shape, content colour, traversal group) for content that can
 * grow very tall, using [drawClip] so its lower part keeps receiving touches. Everything else
 * should stay on `Surface`.
 *
 * [contentModifier] sits inside the fill and the clip. A size animation belongs there, so the
 * corners follow the animated edge; in [modifier] it cuts them off square while the size changes.
 */
@Composable
internal fun TallSurface(
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    contentColor: Color = contentColorFor(color),
    contentModifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .then(if (border != null) Modifier.border(border, shape) else Modifier)
                .background(color, shape)
                .then(if (color.alpha > 0f) Modifier.glassSheen(shape) else Modifier)
                .drawClip(shape)
                .semantics { isTraversalGroup = true }
                .then(contentModifier),
            propagateMinConstraints = true
        ) {
            content()
        }
    }
}
