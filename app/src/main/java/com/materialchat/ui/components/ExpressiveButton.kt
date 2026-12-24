package com.materialchat.ui.components

import com.materialchat.ui.glass.glassSheen
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback

/**
 * Material 3 Expressive Button with shape morph and spring-physics animations.
 *
 * This button morphs its corner radius and scale when pressed, providing
 * tactile feedback that follows Material 3 Expressive design principles.
 *
 * @param onClick The callback invoked when the button is clicked.
 * @param modifier The modifier to apply to this button.
 * @param enabled Whether the button is enabled.
 * @param text The button label text.
 * @param leadingIcon Optional leading icon.
 * @param trailingIcon Optional trailing icon.
 * @param style The visual style of the button.
 * @param contentColor Label/icon colour for [ExpressiveButtonStyle.Text] only (dialog actions
 * pass the theme-resolved `dialogActionColor()` / `dialogDestructiveColor()`); null keeps the
 * M3 default. Ignored by the filled styles, whose container decides their content colour
 * (use [colors] for those).
 * @param colors Optional container/content pair for [ExpressiveButtonStyle.Filled] and
 * [ExpressiveButtonStyle.FilledTonal] (W8 part 2). Null keeps the M3 defaults
 * (primary/onPrimary, secondaryContainer/onSecondaryContainer). [ExpressiveButtonColors.tertiary]
 * is the tertiary filled pair (the fusion Start button); a surface that resolves its own pair
 * (the assistant's contrast-resolved chip pair) passes it directly. The pair is the caller's
 * responsibility to keep readable: every role pair the helpers return is in the theme contrast
 * gate (`standardContrastPairs`), a hand-built pair is not. Ignored by Outlined and Text.
 * @param size Height, inset and glyph size as one preset ([ExpressiveButtonSize.Default]: the
 * 56dp / 28dp / 20dp labelled button every current site draws; [ExpressiveButtonSize.Chip]: the
 * 40dp chip class from `ExpressiveSizes.Chip`). A surface may build its own instance.
 * @param shape Optional fixed container shape. Null (the default) keeps the 28 -> 16dp round
 * press morph; a non-null shape is drawn as given (a chip capsule, a per-position connected
 * shape) and only the scale dip animates on press.
 */
