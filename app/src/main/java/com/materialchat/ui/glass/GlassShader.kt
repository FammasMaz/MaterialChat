// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * Upper bound on shapes merged into one surface (one [GlassGroup]). The
 * shader's uniform arrays are fixed-size; members beyond this draw on their
 * own.
 */
const val MAX_GLASS_SHAPES = 8

/**
 * Renders every registered glass shape in one pass: the shapes are merged into
 * a single smooth-union SDF (so neighbors blob together within `mergeRadius`),
 * extruded into a beveled height field, and the background is refracted through
 * that surface's normals with chromatic aberration, tinted per shape, and
 * finished with directional rim lighting.
 */
internal val GlassShaderSource = """
    uniform shader background;

    // Per-shape geometry (indices 0..count-1 are valid).
    uniform int count;
    uniform float2 centers[$MAX_GLASS_SHAPES];
    uniform float2 halfSizes[$MAX_GLASS_SHAPES];
    // Corner radii: x = top-left, y = top-right, z = bottom-right, w = bottom-left.
    uniform float4 cornerRadii[$MAX_GLASS_SHAPES];
    // rgb = tint color, a = tint strength (0 = clear glass).
    uniform float4 tints[$MAX_GLASS_SHAPES];
    // How far each shape reaches to blob with its neighbors (see sceneSDF).
    uniform float mergeRadii[$MAX_GLASS_SHAPES];
    // Round shapes with lobes (cookie, clover, flower): x = lobes, y = their depth as a share of
    // the radius, z = rotation, w = how much of it shows (0 = the rounded rect).
    uniform float4 waves[$MAX_GLASS_SHAPES];
    // How much bigger than its circle each of those shapes is drawn.
    uniform float fills[$MAX_GLASS_SHAPES];

    // Shared appearance.
    uniform float extrusion;
    uniform float bevelWidth;
    uniform float strength;
    uniform float aberration;
    uniform float lightAngle;
    uniform float fresnelPower;
    uniform float rimSharpness;
    uniform float rimStrength;
    uniform float rimFloor;
    // How much of the page's own brightness is left, and how much stronger its colours get.
    uniform float squeeze;
    uniform float saturation;
    // The thin dark line around the glass: how dark it is at the top and at the bottom.
    uniform float2 hairline;
    uniform float edgeWidth;
    // The light that gathers inside the lower edge.
    uniform float innerGlow;
    // Light under a finger: x, y, strength.
    uniform float3 glow;
    uniform float glowRadius;

    const int MAX_GLASS = $MAX_GLASS_SHAPES;
    const float eps = 2.0;

    // Shape data is read straight from the uniform arrays inside each loop.
    // Don't gather it into a local struct array: AGSL passes arrays by value,
    // and copying one into every call below made the shader ~8x slower on
    // the GPU.

    // positive inside, 0 at edge, negative outside. Each quadrant uses its own
    // corner's radius (y points down, so p.y > 0 is the bottom half).
    float sdRoundedRect(float2 p, float2 halfSize, float4 radii) {
        float2 side = p.x > 0.0 ? radii.yz : radii.xw;
        float cornerRadius = p.y > 0.0 ? side.y : side.x;
        cornerRadius = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));
        float2 q = abs(p) - halfSize + cornerRadius;
        return -(length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - cornerRadius);
    }

    // sdRoundedRect, or a circle whose edge moves in and out `wave.x` times.
    float sdShape(float2 p, float2 halfSize, float4 radii, float4 wave, float fill) {
        float rect = sdRoundedRect(p, halfSize, radii);
        if (wave.w <= 0.0) return rect;
        float radius = min(halfSize.x, halfSize.y) * fill;
        float angle = wave.x * (atan(p.y, p.x + 1e-4) - wave.z);
        float edge = radius * (1.0 - wave.y + wave.y * cos(angle));
        float r = length(p);
        // Divided by its steepness, so the bevel stays as wide on a lobe's side as on its tip.
        float slope = radius * wave.y * wave.x * sin(angle) / max(r, radius * 0.5);
        return mix(rect, (edge - r) / sqrt(1.0 + slope * slope), wave.w);
    }

    float smoothUnion(float a, float b, float k) {
        if (k <= 0.0) {
            return max(a, b);
        }
        float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
        return mix(b, a, h) + k * h * (1.0 - h);
    }

    // How much a point belongs to the shapes at distance a, and not to the one at b, across the seam k.
    float nearness(float a, float b, float k) {
        if (k <= 0.0) return a > b ? 1.0 : 0.0;
        return clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
    }

    // Merged distance field across every active shape. Each shape joins the
    // union with the larger of its own merge radius and that of the shape
    // nearest this point so far, i.e. the neighbor it's being joined to, so a
    // pair blobs within whichever of the two reaches further. One shape with
    // a big radius bridges to its neighbors while theirs stay crisp elsewhere.
    float sceneSDF(float2 point) {
        float d = -1.0e5;
        float nearestMerge = 0.0;
        for (int i = 0; i < MAX_GLASS; i++) {
            if (i >= count) break;
            float di = sdShape(point - centers[i], halfSizes[i], cornerRadii[i], waves[i], fills[i]);
            float k = max(mergeRadii[i], nearestMerge);
            float h = nearness(d, di, k);
            d = smoothUnion(d, di, k);
            nearestMerge = mix(mergeRadii[i], nearestMerge, h);
        }
        return d;
    }

    // sceneSDF, also blending each shape's tint into `tint` with the same
    // per-pair weight smoothUnion uses to blend distances, so the tint seam
    // tracks the geometric seam: pure per-shape tint away from other shapes,
    // smoothly mixed where they merge.
    // `lobed` is how much of the point's shape is a cookie or a flower.
    float sceneSDFTint(float2 point, out float4 tint, out float lobed) {
        float d = -1.0e5;
        float nearestMerge = 0.0;
        tint = float4(0.0);
        lobed = 0.0;
        for (int i = 0; i < MAX_GLASS; i++) {
            if (i >= count) break;
            float di = sdShape(point - centers[i], halfSizes[i], cornerRadii[i], waves[i], fills[i]);
            float k = max(mergeRadii[i], nearestMerge);
            float h = nearness(d, di, k);
            tint = mix(tints[i], tint, h);
            lobed = mix(waves[i].w, lobed, h);
            d = smoothUnion(d, di, k);
            // Handed over as smoothly as the tint, or the outline would jump where the nearest changes.
            nearestMerge = mix(mergeRadii[i], nearestMerge, h);
        }
        return d;
    }

    float heightAt(float d) {
        float t = 1.0 - clamp(d / bevelWidth, 0.0, 1.0);
        return extrusion * sqrt(1.0 - t * t);
    }

    // The bevel's height only depends on the distance, so two more looks at the shapes are enough.
    float3 sceneNormal(float2 point, float d) {
        float2 inward = float2(sceneSDF(point + float2(1.0, 0.0)), sceneSDF(point + float2(0.0, 1.0))) - d;
        float slope = (heightAt(d + eps) - heightAt(d - eps)) / (2.0 * eps);
        return normalize(float3(-inward * slope, 1.0));
    }


    // The page as the glass shows it: its brightness is pulled toward the tint's own, so whatever
    // scrolls behind, text on the glass stays readable, and its colours come through stronger. That
    // is what lets the tint be thin. Same maths as glassPage() in GlassControls.kt.
    half3 settle(half3 seen, half alpha, float4 tint) {
        if (tint.a <= 0.0) return seen;
        const half3 luma = half3(0.2126, 0.7152, 0.0722);
        half y = dot(seen, luma);
        half level = mix(dot(half3(tint.rgb), luma) * alpha, y, half(squeeze));
        return clamp(half3(level) + (seen - half3(y)) * half(saturation), half3(0.0), half3(alpha));
    }

    // White this strong lies over the glass: plain to see on dark glass, and light glass does not burn out.
    float glowAt(float2 point) {
        if (glow.z <= 0.0) return 0.0;
        float near = clamp(1.0 - length(point - glow.xy) / glowRadius, 0.0, 1.0);
        return glow.z * near * near;
    }

    half4 main(float2 point) {
        float4 tint;
        float lobed;
        float d = sceneSDFTint(point, tint, lobed);
        float aa = 1.0;
        float mask = smoothstep(-aa, aa, d);
        if (mask <= 0.0) {
            return half4(0.0);
        }

        // Past the bevel (and the normal's sampling step) the surface is
        // flat: no refraction, aberration or rim, so the background just
        // shows through tinted. That's most of a big button, and it skips
        // the SDF passes sceneNormal takes. Same output as below.
        if (d > bevelWidth + eps) {
            half4 seen = background.eval(point);
            half4 plain = mix(half4(settle(seen.rgb, seen.a, tint), seen.a), half4(half3(tint.rgb), 1.0), half(tint.a));
            return mix(plain, half4(1.0), half(glowAt(point)));
        }

        float3 n = sceneNormal(point, d);

        float3 viewDir = float3(0.0, 0.0, 1.0);
        float eta = 1.0 / 1.5;
        float3 refracted = refract(viewDir, n, eta);

        float2 offset = refracted.xy * strength;
        half4 middle = background.eval(point + offset);
        half3 refracted_color = middle.rgb;
        // Colours split in the corners only. Along a straight edge every letter would get a rainbow.
        float2 bend = refracted.xy;
        float split = clamp(4.0 * abs(bend.x * bend.y) / (dot(bend, bend) + 1e-6) - 0.6, 0.0, 1.0);
        if (split > 0.0) {
            float2 abOffset = bend * aberration * split;
            refracted_color.r = background.eval(point + offset + abOffset).r;
            refracted_color.b = background.eval(point + offset - abOffset).b;
        }

        half3 tinted_color = mix(settle(refracted_color, middle.a, tint), half3(tint.rgb), half(tint.a));

        // Angled, mirrored rim lighting.
        float fresnel = pow(1.0 - dot(n, viewDir), fresnelPower);
        float2 lightDir = float2(cos(lightAngle), sin(lightAngle));
        float2 rimDir = normalize(n.xy + float2(1e-5, 0.0)); // adding epsilon nudge to avoid NaN
        float axis = dot(rimDir, lightDir);
        float directional = pow(abs(axis), rimSharpness);
        float rim = fresnel * (rimFloor + (1.0 - rimFloor) * directional) * rimStrength;
        // One light, from above: a white line inside the top edge, a dark one around the bottom,
        // and the light that a lens gathers inside its far edge.
        float away = 0.5 + 0.5 * dot(rimDir, float2(0.35, 0.94));
        float hair = 1.0 - smoothstep(0.0, edgeWidth, d);
        float shade = hair * mix(hairline.x, hairline.y, away) + 0.05 * (1.0 - smoothstep(0.0, bevelWidth, d)) * away;
        float light = rim * (1.0 - smoothstep(0.0, edgeWidth, edgeWidth - d) * 0.6);
        light += $GLASS_TOP_LIGHT * (1.0 - away) * (1.0 - away)
            * smoothstep(edgeWidth * 0.6, edgeWidth * 1.2, d) * (1.0 - smoothstep(edgeWidth * 1.4, edgeWidth * 2.4, d));
        // On a flower each lobe would send out a ray of it.
        light += innerGlow * (1.0 - 0.6 * lobed) * away * away
            * smoothstep(edgeWidth, edgeWidth * 2.5, d) * (1.0 - smoothstep(bevelWidth * 0.35, bevelWidth, d));
        // 1 over a page. With nothing behind (glass inside a list), the page shows through the tint.
        float alpha = mix(float(middle.a), 1.0, tint.a);
        alpha = clamp(max(mix(alpha, 1.0, shade), light), 0.0, 1.0);
        half3 lit = clamp(tinted_color * half(1.0 - shade) + half3(light), half3(0.0), half3(alpha));

        return mix(half4(lit, half(alpha)), half4(1.0), half(glowAt(point))) * half(mask);
    }
""".trimIndent()

