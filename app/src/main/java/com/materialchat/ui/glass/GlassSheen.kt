package com.materialchat.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.materialchat.ui.theme.LocalGlassControls
import com.materialchat.ui.theme.SquircleShape
import com.materialchat.ui.theme.TopSquircleShape
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The glass shader with nothing behind it: only its tint, its edge and its light. No layer, no blur. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object FlatGlass {
    val shader = RuntimeShader(GlassShaderSource).apply {
        setInputShader(
            "background",
            LinearGradient(0f, 0f, 1f, 0f, AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP)
        )
    }
    val paint = Paint().also { it.shader = shader }
}

/**
 * One rounded rect of glass with nothing behind it. It looks like [GlassShaderSource] does there, and
 * takes a fraction of its time: no loop over eight shapes, nothing to bend, and the slope of the edge
 * is worked out once instead of looked up around each pixel. A page of chats or bubbles is full of
 * these edges, and with the big shader they made scrolling almost twice as slow.
 */
internal val GlassEdgeShaderSource = """
    uniform float2 center;
    uniform float2 halfSize;
    // x = top-left, y = top-right, z = bottom-right, w = bottom-left.
    uniform float4 radii;
    uniform float4 tint;
    uniform float extrusion;
    uniform float bevelWidth;
    uniform float2 hairline;
    uniform float edgeWidth;
    uniform float3 glow;
    uniform float glowRadius;
    uniform float topLight;

    float heightAt(float d) {
        float t = 1.0 - clamp(d / bevelWidth, 0.0, 1.0);
        return extrusion * sqrt(1.0 - t * t);
    }

    half4 main(float2 point) {
        float2 p = point - center;
        float2 side = p.x > 0.0 ? radii.yz : radii.xw;
        float radius = clamp(p.y > 0.0 ? side.y : side.x, 0.0, min(halfSize.x, halfSize.y));
        float2 q = abs(p) - halfSize + radius;
        float corner = length(max(q, 0.0));
        float d = radius - corner - min(max(q.x, q.y), 0.0);
        if (d <= -1.0) return half4(0.0);

        float finger = 0.0;
        if (glow.z > 0.0) {
            float near = clamp(1.0 - length(point - glow.xy) / glowRadius, 0.0, 1.0);
            finger = glow.z * near * near;
        }
        float light = 0.0;
        float shade = 0.0;
        if (d < bevelWidth * $GLASS_EDGE_REACH) {
            float2 away = corner > 0.0 ? max(q, 0.0) / corner : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
            away *= float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
            float slope = (heightAt(d + 2.0) - heightAt(d - 2.0)) / 4.0;
            float3 n = normalize(float3(away * slope, 1.0));
            // The far side of the bevel is all but flat: fade out there, so the edge can be drawn thin.
            float fade = 1.0 - smoothstep(0.5, 1.0, d / (bevelWidth * $GLASS_EDGE_REACH));
            float axis = dot(away, float2(0.70710678));
            float rim = (1.0 - n.z) * (0.15 + 0.85 * axis * axis * axis * axis) * fade;
            float below = 0.5 + 0.5 * dot(away, float2(0.35, 0.94));
            shade = (1.0 - smoothstep(0.0, edgeWidth, d)) * mix(hairline.x, hairline.y, below) + 0.05 * fade * below;
            light = rim * (1.0 - smoothstep(0.0, edgeWidth, edgeWidth - d) * 0.6);
            light += topLight * (1.0 - below) * (1.0 - below)
                * smoothstep(edgeWidth * 0.6, edgeWidth * 1.2, d) * (1.0 - smoothstep(edgeWidth * 1.4, edgeWidth * 2.4, d));
        }
        float alpha = clamp(max(mix(tint.a, 1.0, shade), light), 0.0, 1.0);
        float3 lit = clamp(tint.rgb * tint.a * (1.0 - shade) + light, 0.0, alpha);
        return mix(half4(half3(lit), half(alpha)), half4(1.0), half(finger)) * half(smoothstep(-1.0, 1.0, d));
    }
""".trimIndent()