@Composable
fun ExpressiveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    text: String,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    style: ExpressiveButtonStyle = ExpressiveButtonStyle.Filled,
    contentColor: Color? = null,
    colors: ExpressiveButtonColors? = null,
    size: ExpressiveButtonSize = ExpressiveButtonSize.Default,
    shape: Shape? = null
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Shared click handler with haptic feedback. Remembered so it stays stable
    // across recompositions driven by unrelated param changes (text/icon),
    // letting the underlying Button skip recomposition.
    val clickWithHaptics = remember(haptics, onClick) {
        { haptics.perform(HapticPattern.CLICK); onClick() }
    }

    // Animate scale on press with M3 Expressive SPATIAL spring (bouncy)
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "buttonScale"
    )

    // Animate corner radius on press with SPATIAL spring (shape morph effect).
    // M3 Expressive: round buttons become less rounded when pressed.
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 16.dp else 28.dp,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "cornerRadius"
    )

    val containerShape = shape ?: RoundedCornerShape(cornerRadius)
    val expressivePadding = remember(size) { PaddingValues(horizontal = size.inset, vertical = 0.dp) }

    val control = modifier.defaultMinSize(minHeight = size.minHeight).scale(scale)
        .touchTarget().glassSheen(containerShape, interactionSource)

    when (style) {
        ExpressiveButtonStyle.Filled -> {
            WithoutTouchTarget {
                Button(
                    onClick = clickWithHaptics,
                    modifier = control,
                    enabled = enabled,
                    shape = containerShape,
                    colors = if (colors != null) {
                        ButtonDefaults.buttonColors(containerColor = colors.container, contentColor = colors.content)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    interactionSource = interactionSource,
                    contentPadding = expressivePadding
                ) {
                    ButtonContent(
                        text = text,
                        leadingIcon = leadingIcon,
                        trailingIcon = trailingIcon,
                        iconSize = size.icon
                    )
                }
            }
        }

        ExpressiveButtonStyle.FilledTonal -> {
            WithoutTouchTarget {
                FilledTonalButton(
                    onClick = clickWithHaptics,
                    modifier = control,
                    enabled = enabled,
                    shape = containerShape,
                    colors = if (colors != null) {
                        ButtonDefaults.filledTonalButtonColors(containerColor = colors.container, contentColor = colors.content)
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    interactionSource = interactionSource,
                    contentPadding = expressivePadding
                ) {
                    ButtonContent(
                        text = text,
                        leadingIcon = leadingIcon,
                        trailingIcon = trailingIcon,
                        iconSize = size.icon
                    )
                }
            }
        }

        ExpressiveButtonStyle.Outlined -> {
            WithoutTouchTarget {
                OutlinedButton(
                    onClick = clickWithHaptics,
                    modifier = control,
                    enabled = enabled,
                    shape = containerShape,
                    interactionSource = interactionSource,
                    contentPadding = expressivePadding
                ) {
                    ButtonContent(
                        text = text,
                        leadingIcon = leadingIcon,
                        trailingIcon = trailingIcon,
                        iconSize = size.icon
                    )
                }
            }
        }

        ExpressiveButtonStyle.Text -> {
            TextButton(
                onClick = clickWithHaptics,
                modifier = modifier.defaultMinSize(minHeight = size.minHeight).scale(scale),
                enabled = enabled,
                shape = containerShape,
                colors = if (contentColor != null) {
                    ButtonDefaults.textButtonColors(contentColor = contentColor)
                } else {
                    ButtonDefaults.textButtonColors()
                },
                interactionSource = interactionSource,
                contentPadding = PaddingValues(horizontal = size.textInset, vertical = 0.dp)
            ) {
                ButtonContent(
                    text = text,
                    leadingIcon = leadingIcon,
                    trailingIcon = trailingIcon,
                    iconSize = size.icon
                )
            }
        }
    }
}

/**
 * A container/content pair for a filled [ExpressiveButton] (W8 part 2). Plain data so the JVM
 * contrast test can build one from any `ColorScheme`; the composable helpers read the theme.
 */
@Immutable
data class ExpressiveButtonColors(val container: Color, val content: Color) {
    companion object {
        /** The tertiary filled pair (`tertiary` / `onTertiary`) of [scheme]; in the theme contrast gate. */
        fun tertiary(scheme: ColorScheme): ExpressiveButtonColors =
            ExpressiveButtonColors(container = scheme.tertiary, content = scheme.onTertiary)

        /** The tertiary tonal pair (`tertiaryContainer` / `onTertiaryContainer`) of [scheme]; in the gate. */
        fun tertiaryTonal(scheme: ColorScheme): ExpressiveButtonColors =
            ExpressiveButtonColors(container = scheme.tertiaryContainer, content = scheme.onTertiaryContainer)

        /** [tertiary] of the current `MaterialTheme.colorScheme`. */
        @Composable
        fun tertiary(): ExpressiveButtonColors = tertiary(MaterialTheme.colorScheme)

        /** [tertiaryTonal] of the current `MaterialTheme.colorScheme`. */
        @Composable
        fun tertiaryTonal(): ExpressiveButtonColors = tertiaryTonal(MaterialTheme.colorScheme)
    }
}

/**
 * The size class of an [ExpressiveButton]: minimum height, horizontal inset of the filled /
 * tonal / outlined styles, the smaller inset of the text style, and the glyph size (W8 part 2).
 *
 * @property minHeight Minimum container height.
 * @property inset Horizontal content padding of the filled, tonal and outlined styles.
 * @property textInset Horizontal content padding of [ExpressiveButtonStyle.Text].
 * @property icon Size of the leading / trailing glyph.
 */
@Immutable
data class ExpressiveButtonSize(
    val minHeight: Dp,
    val inset: Dp,
    val textInset: Dp,
    val icon: Dp
) {
    companion object {
        /** The labelled button every current site draws: 56dp tall, 28dp inset (24 for text), 20dp glyph. */
        val Default = ExpressiveButtonSize(minHeight = 56.dp, inset = 28.dp, textInset = 24.dp, icon = ExpressiveSizes.Icon)

        /**
         * The chip class (`ExpressiveSizes.Chip`): 40dp tall, 14dp inset, 18dp glyph. Pair with
         * `shape = ExpressiveShapes.Chip` for a labelled action chip.
         */
        val Chip = ExpressiveButtonSize(
            minHeight = ExpressiveSizes.Chip.Height,
            inset = ExpressiveSizes.Chip.Inset,
            textInset = ExpressiveSizes.Chip.Inset,
            icon = ExpressiveSizes.Chip.Icon
        )
    }
}

/**
 * Internal button content composable.
 */
@Composable
private fun ButtonContent(
    text: String,
    leadingIcon: ImageVector?,
    trailingIcon: ImageVector?,
    iconSize: Dp = ExpressiveSizes.Icon
) {
    if (leadingIcon != null) {
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            modifier = Modifier.size(iconSize)
        )
        Spacer(modifier = Modifier.width(8.dp))
    }

    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )

    if (trailingIcon != null) {
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Button style variants for ExpressiveButton.
 */
enum class ExpressiveButtonStyle {
    Filled,
    FilledTonal,
    Outlined,
    Text
}

/**
 * An expressive icon button with shape morph animation.
 *
 * @param onClick The callback invoked when the button is clicked.
 * @param icon The icon to display.
 * @param contentDescription Accessibility description for the icon.
 * @param modifier The modifier to apply.
 * @param enabled Whether the button is enabled.
 * @param containerColor The background color of the button.
 * @param contentColor The color of the icon.
 * @param size The size of the button.
 */
@Composable
fun ExpressiveIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = ExpressiveSizes.Target
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val clickWithHaptics = remember(haptics, onClick) {
        { haptics.perform(HapticPattern.CLICK); onClick() }
    }

    // Animate scale on press with M3 Expressive SPATIAL spring
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.9f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "iconButtonScale"
    )

    // Animate corner radius on press with SPATIAL spring (squircle → softer circle)
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) size / 2.4f else size / 3f,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "iconButtonCornerRadius"
    )

    // Animate container color with M3 Expressive EFFECTS spring (no bounce!)
    val animatedContainerColor by animateColorAsState(
        targetValue = if (isPressed) {
            containerColor.copy(alpha = 0.85f)
        } else {
            containerColor
        },
        animationSpec = ExpressiveMotion.Press.Tint,
        label = "iconButtonContainerColor"
    )

    Surface(
        onClick = clickWithHaptics,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .glassSheen(RoundedCornerShape(cornerRadius), interactionSource),
        enabled = enabled,
        shape = RoundedCornerShape(cornerRadius),
        color = animatedContainerColor,
        contentColor = contentColor,
        interactionSource = interactionSource
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.semantics { role = Role.Button }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(ExpressiveSizes.IconLarge)
            )
        }
    }
}