/**
 * The soft shadow under a glass surface. Drawn on its own, before the glass: with it in the big
 * shader, that one had to run (and the blur with it) as far out as the shadow reaches, which made
 * scrolling a chat a sixth slower.
 */
internal val GlassShadowShaderSource = """
    uniform int count;
    uniform float2 centers[$MAX_GLASS_SHAPES];
    uniform float2 halfSizes[$MAX_GLASS_SHAPES];
    uniform float4 cornerRadii[$MAX_GLASS_SHAPES];
    uniform float mergeRadii[$MAX_GLASS_SHAPES];
    // How far down it lies, how far out it goes, how dark it is.
    uniform float3 shadow;

    half4 main(float2 point) {
        float d = -1.0e5;
        float nearestMerge = 0.0;
        for (int i = 0; i < $MAX_GLASS_SHAPES; i++) {
            if (i >= count) break;
            float2 p = point - float2(0.0, shadow.x) - centers[i];
            float2 side = p.x > 0.0 ? cornerRadii[i].yz : cornerRadii[i].xw;
            float radius = clamp(p.y > 0.0 ? side.y : side.x, 0.0, min(halfSizes[i].x, halfSizes[i].y));
            float2 q = abs(p) - halfSizes[i] + radius;
            float di = radius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
            // Joined like the shapes of the glass above it: sceneSDF in GlassShaderSource.
            float k = max(mergeRadii[i], nearestMerge);
            float h = k > 0.0 ? clamp(0.5 + 0.5 * (d - di) / k, 0.0, 1.0) : (d > di ? 1.0 : 0.0);
            d = mix(di, d, h) + k * h * (1.0 - h);
            nearestMerge = mix(mergeRadii[i], nearestMerge, h);
        }
        float near = clamp(1.0 + d / shadow.y, 0.0, 1.0);
        return half4(half3(0.0), half(shadow.z * near * near));
    }
""".trimIndent()

