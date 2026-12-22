package com.materialchat.ui.screens.search.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightMatchTest {
    private fun marked(text: String, query: String): List<String> {
        val result = highlightMatch(text, query, Color.Yellow, Color.Black)
        assertEquals("the text itself never changes", text, result.text)
        return result.spanStyles.map { result.text.substring(it.start, it.end) }
    }

    @Test
    fun `marks every match whatever its case`() {
        assertEquals(listOf("Lisbon", "LISBON"), marked("Lisbon, then LISBON again", "lisbon"))
    }

    @Test
    fun `letters that grow when lowercased do not shift the mark or crash`() {
        // Lowercasing the Turkish capital I gives two characters.
        assertEquals(listOf("tea"), marked("\u0130\u0130\u0130 tea", "tea"))
    }
}
