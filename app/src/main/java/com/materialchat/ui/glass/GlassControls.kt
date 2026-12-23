package com.materialchat.ui.glass

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapeToken
import com.materialchat.ui.theme.LocalControlShapeStyle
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
 * The least tint of glass in a menu. A menu is a window of its own: its glass cannot blur the page, so
 * with the usual tint the message behind it reads as sharply as the menu's own words.
 */
internal const val GLASS_MENU_TINT = 0.92f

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
 * be a shape. With a [shape] it rests as that expressive shape instead, when the user picked those.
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
    shape: ExpressiveShapeToken? = null,
    startAngle: Int = 0,
    minTint: Float = 0f,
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
        targetValue = rememberGlassTint(containerColor, contentColor, minContrast)
            .let { it.copy(alpha = it.alpha.coerceAtLeast(minTint)) },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "glassButtonTint"
    )
    val glyph by animateColorAsState(contentColor, ExpressiveMotion.Effects.color(), label = "glassButtonContent")
    val scale = PressShape.scale(press.value)
    val wave = rememberGlassWave(
        shape = shape.takeIf { LocalControlShapeStyle.current == AppPreferences.ControlShapeStyle.EXPRESSIVE },
        startAngle = startAngle,
        flat = pressed || focused
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = size, minHeight = size)
            .glass(
                // The glass scales its corners with its size; this lands on exactly the wanted corner.
                cornerRadius = corner.coerceAtLeast(0.dp) / scale,
                tint = tint,
                group = group,
                scale = scale,
                appearance = appearance,
                wave = wave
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

/** The waves of an expressive shape; it goes flat before it turns into another one, or while [flat]. */
@Composable
private fun rememberGlassWave(shape: ExpressiveShapeToken?, startAngle: Int, flat: Boolean): GlassWave? {
    var shown by remember { mutableStateOf(shape) }
    var angle by remember { mutableStateOf(startAngle) }
    val amount = remember { Animatable(if (shape == null || flat) 0f else 1f) }
    LaunchedEffect(shape, startAngle, flat) {
        val morph = spring<Float>(dampingRatio = 0.7f, stiffness = 800f)
        if (shown != shape || angle != startAngle) {
            amount.animateTo(0f, morph)
            shown = shape
            angle = startAngle
        }
        amount.animateTo(if (shape == null || flat) 0f else 1f, morph)
    }
    return shown?.glassWave(angle.toFloat(), amount.value)
}

/** The app's expressive shapes as waves around a circle. */
internal fun ExpressiveShapeToken.glassWave(angle: Float, amount: Float): GlassWave = when (this) {
    ExpressiveShapeToken.Cookie -> GlassWave(4, 0.08f, angle, amount)
    ExpressiveShapeToken.CookieSoft -> GlassWave(6, 0.05f, angle, amount)
    ExpressiveShapeToken.Clover -> GlassWave(4, 0.13f, angle, amount)
    ExpressiveShapeToken.Flower -> GlassWave(8, 0.06f, angle, amount)
    ExpressiveShapeToken.Puffy -> GlassWave(9, 0.045f, angle, amount)
    ExpressiveShapeToken.SoftBurst -> GlassWave(10, 0.06f, angle, amount)
}

/** A glass pill that opens a menu. Its corners tighten while the menu is open. */
@Composable
internal fun GlassScope.GlassMenuChip(
    text: String,
    expanded: Boolean,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) = GlassButton(
    onClick = onClick,
    onLongClick = onLongClick,
    enabled = enabled,
    containerColor = containerColor,
    contentColor = contentColor,
    size = 40.dp,
    cornerRadius = if (expanded) 12.dp else 20.dp,
    minContrast = GLASS_TEXT_CONTRAST,
    modifier = modifier.minimumInteractiveComponentSize()
) {
    Row(
        modifier = Modifier
            .animateContentSize(ExpressiveMotion.Spatial.contentSize())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (expanded) "Collapse" else "Expand",
            modifier = Modifier.size(18.dp)
        )
    }
}
