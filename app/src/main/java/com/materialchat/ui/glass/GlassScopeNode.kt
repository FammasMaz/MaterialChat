// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.ui.graphics.nativeCanvas
import android.graphics.Paint
import androidx.compose.ui.graphics.luminance
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor

/**
 * One glass shape as the shader sees it: a rounded rect in scope pixels, with
 * its corners resolved to physical (left/right) corners.
 * `tint`'s alpha is the tint's strength (0 = clear glass), its rgb the color
 * mixed into the refracted backdrop.
 */
internal data class GlassBounds(
    val center: Offset,
    val halfSize: Size,
    val cornerRadii: GlassCornerRadii,
    val tint: Color = Color.Transparent,
    val mergeRadius: Float = 0f,
    val wave: GlassWave? = null,
    val glow: GlassGlow? = null,
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal data class GlassScopeElement(
    val scope: GlassScopeImpl,
    val appearance: GlassAppearance,
    /** The colour behind the scope's content. */
    val page: Color,
    /** The page under this menu, whose content its glass bends. */
    val under: GlassScopeImpl? = null,
) : ModifierNodeElement<GlassScopeNode>() {
    override fun create() = GlassScopeNode(scope, appearance, page, under)

    override fun update(node: GlassScopeNode) = node.update(scope, appearance, page, under)
}

/**
 * The [GlassScope]'s root. Draws, in order:
 * 1. the scope's content, captured as the backdrop (glass elements draw
 *    nothing in place, so they aren't in it);
 * 2. per batch (a [GlassGroup], or a lone element): the batch's glass, then
 *    each member's content layer on top.
 *
 * In a menu, the backdrop is the content of the page under it. In a list ([GlassScopeImpl.flat]) there
 * is no backdrop: the glass draws first and the content, in place, on top.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class GlassScopeNode(
    private var scope: GlassScopeImpl,
    private var appearance: GlassAppearance,
    private var page: Color,
    private var under: GlassScopeImpl?,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var backdrop: GlassBackdrop? = null
    private val renderers = mutableMapOf<Any, GlassBatchRenderer>()

    override fun onAttach() {
        scope.root = this
        under?.watch(true)
    }

    override fun onDetach() {
        under?.watch(false)
        if (scope.root === this) {
            scope.root = null
            scope.coordinates = null
        }
        releaseSurfaces()
    }

    private fun releaseSurfaces() {
        renderers.values.forEach { it.release() }
        renderers.clear()
        if (backdrop != null) scope.captured = null
        backdrop?.release()
        backdrop = null
    }

    fun update(scope: GlassScopeImpl, appearance: GlassAppearance, page: Color, under: GlassScopeImpl?) {
        if (under !== this.under) {
            this.under?.watch(false)
            under?.watch(true)
            this.under = under
        }
        if (scope !== this.scope) {
            if (this.scope.root === this) this.scope.root = null
            this.scope = scope
            scope.root = this
        }
        this.appearance = appearance
        this.page = page
        invalidateDraw()
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        scope.coordinates = coordinates
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        // A menu's window gets its place after its first layout.
        if (under != null) invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val root = scope.coordinates?.takeIf { it.isAttached }
        val batches = if (root == null) emptyList() else batchElements(root)
        if (scope.flat) {
            for (batch in batches) drawFlatGlass(batch.shapes(this), batch.members.first().node.appearance ?: appearance, page.luminance() < 0.5f)
            drawContent()
            return
        }
        // No glass on screen (the bottom bar inside a chat): draw straight through, without a capture.
        if (batches.isEmpty() && !scope.isWatched) {
            drawContent()
            releaseSurfaces()
            return
        }
        val under = under
        val behind: DrawScope.() -> Unit
        if (under == null) {
            val backdrop = backdrop
                ?: GlassBackdrop(currentValueOf(LocalGraphicsContext)).also {
                    backdrop = it
                    scope.captured = it.contentLayer
                }
            with(backdrop) { drawScopeContent() }
            behind = { drawLayer(backdrop.contentLayer) }
        } else {
            drawContent()
            val content = under.captured
            val from = under.coordinates?.takeIf { it.isAttached }
            val offset = if (from == null || root == null) null else from.positionOnScreen() - root.positionOnScreen()
            behind = {
                if (content != null && !content.isReleased && offset != null) {
                    translate(offset.x, offset.y) { drawLayer(content) }
                }
            }
        }

        val scopeBounds = IntRect(0, 0, ceil(size.width).toInt(), ceil(size.height).toInt())

        for (batch in batches) {
            val renderer = renderers.getOrPut(batch.key) { GlassBatchRenderer(GlassSurface(currentValueOf(LocalGraphicsContext))) }
            // A group's members share one shader, so its first member's
            // appearance stands for the whole batch.
            val batchAppearance = batch.members.first().node.appearance ?: appearance
            with(renderer) { draw(batch.shapes(this@draw), batchAppearance, page, scopeBounds.takeIf { under == null }, behind) }
            for (member in batch.members) {
                val content = member.node.contentLayer ?: continue
                // The content shrinks and fades with any [glassShrink] above it.
                content.alpha = member.shrink.coerceIn(0f, 1f)
                translate(member.topLeft.x, member.topLeft.y) {
                    scale(member.shrink, pivot = Offset.Zero) { drawLayer(content) }
                }
            }
        }

        // Release renderers for groups (or lone elements) that went away.
        val live = batches.mapTo(HashSet()) { it.key }
        renderers.entries.removeAll { (key, renderer) ->
            (key !in live).also { stale -> if (stale) renderer.release() }
        }
    }

    /**
     * Splits the scope's elements into batches in registration order: each
     * group is one batch of up to [MAX_GLASS_SHAPES] members (overflow draws
     * alone), and each ungrouped element is a batch of its own.
     */
    private fun DrawScope.batchElements(root: LayoutCoordinates): List<GlassBatch> {
        val grouped = LinkedHashMap<Any, MutableList<GlassMember>>()
        for (node in scope.elements) {
            val member = node.memberIn(root, this) ?: continue
            grouped.getOrPut(node.group ?: node) { mutableListOf() } += member
        }
        return buildList {
            for ((key, members) in grouped) {
                val mergeRadius = (key as? GlassGroup)?.mergeRadius ?: 0.dp
                add(GlassBatch(key, mergeRadius, members.take(MAX_GLASS_SHAPES)))
                members.drop(MAX_GLASS_SHAPES).forEach { add(GlassBatch(it.node, 0.dp, listOf(it))) }
            }
            sortBy { (it.key as? GlassGroup)?.inFront == true }
        }
    }
}

