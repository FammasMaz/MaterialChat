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
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntRect

/**
 * What a page's glass bends: the page's content, recorded into a layer. Glass of the page draws from
 * it, and so does the glass of a menu, which is a window of its own above that page.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class GlassBackdrop(private val graphicsContext: GraphicsContext) {
    val contentLayer: GraphicsLayer = graphicsContext.createGraphicsLayer()

    /** Draws the page's content, keeping a recording of it. */
    fun ContentDrawScope.drawScopeContent() {
        contentLayer.record { this@drawScopeContent.drawContent() }
        drawLayer(contentLayer)
    }

    fun release() = graphicsContext.releaseGraphicsLayer(contentLayer)
}

/** Draws one glass batch: what is behind it, through the glass effect. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class GlassSurface(private val graphicsContext: GraphicsContext) {
    private val layer = graphicsContext.createGraphicsLayer()

    /**
     * Draws [backdrop] (in the scope's pixels) under [bounds], filtered through [effect]. The
     * effect's coordinates are local to [bounds]' top-left. [page] fills what the backdrop leaves
     * empty, such as a page that is still fading in: glass takes an empty pixel for a black one.
     * The glass itself is only drawn within [drawn].
     */
    fun DrawScope.draw(bounds: IntRect, drawn: IntRect, page: Color, effect: RenderEffect, backdrop: DrawScope.() -> Unit) {
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        layer.record(size = bounds.size) {
            drawRect(page)
            translate(-left, -top) { backdrop() }
        }
        layer.renderEffect = effect.asComposeRenderEffect()
        // Android runs a shader effect over everything inside the clip, not just over the layer.
        // Without this one, each small button would paint the whole screen on every frame.
        clipRect(drawn.left.toFloat(), drawn.top.toFloat(), drawn.right.toFloat(), drawn.bottom.toFloat()) {
            translate(left, top) { drawLayer(layer) }
        }
    }

    fun release() = graphicsContext.releaseGraphicsLayer(layer)
}
