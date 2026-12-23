// From Material Glass by Rikin Marfatia (https://github.com/Rahkeen/MaterialGlass), MIT licence:
// assets/licenses/material-glass.txt
package com.materialchat.ui.glass

import android.graphics.RenderEffect
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntRect

/**
 * Where glass gets the pixels behind it: the seam between "what's behind the
 * glass" and the glass shader.
 *
 * Today the only implementation is [CapturedGlassBackdrop], which records the
 * scope's content into a layer and samples that. Android 17's
 * `RenderNode.setBackdropRenderEffect` (SDK 37.2+) would slot in here as a
 * native implementation: [drawScopeContent] just draws the content, and each
 * [Surface] is a RenderNode positioned at its bounds whose backdrop effect is
 * the glass effect, filtering whatever the window has already drawn there.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal interface GlassBackdrop {
    /** Draws the scope's content, capturing it if this backdrop needs to. */
    fun ContentDrawScope.drawScopeContent()

    /** Creates a surface that draws one glass batch. */
    fun createSurface(): Surface

    fun release()

    interface Surface {
        /**
         * Draws the backdrop under [bounds] (scope pixels), filtered through
         * [effect]. The effect's coordinates are local to [bounds]' top-left.
         * [page] fills what the content leaves empty, such as a page that is
         * still fading in: glass takes an empty pixel for a black one.
         */
        fun DrawScope.draw(bounds: IntRect, page: Color, effect: RenderEffect)

        fun release()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun createGlassBackdrop(graphicsContext: GraphicsContext): GlassBackdrop =
    CapturedGlassBackdrop(graphicsContext)

/**
 * Records the scope's content into a layer (drawing it to screen as well) and
 * has each surface replay the part of that layer under its bounds through the
 * glass effect.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class CapturedGlassBackdrop(
    private val graphicsContext: GraphicsContext,
) : GlassBackdrop {
    private val contentLayer = graphicsContext.createGraphicsLayer()

    override fun ContentDrawScope.drawScopeContent() {
        contentLayer.record { this@drawScopeContent.drawContent() }
        drawLayer(contentLayer)
    }

    override fun createSurface(): GlassBackdrop.Surface = object : GlassBackdrop.Surface {
        private val layer = graphicsContext.createGraphicsLayer()

        override fun DrawScope.draw(bounds: IntRect, page: Color, effect: RenderEffect) {
            val left = bounds.left.toFloat()
            val top = bounds.top.toFloat()
            layer.record(size = bounds.size) {
                drawRect(page)
                translate(-left, -top) { drawLayer(contentLayer) }
            }
            layer.renderEffect = effect.asComposeRenderEffect()
            // Android runs a shader effect over everything inside the clip, not just over the layer.
            // Without this one, each small button would paint the whole screen on every frame.
            clipRect(left, top, bounds.right.toFloat(), bounds.bottom.toFloat()) {
                translate(left, top) { drawLayer(layer) }
            }
        }

        override fun release() = graphicsContext.releaseGraphicsLayer(layer)
    }

    override fun release() = graphicsContext.releaseGraphicsLayer(contentLayer)
}
