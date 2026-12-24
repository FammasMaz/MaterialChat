package com.materialchat.ui.components

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import kotlin.math.roundToInt

/**
 * The room Material keeps around a control smaller than 48dp, so that it is easy to hit. Material
 * adds it inside the control's own modifier, where everything drawn by that modifier (a glass edge)
 * goes around the room and not around the control. With this before the edge, and the control in
 * [WithoutTouchTarget], the layout stays the same and the edge is where the control is.
 */
@Composable
internal fun Modifier.touchTarget(): Modifier {
    val least = LocalMinimumInteractiveComponentSize.current
    if (!least.isSpecified) return this
    return layout { measurable, constraints ->
        val control = measurable.measure(constraints)
        val width = maxOf(control.width, least.roundToPx())
        val height = maxOf(control.height, least.roundToPx())
        layout(width, height) {
            control.place(((width - control.width) / 2f).roundToInt(), ((height - control.height) / 2f).roundToInt())
        }
    }
}

/** For a control that has its room from [touchTarget]. */
@Composable
internal fun WithoutTouchTarget(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified, content = content)
