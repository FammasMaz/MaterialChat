package com.materialchat.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLabelLineTest {
    private val answer = "Take the **cheaper** one."

    private fun label(line: String) = ChatLabelLine.parse("$answer\n\n$line").also {
        assertEquals("nothing of the line may stay in the answer: $line", answer, it.content)
    }.label

    @Test
    fun `reads emoji, title and summary, and takes the line out`() {
        val expected = ChatLabel("Car insurance options", "🚗", "Comparing two offers for a used car")
        assertEquals(expected, label("[[chat: 🚗 | Car insurance options | Comparing two offers for a used car]]"))
        assertEquals(expected, label("[[ Chat : 🚗 Car insurance options | Comparing two offers for a used car. ]]"))
        assertEquals(expected, label("`[[chat: 🚗 | \"Car insurance options\" | Comparing two offers for a used car]]`"))
        assertEquals(expected, label("**[[chat: 🚗 | Car insurance options | Comparing two offers for a used car]]**"))
        assertEquals(expected, label("---\n[[chat: 🚗 | Car insurance options | Comparing two offers for a used car]]\n"))
    }

    @Test
    fun `bold text right before the line keeps its stars`() {
        assertEquals("Take **it**", ChatLabelLine.parse("Take **it**\n[[chat: 🚗 | Car | Buying]]").content)
        assertEquals("Take **it**", ChatLabelLine.parse("Take **it** [[chat: 🚗 | Car | Buying]]").content)
    }

    @Test
    fun `emoji with a skin tone stays whole`() {
        assertEquals(ChatLabel("Sign language", "👋🏽", "Learning to say hello"), label("[[chat: 👋🏽 | Sign language | Learning to say hello]]"))
    }

    @Test
    fun `works without an emoji or a summary`() {
        assertEquals(ChatLabel("Car insurance", null, "Comparing offers"), label("[[chat: Car insurance | Comparing offers]]"))
        assertEquals(ChatLabel("Car insurance", "🚗", null), label("[[chat: 🚗 | Car insurance]]"))
    }

    @Test
    fun `a line that says nothing names nothing`() {
        assertNull(label("[[chat: ]]"))
        assertNull(label("[[chat: EMOJI | TITLE | SUMMARY]]"))
        assertNull(ChatLabelLine.parse(answer).label)
        val code = "Use arr[[0]] and [a link](https://x.y).\n"
        assertEquals(ChatLabelLine.Parsed(code, null), ChatLabelLine.parse(code))
    }

    @Test
    fun `an answer cut off inside the line still shows none of it`() {
        assertEquals("Car insurance", label("[[chat: 🚗 | Car insurance | Comparing tw")!!.title)
        assertNull("half a title is no title", label("[[chat: 🚗 | Car insu"))
        assertNull(label("[[ch"))
    }

    @Test
    fun `streaming never shows any part of the line`() {
        val full = "$answer\n\n[[chat: 🚗 | Car insurance | Comparing offers]]"
        for (end in answer.length..full.length) {
            assertEquals("after $end characters", answer, ChatLabelLine.stripForDisplay(full.take(end)).trimEnd())
        }
        assertEquals("Hello ", ChatLabelLine.stripForDisplay("Hello "))
    }

    @Test
    fun `works next to the chat history line in either order`() {
        val chat = "[[chat: 🚗 | Car insurance | Comparing offers]]"
        val history = "[[history: c2]]"
        for (full in listOf("$answer\n$history\n$chat", "$answer\n$chat\n$history")) {
            for (end in answer.length..full.length) {
                val shown = ChatLabelLine.stripForDisplay(ChatHistoryCitation.stripForDisplay(full.take(end)))
                assertEquals("after $end characters", answer, shown.trimEnd())
            }
            val parsed = ChatHistoryCitation.parse(full)
            assertEquals(listOf(2), parsed.chatNumbers)
            assertEquals("Car insurance", ChatLabelLine.parse(parsed.content).label!!.title)
            assertEquals(answer, ChatLabelLine.parse(parsed.content).content)
        }
    }

    @Test
    fun `a question becomes one line without the quote above it`() {
        assertEquals("Which one is cheaper?", ChatLabelLine.summaryFromQuestion("> two offers\n\nWhich one\nis  cheaper? "))
        assertNull(ChatLabelLine.summaryFromQuestion(" \n "))
        assertTrue(ChatLabelLine.summaryFromQuestion("word ".repeat(100))!!.length <= 160)
    }

    @Test
    fun `a line that was cut off ends in an ellipsis`() {
        assertEquals("Comparing offers", ChatLabelLine.shownSummary("Comparing offers"))
        for (question in listOf("word ".repeat(100), "a".repeat(200))) {
            val shown = ChatLabelLine.shownSummary(ChatLabelLine.summaryFromQuestion(question)!!)
            assertTrue(shown, shown.endsWith("…") && !shown.endsWith(" …"))
        }
    }
}
