package com.materialchat.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Formatting that AI replies really use, and that used to leave its symbols on screen. */
class MarkdownFormattingTest {

    private fun shown(markdown: String): AnnotatedString =
        parseMarkdown(markdown, Color.Black, Color.Black, Color.Blue).single().shown()

    private fun MarkdownElement.shown() = (this as MarkdownElement.TextBlock).content.text

    private fun AnnotatedString.styled(part: String) = spanStyles
        .filter { it.start <= text.indexOf(part) && it.end >= text.indexOf(part) + part.length }
        .map { it.item }

    private fun AnnotatedString.links() = getStringAnnotations("URL", 0, length).map { text.substring(it.start, it.end) to it.item }

    @Test
    fun `code and links inside bold are formatted`() {
        val text = shown("**`run()`** and **[Title](https://a.b/c_d_e)**")
        assertEquals(" run()  and Title", text.text)
        assertTrue(text.styled("run()").any { it.fontFamily == FontFamily.Monospace })
        assertTrue(text.styled("run()").any { it.fontWeight == FontWeight.Bold })
        assertTrue(text.styled("Title").any { it.fontWeight == FontWeight.Bold })
        assertEquals(listOf("Title" to "https://a.b/c_d_e"), text.links())
    }

    @Test
    fun `underscores inside words are kept`() {
        assertEquals("my_file_name, foo__bar__baz and it", shown("my_file_name, foo__bar__baz and _it_").text)
    }

    @Test
    fun `three stars leave no star behind`() {
        val text = shown("***both*** and **a *b* c**")
        assertEquals("both and a b c", text.text)
        assertTrue(text.styled("both").any { it.fontWeight == FontWeight.Bold })
    }

    @Test
    fun `links keep their whole address`() {
        val text = shown("[wiki](https://en.wikipedia.org/wiki/Foo_(bar)) [t](https://u.v \"title\") [[1]](https://x.y/z) ![alt](https://i.j/k.png)")
        assertEquals("wiki t  1  alt", text.text)
        assertEquals(
            listOf(
                "wiki" to "https://en.wikipedia.org/wiki/Foo_(bar)", "t" to "https://u.v",
                " 1 " to "https://x.y/z", "alt" to "https://i.j/k.png"
            ),
            text.links()
        )
    }

    @Test
    fun `a bare address is a link without the punctuation after it`() {
        val text = shown("See https://a.b/c_d_e/f. (or https://x.y/z)")
        assertEquals("See https://a.b/c_d_e/f. (or https://x.y/z)", text.text)
        assertEquals(listOf("https://a.b/c_d_e/f", "https://x.y/z"), text.links().map { it.second })
    }

    @Test
    fun `escaped symbols lose their backslash`() {
        assertEquals("${'$'}5, *not bold* and a|b", shown("\\${'$'}5, \\*not bold\\* and a\\|b").text)
    }

    @Test
    fun `struck through text and tasks`() {
        val text = shown("- [ ] open\n- [x] ~~done~~")
        assertEquals("  ☐ open\n  ☑ done", text.text)
        assertTrue(text.styled("done").any { it.textDecoration == TextDecoration.LineThrough })
    }

    @Test
    fun `a list inside a list is set in`() {
        assertEquals("  • a\n      • b\n          • c\n  1. d\n      2. e", shown("- a\n  - b\n    - c\n1. d\n   2. e").text)
    }

    @Test
    fun `a heading sits right above its text`() {
        val blocks = parseMarkdown("Intro\n\n## Title\n\nText\n\n\nMore", Color.Black, Color.Black, Color.Blue)
        assertEquals(listOf("Intro", "Title\nText", "More"), blocks.map { it.shown().text })
    }
}
