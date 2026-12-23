package com.materialchat.ui.glass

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
                val behind = listOf(s.surface, s.onSurface)
                val pairs = listOf(
                    Triple("bar", s.primaryContainer to s.onPrimaryContainer, GLASS_ICON_CONTRAST),
                    Triple("+ and send", s.primary to s.onPrimary, GLASS_ICON_CONTRAST),
                    Triple("image actions", s.tertiaryContainer to s.onTertiaryContainer, GLASS_ICON_CONTRAST),
                    Triple("stop", s.errorContainer to s.onErrorContainer, GLASS_ICON_CONTRAST),
                    Triple("message box", s.surfaceContainerHigh to s.onSurfaceVariant, GLASS_TEXT_CONTRAST),
                    Triple("focused message box", s.surfaceContainerHighest to s.onSurfaceVariant, GLASS_TEXT_CONTRAST)
                )
                for ((name, colors, minimum) in pairs) {
                    val (container, content) = colors
                    val tint = glassTint(container, content, behind, minimum)
                    val worst = behind.minOf { ThemeContrast.contrastRatio(content, tint.compositeOver(it)) }
                    if (worst < minimum) add("$palette dark=$dark $name: contrast $worst")
                    if (tint.alpha >= 1f) add("$palette dark=$dark $name: not see-through")
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun aColourThatCannotBeReadThroughGlassStaysSolid() {
        val grey = Color(0xFF767676)
        assertEquals(grey, glassTint(grey, Color.White, listOf(Color.White), minContrast = 4.5))
    }
}
