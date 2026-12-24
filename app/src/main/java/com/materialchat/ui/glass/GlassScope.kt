// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Receiver scope of [GlassScope]. Glass declared with [glass] doesn't draw
 * where it sits in the tree: like a shared element in a SharedTransitionScope,
 * it's lifted into an overlay that the [GlassHost] draws above the rest of
 * its content. Everything else in the scope is what the glass refracts, so a
 * glass element can live anywhere in the scope, including inside the content
 * it sits on (e.g. a glass slider thumb refracting both its own rail and the
 * screen behind it).
 */
@Stable
sealed interface GlassScope {
    /**
     * Renders this node as a glass rounded rect, with the node's content (and
     * everything after this modifier in the chain) on top of the glass.
     * Modifiers before this one still draw in place, so put clips and
     * graphicsLayers that should affect the content after it.
     *
     * Trade-offs of the overlay: the glass and its content draw above all
     * non-glass content in the scope, and ancestor clips, alpha and transforms
     * between the scope and this node don't apply to them.
     *
     * @param corners per-corner radii of the rounded-rect shape; values past
     * half the shortest side clamp to a stadium.
     * @param tint color mixed into the refracted backdrop; alpha is strength.
     * @param group glass sharing a group renders as one surface and blobs
     * together within the group's merge radius. Without a group the glass draws
     * on its own and never merges.
     * @param scale scales the glass shape about its center, independent of
     * layout, e.g. to shrink the glass away while the node keeps its size.
     * @param appearance overrides the [GlassScope]'s appearance for this
     * glass, e.g. a component's own tuned look. A group renders with its first
     * member's appearance, so give every member the same one.
     * @param mergeRadius how far this glass reaches to blob with the rest of
     * its [group], on top of the group's own [GlassGroup.mergeRadius]: two
     * neighbors blob within the larger of their radii. Animate it to make one
     * member reach for its neighbors, e.g. while pressed.
     * @param wave a round shape with lobes instead of the rounded rect.
     * @param glow light under a finger, from this node's top left. It spreads over the whole [group].
     */
    fun Modifier.glass(
        corners: GlassCorners,
        tint: Color = Color.Transparent,
        group: GlassGroup? = null,
        scale: Float = 1f,
        appearance: GlassAppearance? = null,
        mergeRadius: Dp = 0.dp,
        wave: GlassWave? = null,
        glow: GlassGlow? = null,
    ): Modifier

    /** [glass] with the same [cornerRadius] on every corner. */
    fun Modifier.glass(
        cornerRadius: Dp,
        tint: Color = Color.Transparent,
        group: GlassGroup? = null,
        scale: Float = 1f,
        appearance: GlassAppearance? = null,
        mergeRadius: Dp = 0.dp,
        wave: GlassWave? = null,
        glow: GlassGlow? = null,
    ): Modifier = glass(GlassCorners(cornerRadius), tint, group, scale, appearance, mergeRadius, wave, glow)
}

/**
 * A set of glass elements that render as one merged surface. Pass the same
 * group to each element's [GlassScope.glass]. Capped at [MAX_GLASS_SHAPES]
 * members; extra members draw on their own.
 *
 * @param mergeRadius how far apart members can be and still blob together.
 * Animate it to make members reach for each other as they approach.
 * @param inFront draws above the scope's other glass, like a menu.
 */
@Stable
class GlassGroup(mergeRadius: Dp = 24.dp, internal val inFront: Boolean = false) {
    var mergeRadius: Dp by mutableStateOf(mergeRadius)
}

/**
 * The registry tying glass elements to the [GlassScopeNode] that draws them.
 * Elements register in attach order, which is also the order they draw in.
 *
 * @param flat glass inside a list ([InlineGlass]): on a plain page there is nothing to bend, so its
 * glass draws under its content, in place, and costs no more than a rounded box.
 */
internal class GlassScopeImpl(val flat: Boolean = false) : GlassScope {
    internal val elements = mutableListOf<GlassElementNode>()
    internal var root: DrawModifierNode? = null

    /** The menu that is open on this page. */
    internal var menu: GlassPour? by mutableStateOf(null)

    /** Where this scope is. */
    internal var coordinates: LayoutCoordinates? = null

    /** The page's content for a menu's glass; only recorded while the page has glass or a menu asks. */
    internal var captured: GraphicsLayer? by mutableStateOf(null)
    private var watchers = 0
    internal val isWatched: Boolean get() = watchers > 0

    internal fun watch(on: Boolean) {
        watchers += if (on) 1 else -1
        invalidate()
    }

    internal fun register(element: GlassElementNode) {
        if (element !in elements) elements += element
        invalidate()
    }

    internal fun unregister(element: GlassElementNode) {
        if (elements.remove(element)) invalidate()
    }

    /** Redraws the overlay, e.g. after an element moved or changed. */
    internal fun invalidate() {
        root?.takeIf { it.node.isAttached }?.invalidateDraw()
    }

    override fun Modifier.glass(
        corners: GlassCorners,
        tint: Color,
        group: GlassGroup?,
        scale: Float,
        appearance: GlassAppearance?,
        mergeRadius: Dp,
        wave: GlassWave?,
        glow: GlassGlow?,
    ): Modifier =
        this then GlassElement(this@GlassScopeImpl, corners, tint, group, scale, appearance, mergeRadius, wave, glow)
}
