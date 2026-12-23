package com.materialchat.ui.components

import androidx.compose.ui.Alignment
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.glassSheen
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.GlassAppearance
import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Snackbar
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSpacing
import com.materialchat.ui.theme.ShapeMorphing

/**
 * M3 Expressive snackbar used by every `SnackbarHost` on the home and settings
 * screens. Keeps the M3 inverse-surface container for contrast over any content,
 * squares it off with the app's notice squircle ([ExpressiveShapes.Notice], 20dp), insets it
 * by [ExpressiveSpacing.Inset], and renders the action as a pill button
 * that morphs on press with a click haptic. The dismiss icon is shown only when the
 * visuals ask for it, exactly like the stock snackbar.
 *
 * @param snackbarData The data from the host.
 * @param modifier Modifier for the snackbar.
 */
@Composable
fun ExpressiveSnackbar(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticFeedback()
    val visuals = snackbarData.visuals
    val actionLabel = visuals.actionLabel

    val action: (@Composable () -> Unit)? = actionLabel?.let { label ->
        {
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            TextButton(
                onClick = {
                    haptics.perform(HapticPattern.CLICK)
                    snackbarData.performAction()
                },
                // Shared press physics (Press.Shape, 0.6/800): settles ~21% sooner than the
                // old shapeMorph default, matching every other pressable on home/settings.
                shape = ShapeMorphing.buttonShape(
                    isPressed = pressed,
                    defaultRadius = 20.dp,
                    pressedRadius = 12.dp,
                    animationSpec = ExpressiveMotion.Press.Shape
                ),
                interactionSource = interactionSource,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.inversePrimary
                )
            ) {
                Text(label)
            }
        }
    }

    val dismissAction: (@Composable () -> Unit)? = if (visuals.withDismissAction) {
        {
            IconButton(onClick = { snackbarData.dismiss() }) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.inverseOnSurface
                )
            }
        }
    } else {
        null
    }

    val glass = glassScope()
    if (glass != null) {
        val scheme = MaterialTheme.colorScheme
        // The host fades a notice in, which glass does not follow, so it grows into place instead.
        val shown = remember { Animatable(0.85f) }
        LaunchedEffect(Unit) { shown.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 500f)) }
        Row(
            modifier = modifier
                .padding(ExpressiveSpacing.Inset)
                .glassShrink { shown.value }
                .then(with(glass) {
                    Modifier.glass(
                        cornerRadius = 20.dp,
                        tint = rememberGlassTint(
                            scheme.inverseSurface,
                            if (action != null) scheme.inversePrimary else scheme.inverseOnSurface,
                            GLASS_TEXT_CONTRAST
                        ),
                        appearance = GlassAppearance(blurRadius = 8.dp).sizedFor(48.dp)
                    )
                })
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = if (action != null || dismissAction != null) 8.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.inverseOnSurface,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp)
            )
            action?.invoke()
            dismissAction?.invoke()
        }
        return
    }

    Snackbar(
        modifier = modifier.padding(ExpressiveSpacing.Inset).glassSheen(ExpressiveShapes.Notice),
        action = action,
        dismissAction = dismissAction,
        shape = ExpressiveShapes.Notice,
        containerColor = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        actionContentColor = MaterialTheme.colorScheme.inversePrimary,
        dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface
    ) {
        Text(visuals.message)
    }
}