/**
 * A small expressive action button typically used in message bubbles.
 *
 * @param onClick The callback invoked when the button is clicked.
 * @param icon The icon to display.
 * @param contentDescription Accessibility description for the icon.
 * @param modifier The modifier to apply.
 * @param enabled Whether the button is enabled.
 */
@Composable
fun ExpressiveActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val clickWithHaptics = remember(haptics, onClick) {
        { haptics.perform(HapticPattern.CLICK); onClick() }
    }

    // M3 Expressive SPATIAL spring for scale
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.85f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "actionButtonScale"
    )

    // M3 Expressive SPATIAL spring for shape morph.
    // Rounded action buttons become less rounded when pressed.
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 18.dp,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "actionButtonCornerRadius"
    )

    Surface(
        onClick = clickWithHaptics,
        modifier = modifier
            .size(ExpressiveSizes.Target) // M3 Expressive: 48dp minimum touch target
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .glassSheen(RoundedCornerShape(cornerRadius), interactionSource),
        enabled = enabled,
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        interactionSource = interactionSource
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.semantics { role = Role.Button }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(ExpressiveSizes.Icon)
            )
        }
    }
}

/**
 * An expressive floating action button with spring physics.
 *
 * @param onClick The callback invoked when the button is clicked.
 * @param icon The icon to display.
 * @param contentDescription Accessibility description for the icon.
 * @param modifier The modifier to apply.
 * @param expanded Whether to show the extended version with text.
 * @param text The text to display when expanded.
 */
