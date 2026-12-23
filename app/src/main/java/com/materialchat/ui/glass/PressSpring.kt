// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch

/**
 * How far a press has to get before a release is allowed to spring it back.
 * A quick tap still plays almost the whole press.
 */
internal const val PressReleaseThreshold = 0.75f

/**
 * Drives [press] toward 1 while pressed and back to 0 on release, and [shove]
 * (if given) after it on its own softer spring. Like M3's button group, a quick tap gets
 * most of the way out before springing back, so even a short press shows the
 * full bump.
 *
 * `press - shove` is how far the press is ahead of whatever it pushes around:
 * positive while pressing in, gone once held, negative on release. Components
 * use it to reach out (merge) only while a press is "leading".
 */
@Composable
internal fun PressSpring(
    interactionSource: MutableInteractionSource,
    press: Animatable<Float, *>,
    spatialSpec: AnimationSpec<Float>,
    shove: Animatable<Float, *>? = null,
    shoveSpec: AnimationSpec<Float> = spatialSpec,
) {
    LaunchedEffect(interactionSource, press) {
        interactionSource.interactions
            .scan(emptySet<PressInteraction.Press>()) { presses, interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses + interaction
                    is PressInteraction.Release -> presses - interaction.press
                    is PressInteraction.Cancel -> presses - interaction.press
                    else -> presses
                }
            }
            .map { it.isNotEmpty() }
            .distinctUntilChanged()
            .collectLatest { isPressed ->
                if (isPressed) {
                    // In the effect's scope, so a release doesn't cancel it:
                    // the release waits on its progress, then takes over.
                    launch { press.animateTo(1f, spatialSpec) }
                    if (shove != null) launch { shove.animateTo(1f, shoveSpec) }
                } else {
                    snapshotFlow { press.value }.first { it > PressReleaseThreshold }
                    if (shove != null) launch { shove.animateTo(0f, shoveSpec) }
                    press.animateTo(0f, spatialSpec)
                }
            }
    }
}
