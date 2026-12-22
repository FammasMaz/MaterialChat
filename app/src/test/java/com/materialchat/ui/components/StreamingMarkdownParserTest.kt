package com.materialchat.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StreamingMarkdownParserTest {
    private val reply = """
        # Heading
        Some **bold** text with a [link](https://example.com) and `code`.

        1. First
        2. Second
           continued

        ```c++
        int main() { return 0; } // "done"
        ```

        | A | B |
        | --- | --- |
        | 1 | 2 |

        ${'$'}${'$'}
        \frac{a}{b}
        ${'$'}${'$'}

        \[ x^2 \]

        ```tsx title=App.tsx
        const url = "https://example.com"
        ```
        > quoted

        ---
        \begin{align}
        a &= b
        \end{align}
        The end, with an unfinished ${'$'}${'$'} and a fence:
        ```kotlin
        val x = 1
    """.trimIndent()

    private fun full(text: String) = parseMarkdown(text, Color.Black, Color.Black, Color.Blue, isStreaming = true)

    @Test
    fun `growing reply parses the same as the whole text at every step`() {
        val parser = StreamingMarkdownParser()
        for (length in 1..reply.length) {
            val text = reply.take(length)
            assertEquals("after $length characters", full(text), parser.parse(text, Color.Black, Color.Black, Color.Blue))
        }
    }

    @Test
    fun `blank lines around a block are not drawn as text`() {
        val blocks = full("\n\n  Intro\n\nMore\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\nAfter\n\n```\nx\n```\n\nEnd\n")
        val texts = blocks.filterIsInstance<MarkdownElement.TextBlock>().map { it.source }
        assertEquals(listOf("  Intro\n\nMore", "After", "End"), texts)
        assertEquals(5, blocks.size)
    }

    @Test
    fun `a table never shows as raw text while it is written`() {
        val text = "Compare:\n\n| Name | Price |\n| :--- | ---: |\n| Small | 499 |\n| Middle | 699 |\n\nDone."
        for (length in 1..text.length) {
            val blocks = full(text.take(length))
            val shown = blocks.filterIsInstance<MarkdownElement.TextBlock>().joinToString { it.source }
            assertTrue("after $length characters: $shown", '|' !in shown)
        }
        val halfRow = full(text.substringBefore("dle |")).filterIsInstance<MarkdownElement.Table>().single()
        assertEquals(listOf(listOf("Small", "499"), listOf("Mid")), halfRow.rows)
    }

    @Test
    fun `text that only looks like a table start is shown`() {
        fun shown(text: String, streaming: Boolean) =
            parseMarkdown(text, Color.Black, Color.Black, Color.Blue, streaming).filterIsInstance<MarkdownElement.TextBlock>().map { it.source }
        assertEquals(listOf("|x| is positive"), shown("|x| is positive", streaming = false))
        assertEquals(listOf("|x| is positive\nand so"), shown("|x| is positive\nand so", streaming = true))
        val long = "|x| " + "words ".repeat(50).trim()
        assertEquals(listOf(long), shown(long, streaming = true))
    }

    @Test
    fun `an opener that is still waiting keeps later blocks open`() {
        val text = "Price is ${'$'}${'$'} here\n```\ncode\n```\nand ${'$'}${'$'} there"
        val parser = StreamingMarkdownParser()
        for (length in 1..text.length) {
            assertEquals(full(text.take(length)), parser.parse(text.take(length), Color.Black, Color.Black, Color.Blue))
        }
    }

    @Test
    fun `finished blocks are kept, not parsed again`() {
        val parser = StreamingMarkdownParser()
        val start = "Intro\n```kotlin\nval x = 1\n```\n"
        val first = parser.parse(start + "Mo", Color.Black, Color.Black, Color.Blue)
        val second = parser.parse(start + "More text", Color.Black, Color.Black, Color.Blue)
        assertSame(first[1], second[1])
    }

    @Test
    fun `fence language is the first word and never leaks into the code`() {
        fun block(text: String) = full(text).single() as MarkdownElement.CodeBlock
        assertEquals(MarkdownElement.CodeBlock("int x;", "c++"), block("```c++\nint x;\n```"))
        assertEquals(MarkdownElement.CodeBlock("<A/>", "tsx"), block("```tsx title=App.tsx\n<A/>\n```"))
        assertEquals(MarkdownElement.CodeBlock("plain", null), block("```\nplain\n```"))
        assertEquals(MarkdownElement.CodeBlock("int x", "c++"), block("```c++\nint x"))
    }

    @Test
    fun `addresses and quoted text are not comments`() {
        assertEquals(-1, commentStartIndex("val url = \"https://example.com\"", "//"))
        assertEquals(-1, commentStartIndex("site: https://example.com", "//"))
        assertEquals(-1, commentStartIndex("print('# not a comment')", "#"))
        assertEquals(10, commentStartIndex("val x = 1 // it's one", "//"))
        assertEquals(13, commentStartIndex("fn f(x: &'a) // rust", "//"))
    }

    @Test
    fun `every equation file a page asks for ships in the app`() {
        val assets = listOf(File("src/main/assets"), File("app/src/main/assets")).first(File::isDirectory)
        val base = "https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/"
        val css = File(assets, katexAssetPath(base + "katex.min.css")!!).readText()
        val fonts = Regex("""fonts/[\w-]+\.woff2""").findAll(css).map { it.value }.toSet()
        assertTrue(fonts.isNotEmpty())
        (fonts + "katex.min.js").forEach { name ->
            assertTrue(name, File(assets, katexAssetPath(base + name)!!).length() > 0)
        }
        assertEquals(null, katexAssetPath("https://example.com/katex.min.js"))
        assertEquals(null, katexAssetPath(base + "../secret"))
    }
}