@Composable
fun ExpressiveFab(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    text: String = ""
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val clickWithHaptics = remember(haptics, onClick) {
        { haptics.perform(HapticPattern.CLICK); onClick() }
    }

    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(
                horizontal = if (expanded) 20.dp else 16.dp,
                vertical = 16.dp
            ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (!expanded) contentDescription else null,
                modifier = Modifier.size(ExpressiveSizes.IconLarge)
            )

            if (expanded && text.isNotEmpty()) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = clickWithHaptics,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = modifier,
            size = 56.dp,
            cornerRadius = 16.dp,
            minContrast = GLASS_TEXT_CONTRAST
        ) { content() }
        return
    }

    // M3 Expressive SPATIAL spring for playful scale (FAB is a hero element)
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = ExpressiveMotion.Spatial.playful(),
        label = "fabScale"
    )

    // M3 Expressive SPATIAL spring for shape morph
    // FAB: 56dp container uses 16dp corners (normal) → 20dp corners (pressed - "squish" effect)
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 20.dp else 16.dp,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "fabCornerRadius"
    )

    // M3 Expressive EFFECTS spring for elevation (no bounce)
    val elevation by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 6.dp,
        animationSpec = ExpressiveMotion.Effects.elevation(),
        label = "fabElevation"
    )

    Surface(
        onClick = clickWithHaptics,
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = elevation,
        interactionSource = interactionSource
    ) { content() }
}

/**
 * An animated extended FAB that expands/collapses based on scroll state.
 * 
 * M3 Expressive behavior:
 * - Scroll DOWN: FAB collapses to icon-only (width shrinks with bounce, label fades)
 * - Scroll UP: FAB expands back with label (width grows with bouncy overshoot)
 * - At top of list: FAB always expanded
 *
 * @param expanded Whether the FAB should be in expanded state (controlled by scroll)
 * @param onClick The callback invoked when the button is clicked
 * @param icon The icon composable to display
 * @param text The text composable to display when expanded
 * @param modifier The modifier to apply
 * @param containerColor The background color of the FAB
 * @param contentColor The color of the icon and text
 */
@Composable
fun AnimatedExtendedFab(
    expanded: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val clickWithHaptics = remember(haptics, onClick) {
        { haptics.perform(HapticPattern.CLICK); onClick() }
    }

    // M3 Expressive SPATIAL spring for width (bouncy expand/collapse)
    val width by animateDpAsState(
        targetValue = if (expanded) 140.dp else 56.dp,
        animationSpec = ExpressiveMotion.Spatial.fabExpand(),
        label = "fabWidth"
    )

    // M3 Expressive EFFECTS spring for label alpha (smooth fade, no bounce)
    val labelAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = ExpressiveMotion.Effects.alpha(),
        label = "fabLabelAlpha"
    )

    // M3 Expressive SPATIAL spring for press scale (playful)
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = ExpressiveMotion.Spatial.playful(),
        label = "fabScale"
    )

    // M3 Expressive SPATIAL spring for corner radius morph
    // FAB: 56dp container uses 16dp corners (normal) → 12dp corners (pressed)
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 16.dp,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "fabCornerRadius"
    )

    // M3 Expressive EFFECTS spring for elevation (no bounce)
    val elevation by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 6.dp,
        animationSpec = ExpressiveMotion.Effects.elevation(),
        label = "fabElevation"
    )

    Surface(
        onClick = clickWithHaptics,
        modifier = modifier
            .width(width)
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = elevation,
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds() // Clip text cleanly as FAB shrinks
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            
            // Only render label content when visible - clip prevents text wrap
            if (labelAlpha > 0.01f) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .graphicsLayer { alpha = labelAlpha }
                        .clipToBounds() // Ensure text doesn't wrap/overflow
                ) {
                    text()
                }
            }
        }
    }
}
