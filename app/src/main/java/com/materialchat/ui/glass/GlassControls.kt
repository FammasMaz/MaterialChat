package com.materialchat.ui.glass

import com.materialchat.ui.theme.particles.rememberParticleMotionGate
import androidx.compose.ui.platform.LocalView
import android.view.View
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.LocalGlassControls
import com.materialchat.ui.theme.ThemeContrast

/** Glass needs a runtime shader. */
val GlassSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

private class GlassPage(val scope: GlassScope, val view: View)

private val LocalGlassPage = compositionLocalOf<GlassPage?> { null }

/**
 * Where the floating controls of this page draw their glass; null when "Glass controls" is off. Also
 * null in a menu or a sheet: those are windows of their own, where the page's glass cannot draw.
 */
@Composable
fun glassScope(): GlassScope? {
    val page = LocalGlassPage.current
    val view = LocalView.current
    return page?.scope?.takeIf { page.view === view }
}

/** Content that scrolls. Glass draws above the whole page, so a glass button in here would slide over the header. */
@Composable
fun NoGlass(content: @Composable () -> Unit) = CompositionLocalProvider(LocalGlassPage provides null, content)

/** Decoration that never stops, stops with glass: each of its frames would draw all glass on the page again. */
@Composable
fun endlessDecorationAllowed(): Boolean = rememberParticleMotionGate().motionAllowed && !LocalGlassControls.current

/**
 * A page whose floating controls can be glass. Its other content is what the glass bends, and the
 * glass draws above that content. With the setting off it is a plain Box, and turning the setting on
 * or off keeps the page's state. [page] is the colour the glass sees where the content is empty.
 */
@Composable
fun GlassHost(
    modifier: Modifier = Modifier,
    page: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable BoxScope.() -> Unit
) {
    val scope = remember { GlassScopeImpl() }
    val on = LocalGlassControls.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val host = if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        modifier.then(GlassScopeElement(scope, GlassAppearance(), page))
    } else {
        modifier
    }
    val view = LocalView.current
    val glassPage = remember(scope, view, on) { if (on) GlassPage(scope, view) else null }
    Box(host) {
        CompositionLocalProvider(LocalGlassPage provides glassPage) { content() }
    }
}

/** Contrast a glyph needs on its glass, whatever is behind it. */
internal const val GLASS_ICON_CONTRAST = 3.0

/** Contrast text needs on its glass. */
internal const val GLASS_TEXT_CONTRAST = 4.5

/**
 * The design's tint is 75% [container]; text and icons keep [minContrast] over the lightest and the
 * darkest thing the page can put behind the glass, so some colours need a denser tint.
 */
internal fun glassTint(container: Color, content: Color, behind: List<Color>, minContrast: Double): Color {
    var alpha = GLASS_TINT_ALPHA
    while (alpha < 1f) {
        val tint = container.copy(alpha = alpha)
        if (behind.all { ThemeContrast.contrastRatio(content, tint.compositeOver(it)) >= minContrast }) return tint
        alpha += 0.05f
    }
    return container
}

private const val GLASS_TINT_ALPHA = 0.75f

/** [glassTint] over this theme's page and text colours. */
@Composable
internal fun rememberGlassTint(container: Color, content: Color, minContrast: Double = GLASS_ICON_CONTRAST): Color {
    val scheme = MaterialTheme.colorScheme
    return remember(container, content, minContrast, scheme.surface, scheme.onSurface) {
        glassTint(container, content, listOf(scheme.surface, scheme.onSurface), minContrast)
    }
}

/**
 * A round glass button. It has no ripple: pressed, it squishes into a rounded square and grows a
 * little, like every glass piece ([PressShape]). [cornerRadius] is the resting corner, so a state can
 * be a shape.
 */
@Composable
internal fun GlassScope.GlassButton(
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    cornerRadius: Dp = size / 2,
    group: GlassGroup? = null,
    appearance: GlassAppearance = GlassAppearance().sizedFor(size),
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    minContrast: Double = GLASS_ICON_CONTRAST,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val press = remember { Animatable(0f) }
    PressSpring(interactionSource, press, spring(dampingRatio = 0.8f, stiffness = 200f))
    val corner by animateDpAsState(
        // A keyboard's focus shows as the pressed shape: there is no other focus mark on glass.
        targetValue = if (pressed || focused) PressShape.corner(size) else cornerRadius,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "glassButtonCorner"
    )
    val tint by animateColorAsState(
        targetValue = rememberGlassTint(containerColor, contentColor, minContrast),
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "glassButtonTint"
    )
    val glyph by animateColorAsState(contentColor, ExpressiveMotion.Effects.color(), label = "glassButtonContent")
    val scale = PressShape.scale(press.value)

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = size, minHeight = size)
            .glass(
                // The glass scales its corners with its size; this lands on exactly the wanted corner.
                cornerRadius = corner.coerceAtLeast(0.dp) / scale,
                tint = tint,
                group = group,
                scale = scale,
                appearance = appearance
            )
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                // The app plays its own haptics, which the user can turn off.
                hapticFeedbackEnabled = false,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides glyph) { content() }
    }
}
