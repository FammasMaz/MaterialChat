package com.materialchat.ui.glass

import org.junit.Assert.assertNull
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.ui.theme.MaterialChatThemePalettes
import com.materialchat.ui.theme.ThemeContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whatever scrolls behind the glass, its icons and text stay readable, and it stays see-through. */
class GlassTintTest {

    @Test fun iconsAndTextStayReadableOnGlassInEveryPalette() {
        val problems = buildList {
            for (palette in AppPreferences.ThemePalette.values()) for (dark in listOf(false, true)) {
                val s = MaterialChatThemePalettes.colorScheme(palette, darkTheme = dark)
                val behind = GlassWorstColours + s.surface + s.onSurface
                val pairs = listOf(
                    Triple("bar", s.primaryContainer to s.onPrimaryContainer, GLASS_ICON_CONTRAST),
                    Triple("+ and send", s.primary to s.onPrimary, GLASS_ICON_CONTRAST),
                    Triple("image actions", s.tertiaryContainer to s.onTertiaryContainer, GLASS_ICON_CONTRAST),
                    Triple("stop", s.errorContainer to s.onErrorContainer, GLASS_ICON_CONTRAST),
                    Triple("message box", s.surfaceContainerHigh to s.onSurfaceVariant, GLASS_TEXT_CONTRAST),
                    Triple("focused message box", s.surfaceContainerHighest to s.onSurfaceVariant, GLASS_TEXT_CONTRAST),
                    Triple("notice", s.inverseSurface to s.inverseOnSurface, GLASS_TEXT_CONTRAST)
                )
                for ((name, colors, minimum) in pairs) {
                    val (container, content) = colors
                    val tint = glassTint(container, content, behind, minimum)
                    val worst = behind.minOf { ThemeContrast.contrastRatio(content, tint.compositeOver(glassPage(it, container))) }
                    if (worst < minimum) add("$palette dark=$dark $name: contrast $worst")
                    if (tint.alpha >= 1f) add("$palette dark=$dark $name: not see-through")
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun textStaysReadableOnGlassSheetsAndDialogsInEveryPalette() {
        fun dimmed(page: Color) = Color.Black.copy(alpha = GLASS_WINDOW_DIM).compositeOver(page)
        val problems = buildList {
            for (palette in AppPreferences.ThemePalette.values()) for (dark in listOf(false, true)) {
                val s = MaterialChatThemePalettes.colorScheme(palette, darkTheme = dark)
                for ((name, solid) in listOf("sheet" to s.surfaceContainerLow, "dialog" to s.surfaceContainerHigh)) {
                    val tint = glassWindowTint(solid, s.surface)
                    val worst = listOf(Color.White, Color.Black)
                        .minOf { ThemeContrast.contrastRatio(s.onSurfaceVariant, tint.compositeOver(dimmed(it))) }
                    if (worst < GLASS_TEXT_CONTRAST) add("$palette dark=$dark $name text: contrast $worst")
                    val before = ThemeContrast.contrastRatio(s.primary, solid)
                    val now = ThemeContrast.contrastRatio(s.primary, tint.compositeOver(dimmed(s.surface)))
                    if (now < before - 0.45) add("$palette dark=$dark $name buttons: contrast $before became $now")
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun aGlassEdgeIsDrawnInFourStripsUnlessTheyWouldMeet() {
        val corners = GlassCornerRadii(40f, 40f, 12f, 12f)
        val size = Size(600f, 9000f)
        val parts = edgeParts(size, corners, bevel = 30f)!!
        val drawn = parts.sumOf { (it.width * it.height).toDouble() }
        assertTrue("a long reply is mostly not edge: $drawn", drawn < 0.15 * size.width * size.height)
        for (x in listOf(0f, 15f, 585f, 599f)) for (y in listOf(0f, 15f, 4500f, 8985f, 8999f)) {
            assertEquals("($x, $y) once", 1, parts.count { it.contains(Offset(x, y)) })
        }
        assertNull(edgeParts(Size(200f, 60f), corners, bevel = 30f))
    }

    @Test fun aColourThatCannotBeReadThroughGlassStaysSolid() {
        val grey = Color(0xFF767676)
        assertEquals(grey, glassTint(grey, Color.White, listOf(Color.White), minContrast = 4.5))
    }
}