/** How much of the bevel shows on a glass edge; past it the glass is as good as flat. */
internal const val GLASS_EDGE_REACH = 0.65f

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object GlassEdge {
    val shader = RuntimeShader(GlassEdgeShaderSource)
    val paint = Paint().also { it.shader = shader }
}

/** Draws one rounded rect of glass on a plain page. [parts] limits it to the places that have something to draw. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DrawScope.drawGlassEdge(
    shape: GlassBounds,
    appearance: GlassAppearance,
    darkPage: Boolean,
    parts: List<Rect>? = null,
    strength: Float = 1f
) {
    with(GlassEdge.shader) {
        setGlassEdgeLight(darkPage, strength)
        setFloatUniform("topLight", GLASS_TOP_LIGHT * strength)
        setFloatUniform("center", shape.center.x, shape.center.y)
        setFloatUniform("halfSize", shape.halfSize.width, shape.halfSize.height)
        setFloatUniform("radii", shape.cornerRadii.run { floatArrayOf(topLeft, topRight, bottomRight, bottomLeft) })
        setFloatUniform("tint", shape.tint.red, shape.tint.green, shape.tint.blue, shape.tint.alpha)
        setFloatUniform("extrusion", appearance.extrusion.toPx())
        setFloatUniform("bevelWidth", appearance.bevelWidth.toPx())
        setFloatUniform("edgeWidth", GlassEdgeWidth.toPx())
        setFloatUniform("glowRadius", GlowRadius.toPx())
        setGlassGlowUniform(shape.glow, Offset.Zero)
    }
    val canvas = drawContext.canvas.nativeCanvas
    for (part in parts ?: listOf(listOf(shape).around(1f))) {
        canvas.drawRect(part.left, part.top, part.right, part.bottom, GlassEdge.paint)
    }
}

/** Draws [shapes] as glass on a plain page. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun DrawScope.drawFlatGlass(shapes: List<GlassBounds>, appearance: GlassAppearance, darkPage: Boolean) {
    // Only shapes that melt into each other, or have lobes, need the big shader.
    if (shapes.all { it.mergeRadius <= 0f && it.wave == null }) {
        for (shape in shapes) drawGlassEdge(shape, appearance, darkPage)
        return
    }
    val shader = FlatGlass.shader
    // No shadow: these lie in the page, they do not float over it.
    shader.setGlassAppearanceUniforms(this, appearance, darkPage, shadow = 0f)
    shader.setGlassGeometryUniforms(shapes, Offset.Zero)
    shader.setGlassGlowUniform(shapes.glow(), Offset.Zero)
    val all = shapes.around(shapes.maxOf { it.mergeRadius } + 2.dp.toPx())
    drawContext.canvas.nativeCanvas.drawRect(all.left, all.top, all.right, all.bottom, FlatGlass.paint)
}

/**
 * A glass edge, and light under the finger, on top of something that scrolls: a card, a row, a
 * bubble, a chip. Its own colour and text stay as they are. Real glass there would bend a plain page
 * into the same plain page, and dozens of it make scrolling stutter. Put it after a scale or a
 * fade in the chain, so it follows them. Does nothing with "Glass controls" off.
 *
 * @param interactionSource lights up where it is pressed.
 * @param height for a button lower than its 48dp touch target: the height of the part you see.
 */