// Sets the appearance uniforms shared by every glass shape (bevel, refraction,
// rim lighting). Everything outside `appearance` is fixed for now.
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.setGlassAppearanceUniforms(
    density: Density,
    appearance: GlassAppearance,
    darkPage: Boolean,
) = with(density) {
    setFloatUniform("extrusion", appearance.extrusion.toPx())
    setFloatUniform("bevelWidth", appearance.bevelWidth.toPx())
    setFloatUniform("strength", appearance.strength.toPx())
    setFloatUniform("aberration", appearance.aberration.toPx())
    setFloatUniform("lightAngle", Math.toRadians(45.0).toFloat())
    setFloatUniform("fresnelPower", 1f)
    setFloatUniform("rimSharpness", 4f)
    setFloatUniform("rimStrength", 1f)
    setFloatUniform("rimFloor", 0.15f)
    setFloatUniform("squeeze", GLASS_SQUEEZE)
    setFloatUniform("saturation", GLASS_SATURATION)
    setGlassEdgeLight(darkPage)
    setFloatUniform("innerGlow", if (darkPage) 0.12f else 0.16f)
    setFloatUniform("edgeWidth", GlassEdgeWidth.toPx())
    setFloatUniform("glowRadius", GlowRadius.toPx())
}

/** The dark line around the glass: a hint of it at the top, clear at the bottom. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.setGlassEdgeLight(darkPage: Boolean, share: Float = 1f) =
    if (darkPage) setFloatUniform("hairline", 0.05f * share, 0.45f * share) else setFloatUniform("hairline", 0.06f * share, 0.34f * share)

/** How dark the shadow under glass is. On a dark page a light one would not show. */
internal fun glassShadow(appearance: GlassAppearance, darkPage: Boolean): Float = appearance.shadow * if (darkPage) 0.45f else 0.17f

