package com.materialchat.ui.glass

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.geometry.Offset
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

/** @param scope where glass draws; null inside a list. @param page the page a menu opens over. */
private class GlassPage(val scope: GlassScope?, val view: View, val page: GlassScopeImpl?)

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

/**
 * The page a menu is over, for its glass to bend; null with glass off, and in a sheet or a dialog,
 * which hide the page. Call it where the menu opens, not in the menu.
 */
@Composable
internal fun glassPageBehind(): GlassScopeImpl? {
    val page = LocalGlassPage.current
    val view = LocalView.current
    return page?.page?.takeIf { page.view === view }
}

/**
 * Content that scrolls. Glass draws above the whole page, so a glass button in here would slide over
 * the header: it gets a [glassSheen] instead, or its own [InlineGlass].
 */
@Composable
fun NoGlass(content: @Composable () -> Unit) {
    val outer = LocalGlassPage.current
    val inside = remember(outer) { outer?.let { GlassPage(null, it.view, it.page) } }
    CompositionLocalProvider(LocalGlassPage provides inside, content = content)
}

/**
 * A small group of glass that scrolls with its list, like the buttons under a reply. It draws where
 * it is, on the plain page, so its pieces can melt into each other but bend nothing.
 */
@Composable
internal fun InlineGlass(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scope = remember { GlassScopeImpl(flat = true) }
    val on = LocalGlassControls.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val host = if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        modifier.then(GlassScopeElement(scope, GlassAppearance(), MaterialTheme.colorScheme.surfaceContainerLow))
    } else {
        modifier
    }
    val outer = LocalGlassPage.current
    val view = LocalView.current
    val inside = remember(outer, view, on) { if (on) GlassPage(scope, view, outer?.page) else outer }
    Box(host, propagateMinConstraints = true) {
        CompositionLocalProvider(LocalGlassPage provides inside, content = content)
    }
}

/** The page fades into its own colour below [from], and is all but gone from [until] on: what scrolls there goes out softly. */
internal fun DrawScope.fadeToPage(page: Color, from: Float, until: Float) = drawRect(
    brush = Brush.verticalGradient(
        0f to page.copy(alpha = 0f),
        0.35f to page.copy(alpha = 0.16f),
        0.7f to page.copy(alpha = 0.6f),
        1f to page.copy(alpha = 0.86f),
        startY = from,
        endY = until
    ),
    topLeft = Offset(0f, from),
    size = Size(size.width, size.height - from)
)

/** Decoration that never stops, stops with glass: each of its frames would draw all glass on the page again. */
@Composable
fun endlessDecorationAllowed(): Boolean = rememberParticleMotionGate().motionAllowed && !LocalGlassControls.current

/**
 * A page whose floating controls can be glass. Its other content is what the glass bends, and the
 * glass draws above that content. With the setting off it is a plain Box, and turning the setting on
 * or off keeps the page's state. [page] is the colour the glass sees where the content is empty.
 * [behind] is for a menu: its glass bends the content of that page ([glassPageBehind]).
 */
@Composable
internal fun GlassHost(
    modifier: Modifier = Modifier,
    page: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    behind: GlassScopeImpl? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val scope = remember { GlassScopeImpl() }
    val on = LocalGlassControls.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val host = if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        modifier
            .then(GlassScopeElement(scope, GlassAppearance(), page, behind))
            .pointerInput(scope) { closeMenuBesideFinger(scope) }
    } else {
        modifier
    }
    val view = LocalView.current
    val glassPage = remember(scope, view, on) { if (on) GlassPage(scope, view, scope) else null }
    Box(host) {
        CompositionLocalProvider(LocalGlassPage provides glassPage) { content() }
    }
}

/** Contrast a glyph needs on its glass, whatever is behind it. */
internal const val GLASS_ICON_CONTRAST = 3.0

/** Contrast text needs on its glass. */
internal const val GLASS_TEXT_CONTRAST = 4.5

/** The least tint of glass in a menu that has no page to blur, so what is behind it stays faint. */
internal const val GLASS_MENU_TINT = 0.92f

/** The least tint of a menu's glass over a page. It is full of small words, so it also blurs more. */
internal const val GLASS_FROSTED_TINT = 0.65f
internal val GlassMenuAppearance = GlassAppearance(blurRadius = 10.dp, shadowDrop = 5.dp, shadowReach = 18.dp, shadow = 1.3f).sizedFor(48.dp)

/** Glass for a whole menu in its own window, bending the page [behind] it. */
@Composable
internal fun Modifier.glassMenu(behind: GlassScopeImpl, cornerRadius: Dp, tint: Color): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val scope = remember { GlassScopeImpl() }
    val host = GlassScopeElement(scope, GlassMenuAppearance, MaterialTheme.colorScheme.surfaceContainerLow, behind)
    return with(scope) {
        this@glassMenu then host then Modifier.glass(cornerRadius, tint.copy(alpha = tint.alpha.coerceAtLeast(GLASS_FROSTED_TINT)))
    }
}

/** How much of the page's brightness is left behind glass. */
internal const val GLASS_SQUEEZE = 0.4f

/** How much stronger the page's colours get behind glass. */
internal const val GLASS_SATURATION = 1.4f

private fun luma(color: Color): Float = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue

/** A colour of the page as glass tinted with [container] shows it, before the tint: settle() in the shader. */
internal fun glassPage(seen: Color, container: Color): Color {
    val y = luma(seen)
    val level = luma(container).let { it + (y - it) * GLASS_SQUEEZE }
    fun channel(value: Float) = (level + (value - y) * GLASS_SATURATION).coerceIn(0f, 1f)
    return Color(channel(seen.red), channel(seen.green), channel(seen.blue))
}

/**
 * The design's tint is half [container]; text and icons keep [minContrast] over anything in [behind],
 * so some colours need a denser tint.
 */
internal fun glassTint(container: Color, content: Color, behind: List<Color>, minContrast: Double): Color {
    var alpha = GLASS_TINT_ALPHA
    while (alpha < 1f) {
        val tint = container.copy(alpha = alpha)
        if (behind.all { ThemeContrast.contrastRatio(content, tint.compositeOver(glassPage(it, container))) >= minContrast }) return tint
        alpha += 0.05f
    }
    return container
}

private const val GLASS_TINT_ALPHA = 0.5f

/** A picture in a chat can put any colour behind the glass. */
internal val GlassWorstColours = listOf(
    Color.White, Color.Black, Color.Red, Color.Green, Color.Blue, Color.Yellow, Color.Cyan, Color.Magenta
)

/** [glassTint] over anything this page can show. */
@Composable
internal fun rememberGlassTint(container: Color, content: Color, minContrast: Double = GLASS_ICON_CONTRAST): Color {
    val scheme = MaterialTheme.colorScheme
    return remember(container, content, minContrast, scheme.surface, scheme.onSurface) {
        glassTint(container, content, GlassWorstColours + scheme.surface + scheme.onSurface, minContrast)
    }
}

/**
 * A round glass button. It has no ripple: pressed, it squishes into a rounded square, grows a
 * little, like every glass piece ([PressShape]), and lights up under the finger. [cornerRadius] is the resting corner, so a state can
 * be a shape. With a [shape] it rests as that expressive shape instead, when the user picked those.
 * As piece [place] of [neighbours] it grows into their room, gives way when one of them is pressed, and
 * can come out of one of them ([glassLeaving]).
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
    neighbours: GlassNeighbours? = null,
    place: Int = 0,
    startCorner: Dp = cornerRadius,
    endCorner: Dp = cornerRadius,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val piece = neighbours?.pieces?.get(place)
    val ownPress = remember { Animatable(0f) }
    val press = piece?.press ?: ownPress
    PressSpring(interactionSource, press, spring(dampingRatio = 0.6f, stiffness = 800f), piece?.shove, GlassShove)
    // A keyboard's focus shows as the pressed shape: there is no other focus mark on glass.
    val squished = pressed || focused
    val start by animateDpAsState(
        targetValue = if (squished) PressShape.corner(size) else startCorner,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "glassButtonStartCorner"
    )
    val end by animateDpAsState(
        targetValue = if (squished) PressShape.corner(size) else endCorner,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "glassButtonEndCorner"
    )
    val tint by animateColorAsState(
        targetValue = rememberGlassTint(containerColor, contentColor, minContrast)
            .let { it.copy(alpha = it.alpha.coerceAtLeast(minTint)) },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "glassButtonTint"
    )
    val glyph by animateColorAsState(contentColor, ExpressiveMotion.Effects.color(), label = "glassButtonContent")
    val scale = PressShape.scale(press.value + (piece?.swell?.value ?: 0f))
    // A piece changes its size in the layout instead, where its neighbours can follow it.
    val glassScale = if (piece == null) scale else 1f
    val glow = rememberGlassGlow(interactionSource) { press.value }
    val wave = rememberGlassWave(
        shape = shape.takeIf { LocalControlShapeStyle.current == AppPreferences.ControlShapeStyle.EXPRESSIVE },
        startAngle = startAngle,
        flat = squished
    )
    // The glass scales its corners with its size; this lands on exactly the wanted corner.
    val startRadius = start.coerceAtLeast(0.dp) / glassScale
    val endRadius = end.coerceAtLeast(0.dp) / glassScale
    val surface = Modifier.glass(
        corners = GlassCorners(startRadius, endRadius, endRadius, startRadius),
        tint = tint,
        group = group ?: neighbours?.group,
        scale = glassScale,
        appearance = appearance,
        mergeRadius = if (piece == null) 0.dp else glassReachOut(piece.out.value),
        wave = wave,
        glow = glow
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = size, minHeight = size)
            .then(if (neighbours == null) surface else Modifier.glassPiece(neighbours, place, surface))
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
                if (piece != null) alpha = glassContentAlpha(piece.out.value)
            },
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides glyph) { content() }
    }
}

/** Light where the finger went down, as strong as the [press]. */
@Composable
internal fun rememberGlassGlow(interactionSource: InteractionSource, press: () -> Float): GlassGlow? {
    var at by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { if (it is PressInteraction.Press) at = it.pressPosition }
    }
    val strength = press().coerceIn(0f, 1f) * GLASS_GLOW
    return if (strength > 0.01f) GlassGlow(at, strength) else null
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
        val turn = animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
            label = "glassChipArrow"
        )
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = if (expanded) "Collapse" else "Expand",
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = turn.value }
        )
    }
}