@Composable
fun Modifier.glassSheen(
    shape: Shape,
    interactionSource: InteractionSource? = null,
    height: Dp = Dp.Unspecified
): Modifier =
    if (LocalGlassControls.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        this then GlassSheenElement(shape, interactionSource, height, MaterialTheme.colorScheme.surface.luminance() < 0.5f)
    } else {
        this
    }

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private data class GlassSheenElement(
    val shape: Shape,
    val interactionSource: InteractionSource?,
    val height: Dp,
    val darkPage: Boolean
) : ModifierNodeElement<GlassSheenNode>() {
    override fun create() = GlassSheenNode(shape, interactionSource, height, darkPage)

    override fun update(node: GlassSheenNode) = node.update(shape, interactionSource, height, darkPage)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class GlassSheenNode(
    private var shape: Shape,
    private var interactionSource: InteractionSource?,
    private var height: Dp,
    private var darkPage: Boolean
) : Modifier.Node(), DrawModifierNode {
    private val press = Animatable(0f)
    private var pressedAt = Offset.Zero
    private var watching: Job? = null

    override fun onAttach() = watch()

    override fun onDetach() {
        watching = null
    }

    fun update(shape: Shape, interactionSource: InteractionSource?, height: Dp, darkPage: Boolean) {
        this.shape = shape
        this.height = height
        this.darkPage = darkPage
        if (interactionSource !== this.interactionSource) {
            this.interactionSource = interactionSource
            watch()
        }
        invalidateDraw()
    }

    private fun watch() {
        watching?.cancel()
        val source = interactionSource ?: return
        watching = coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressedAt = interaction.pressPosition
                        launch { press.animateTo(1f, GlowSpring) }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> launch { press.animateTo(0f, GlowSpring) }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val seen = if (height.isSpecified && height < TouchTarget && size.height <= TouchTarget.toPx()) {
            Size(size.width, height.toPx())
        } else {
            size
        }
        val corners = glassCorners(shape, seen, layoutDirection, this) ?: return
        val appearance = GlassAppearance().sizedFor(seen.minDimension.toDp().coerceAtMost(SheenHeight))
        val light = press.value * GLASS_GLOW
        val glass = GlassBounds(
            center = Offset(size.width / 2f, size.height / 2f),
            halfSize = seen / 2f,
            cornerRadii = corners,
            tint = Color.Transparent,
            glow = if (light > 0.01f) GlassGlow(pressedAt, light) else null
        )
        // At rest only the edge has something to draw, and a long reply is mostly not edge.
        val parts = if (glass.glow != null || seen != size) null else edgeParts(size, corners, appearance.bevelWidth.toPx() * GLASS_EDGE_REACH + 1f)
        drawGlassEdge(glass, appearance, darkPage, parts, SheenStrength)
    }
}

/** A page full of rows and bubbles wears its edges more quietly than one floating button. */
private const val SheenStrength = 0.6f

/** Glass taller than this keeps the bevel of this height: a card is a sheet, not a pillow. */
private val SheenHeight = 56.dp
private val TouchTarget = 48.dp

/** How bright the light under a finger is. */
internal const val GLASS_GLOW = 0.3f

internal val GlowSpring = spring<Float>(dampingRatio = 1f, stiffness = 500f)

/** The four strips along the edges that hold all of a [bevel]; null when they would meet. */
internal fun edgeParts(size: Size, corners: GlassCornerRadii, bevel: Float): List<Rect>? {
    val radius = maxOf(corners.topLeft, corners.topRight, corners.bottomLeft, corners.bottomRight)
        .coerceAtMost(minOf(size.width, size.height) / 2f)
    // Around a corner the bevel reaches further in than along a side.
    val depth = if (radius > bevel) radius - (radius - bevel) / sqrt(2f) else bevel
    if (2f * depth >= size.height || 2f * depth >= size.width) return null
    return listOf(
        Rect(-1f, -1f, size.width + 1f, depth),
        Rect(-1f, size.height - depth, size.width + 1f, size.height + 1f),
        Rect(-1f, depth, depth, size.height - depth),
        Rect(size.width - depth, depth, size.width + 1f, size.height - depth)
    )
}

/** The corners of a shape the glass can follow; null for any other shape, and for a plain rectangle. */
internal fun glassCorners(shape: Shape, size: Size, direction: LayoutDirection, density: Density): GlassCornerRadii? {
    if (size.minDimension <= 0f) return null
    val radii = when (shape) {
        is SquircleShape -> shape.cornerRadii(size, direction, density)
        is TopSquircleShape -> shape.cornerRadii(size, density)
        else -> {
            val outline = shape.createOutline(size, direction, density) as? Outline.Rounded ?: return null
            with(outline.roundRect) {
                GlassCornerRadii(topLeftCornerRadius.x, topRightCornerRadius.x, bottomRightCornerRadius.x, bottomLeftCornerRadius.x)
            }
        }
    }
    return radii.takeIf { it.topLeft + it.topRight + it.bottomRight + it.bottomLeft > 0f }
}