/** The white line inside the top edge. */
internal const val GLASS_TOP_LIGHT = 0.45f

/** How wide the thin dark line around the glass is. */
internal val GlassEdgeWidth = 1.2.dp

/** How far the light under a finger reaches. */
internal val GlowRadius = 72.dp

/** The light under a finger: [at] in the shader's space, [strength] 0 = none. */
data class GlassGlow(val at: Offset, val strength: Float)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.setGlassGlowUniform(glow: GlassGlow?, origin: Offset) = setFloatUniform(
    "glow",
    (glow?.at?.x ?: 0f) - origin.x,
    (glow?.at?.y ?: 0f) - origin.y,
    glow?.strength ?: 0f
)

// Flattens up to MAX_GLASS_SHAPES shapes into the shader's fixed-size
// geometry uniforms. `origin` re-bases each shape's scope-space center into
// the local space of the surface the shader is evaluated over.
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.setGlassGeometryUniforms(shapes: List<GlassBounds>, origin: Offset) {
    setGlassOutlineUniforms(shapes, origin)
    val tints = FloatArray(MAX_GLASS_SHAPES * 4)
    val waves = FloatArray(MAX_GLASS_SHAPES * 4)
    val fills = FloatArray(MAX_GLASS_SHAPES) { 1f }
    shapes.take(MAX_GLASS_SHAPES).forEachIndexed { i, b ->
        b.wave?.let { wave ->
            waves[i * 4] = wave.lobes.toFloat()
            waves[i * 4 + 1] = wave.depth
            waves[i * 4 + 2] = Math.toRadians(wave.angle.toDouble()).toFloat()
            waves[i * 4 + 3] = wave.amount.coerceIn(0f, 1f)
            fills[i] = wave.fill
        }
        tints[i * 4] = b.tint.red
        tints[i * 4 + 1] = b.tint.green
        tints[i * 4 + 2] = b.tint.blue
        tints[i * 4 + 3] = b.tint.alpha
    }
    setFloatUniform("tints", tints)
    setFloatUniform("waves", waves)
    setFloatUniform("fills", fills)
}

