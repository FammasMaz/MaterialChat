package com.materialchat.ui.screens.chat.components

import org.junit.Assert.assertEquals
import org.junit.Test

class InitialRevealTextTest {
    @Test
    fun `settled text shows in full`() {
        assertEquals("done reply", initialRevealText("done reply", isStreaming = false, revealedChars = 0))
    }

    @Test
    fun `a fresh stream starts empty so the first words reveal`() {
        assertEquals("", initialRevealText("x".repeat(1_000), isStreaming = true, revealedChars = 0))
    }

    @Test
    fun `a bubble recomposed mid-stream resumes where it was instead of replaying from empty`() {
        val body = "x".repeat(1_000)
        assertEquals(body.take(600), initialRevealText(body, isStreaming = true, revealedChars = 600))
    }

    @Test
    fun `a saved length past the text is clamped`() {
        assertEquals("abc", initialRevealText("abc", isStreaming = true, revealedChars = 99))
    }
}
