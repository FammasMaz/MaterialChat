package com.materialchat.ui.screens.chat.components

import org.junit.Assert.assertEquals
import org.junit.Test

class InitialRevealTextTest {
    @Test
    fun `settled text shows in full`() {
        assertEquals("done reply", initialRevealText("done reply", isStreaming = false))
    }

    @Test
    fun `a fresh stream starts empty so the first words reveal`() {
        assertEquals("", initialRevealText("Hello there", isStreaming = true))
    }

    @Test
    fun `a bubble recomposed mid-stream resumes instead of replaying from empty`() {
        val body = "x".repeat(1_000)
        assertEquals(body, initialRevealText(body, isStreaming = true))
    }
}