/** The part of [setGlassGeometryUniforms] the glass has in common with its shadow: rounded rects that merge. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.setGlassOutlineUniforms(shapes: List<GlassBounds>, origin: Offset) {
    val active = shapes.take(MAX_GLASS_SHAPES)
    val centers = FloatArray(MAX_GLASS_SHAPES * 2)
    val halfSizes = FloatArray(MAX_GLASS_SHAPES * 2)
    val radii = FloatArray(MAX_GLASS_SHAPES * 4)
    val merges = FloatArray(MAX_GLASS_SHAPES)
    active.forEachIndexed { i, b ->
        merges[i] = b.mergeRadius
        centers[i * 2] = b.center.x - origin.x
        centers[i * 2 + 1] = b.center.y - origin.y
        halfSizes[i * 2] = b.halfSize.width
        halfSizes[i * 2 + 1] = b.halfSize.height
        radii[i * 4] = b.cornerRadii.topLeft
        radii[i * 4 + 1] = b.cornerRadii.topRight
        radii[i * 4 + 2] = b.cornerRadii.bottomRight
        radii[i * 4 + 3] = b.cornerRadii.bottomLeft
    }
    setIntUniform("count", active.size)
    setFloatUniform("centers", centers)
    setFloatUniform("halfSizes", halfSizes)
    setFloatUniform("cornerRadii", radii)
    setFloatUniform("mergeRadii", merges)
}

// How far past its shapes a glass surface can draw (the merge fillet) or
// sample (refraction, aberration, blur), in px. Two shapes that melt together bulge out by a
// quarter of the merge radius; half of it is room for a chain of them. A surface's backdrop must
// cover its shapes grown by this much to never sample past its own edge.
// The bevel bends the light inwards, so only glass thinner than the bend (or
// a thin neck between merging shapes) looks past its own far edge. This is
// most of the cost of glass: the blur runs over all of it, every frame.
internal fun glassSampleReach(
    bendPx: Float,
    mergeRadiusPx: Float,
    blurRadiusPx: Float,
    thinnestPx: Float,
): Float {
    val past = if (mergeRadiusPx > 0f) bendPx else (bendPx - thinnestPx).coerceAtLeast(0f)
    return mergeRadiusPx / 2f + past + 2f * blurRadiusPx + 2f
}

// Blurs the backdrop (unless blurRadiusPx is 0), then refracts it through the
// glass shader. A platform RenderEffect (not Compose's) so a native backdrop
// can take it as-is.
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun glassRenderEffect(shader: RuntimeShader, blurRadiusPx: Float): RenderEffect {
    val refraction = RenderEffect.createRuntimeShaderEffect(shader, "background")
    if (blurRadiusPx <= 0f) return refraction
    return RenderEffect.createChainEffect(
        refraction,
        RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP),
    )
}