private class GlassMember(
    val node: GlassElementNode,
    /** Where the content draws, after any [glassShrink]. */
    val topLeft: Offset,
    /** How much [glassShrink]s above the element scale its content. */
    val shrink: Float,
    val bounds: GlassBounds,
)

private class GlassBatch(
    val key: Any,
    val mergeRadius: Dp,
    val members: List<GlassMember>,
) {
    /** The members' shapes; the group's radius is every member's floor. */
    fun shapes(density: Density): List<GlassBounds> {
        val floor = with(density) { mergeRadius.toPx() }
        return members.map { it.bounds.copy(mergeRadius = maxOf(it.bounds.mergeRadius, floor)) }
    }
}

private fun GlassElementNode.memberIn(root: LayoutCoordinates, density: Density): GlassMember? {
    val coords = coordinates?.takeIf { it.isAttached } ?: return null
    val topLeft = root.localPositionOf(coords, Offset.Zero)
    val width = coords.size.width.toFloat()
    val height = coords.size.height.toFloat()
    val center = topLeft + Offset(width / 2f, height / 2f)
    val shrink = glassShrink(root, center)
    // Shrunk all the way away: skip the shader pass entirely.
    if (shrink.scale <= 0f) return null
    val glassScale = scale * shrink.scale
    val radii = corners.resolve(currentValueOf(LocalLayoutDirection)) { with(density) { it.toPx() } }
    return GlassMember(
        node = this,
        topLeft = shrink.apply(topLeft),
        shrink = shrink.scale,
        bounds = GlassBounds(
            center = shrink.apply(center),
            halfSize = Size(width / 2f * glassScale, height / 2f * glassScale),
            cornerRadii = radii * glassScale,
            tint = tint,
            mergeRadius = with(density) { mergeRadius.toPx() },
            wave = wave,
            glow = glow?.let { it.copy(at = shrink.apply(topLeft + it.at)) },
        ),
    )
}

/** The brightest of the glows: a shader draws one. */
internal fun List<GlassBounds>.glow(): GlassGlow? = mapNotNull { it.glow }.maxByOrNull { it.strength }?.takeIf { it.strength > 0f }

internal fun List<GlassBounds>.around(reach: Float): Rect = this
    .map { Rect(it.center - Offset(it.halfSize.width, it.halfSize.height), it.halfSize * 2f) }
    .reduce(Rect::union)
    .inflate(reach)

/**
 * One shader for every page: Android copies its values into each effect it makes, and compiling
 * one per button took longer than drawing the button.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object PageGlass {
    val shader = RuntimeShader(GlassShaderSource)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object GlassShadow {
    val shader = RuntimeShader(GlassShadowShaderSource)
    val paint = Paint().also { it.shader = shader }
}

/** The soft shadow of [shapes], under where their glass is drawn next. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DrawScope.drawGlassShadow(shapes: List<GlassBounds>, appearance: GlassAppearance, merge: Float, strength: Float) {
    val drop = appearance.shadowDrop.toPx()
    val reach = appearance.shadowReach.toPx()
    GlassShadow.shader.setFloatUniform("shadow", drop, reach, strength)
    GlassShadow.shader.setGlassOutlineUniforms(shapes.map { it.withoutLobes() }, Offset.Zero)
    val area = shapes.around(merge / 4f + reach).translate(0f, drop)
    drawContext.canvas.nativeCanvas.drawRect(area.left, area.top, area.right, area.bottom, GlassShadow.paint)
}

/** A cookie or a flower as a circle through the middle of its lobes: in a soft shadow they do not show. */
internal fun GlassBounds.withoutLobes(): GlassBounds {
    val wave = wave ?: return this
    val amount = wave.amount.coerceIn(0f, 1f)
    val radius = minOf(halfSize.width, halfSize.height) * wave.fill * (1f - wave.depth)
    fun toCircle(value: Float) = value + (radius - value) * amount
    return copy(
        halfSize = Size(toCircle(halfSize.width), toCircle(halfSize.height)),
        cornerRadii = GlassCornerRadii(
            toCircle(cornerRadii.topLeft), toCircle(cornerRadii.topRight),
            toCircle(cornerRadii.bottomRight), toCircle(cornerRadii.bottomLeft)
        ),
        wave = null
    )
}

/**
 * Draws one batch's glass onto a surface that only covers the batch's shapes, grown by
 * how far the shader can reach, instead of the whole scope.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class GlassBatchRenderer(private val surface: GlassSurface) {
    /** What [effect] was made for. When only the page behind the glass moved, the same one draws again. */
    private var madeFor: List<Any?>? = null
    private var effect: RenderEffect? = null

    fun DrawScope.draw(
        shapes: List<GlassBounds>,
        appearance: GlassAppearance,
        page: Color,
        scopeBounds: IntRect?,
        backdrop: DrawScope.() -> Unit
    ) {
        val blurRadiusPx = appearance.blurRadius.toPx()
        val thinnest = shapes.minOf { 2f * minOf(it.halfSize.width, it.halfSize.height) }
        val bend = appearance.strength.toPx() + appearance.aberration.toPx()
        val darkPage = page.luminance() < 0.5f
        // A menu's window ends at the menu: its shadow would be cut off there. Glass that shrinks away takes its shadow along.
        val shadow = if (scopeBounds == null) 0f else {
            glassShadow(appearance, darkPage) * (shapes.maxOf { 2f * minOf(it.halfSize.width, it.halfSize.height) } / 32.dp.toPx()).coerceIn(0f, 1f)
        }
        val merge = shapes.maxOf { it.mergeRadius }
        fun within(reach: Float) = shapes.around(reach).roundOut().let { if (scopeBounds != null) it.intersect(scopeBounds) else it }
        val bounds = within(glassSampleReach(bend, merge, blurRadiusPx, thinnest))
        // The blur looks further out than the glass is ever drawn. Each pixel less is a whole run of the shader less.
        val drawn = within(glassSampleReach(bend, merge, blurRadiusPx = 0f, thinnest))
        if (drawn.isEmpty) return
        if (shadow > 0f) drawGlassShadow(shapes, appearance, merge, shadow)

        val origin = Offset(bounds.left.toFloat(), bounds.top.toFloat())
        val key = listOf(shapes, appearance, origin, density, darkPage)
        val glass = effect?.takeIf { key == madeFor } ?: run {
            val shader = PageGlass.shader
            shader.setGlassAppearanceUniforms(this, appearance, darkPage)
            shader.setGlassGeometryUniforms(shapes, origin)
            shader.setGlassGlowUniform(shapes.glow(), origin)
            glassRenderEffect(shader, blurRadiusPx).also { effect = it; madeFor = key }
        }
        with(surface) { draw(bounds, drawn, page, glass, backdrop) }
    }

    fun release() = surface.release()
}

private fun Rect.union(other: Rect) = Rect(
    left = minOf(left, other.left),
    top = minOf(top, other.top),
    right = maxOf(right, other.right),
    bottom = maxOf(bottom, other.bottom),
)

private fun Rect.roundOut() = IntRect(
    left = floor(left).toInt(),
    top = floor(top).toInt(),
    right = ceil(right).toInt(),
    bottom = ceil(bottom).toInt(),
)
