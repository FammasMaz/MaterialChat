package com.materialchat.domain.util

import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.usecase.ReplyTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplySpeedTest {
    @Test
    fun `tokens are divided by the time after the first token`() {
        // 300 tokens in the 3 s after a wait of 2 s, not in the 5 s of the whole reply.
        assertEquals(ReplySpeed(2_000, 100.0), ReplySpeed.of(firstTokenMs = 2_000, totalMs = 5_000, tokens = 300))
    }

    @Test
    fun `replies without honest numbers have no speed`() {
        assertNull("stopped or failed", ReplySpeed.of(500, null, 300))
        assertNull("made before speeds were stored", ReplySpeed.of(null, 5_000, null))
        assertNull("arrived in one piece", ReplySpeed.of(4_950, 5_000, 300))
        assertNull("faster than any model writes", ReplySpeed.of(500, 700, 2_000))
        assertNull("the clock started after the thinking", ReplySpeed.of(8_000, 12_000, 900, thinkingMs = 8_000))
    }

    @Test
    fun `a short reply has a first token but no tokens per second`() {
        assertEquals(ReplySpeed(400, null), ReplySpeed.of(400, 900, 12))
    }

    @Test
    fun `thinking counts on both sides`() {
        assertEquals(ReplySpeed(1_000, 100.0), ReplySpeed.of(1_000, 11_000, 1_000, thinkingMs = 8_000))
    }

    @Test
    fun `one slow reply does not move the typical speed`() {
        val waits = listOf(800.0, 900.0, 1_000.0, 1_100.0, 90_000.0)
        assertEquals(1_000.0, waits.median()!!, 0.001)
        assertTrue(waits.percentile(0.9)!! > 10_000)
        assertEquals(1.5, listOf(2.0, 1.0).median()!!, 0.001)
        assertNull(emptyList<Double>().median())
    }

    @Test
    fun `the timer starts at the first thinking token and counts thinking tokens`() {
        var clock = 1_000L
        val timer = ReplyTimer { clock }
        timer.onState(StreamingState.Starting)
        clock = 1_700
        timer.onState(StreamingState.Streaming(content = "", thinkingContent = "Hm", messageId = "m"))
        clock = 5_000
        timer.onState(StreamingState.Streaming(content = "Answer", thinkingContent = "Hm", messageId = "m"))
        assertNull("not finished", timer.totalMs)
        clock = 6_000
        val thinking = "word ".repeat(200)
        timer.onState(StreamingState.Completed(finalContent = "Answer", finalThinkingContent = thinking, messageId = "m"))
        clock = 9_000
        timer.onState(StreamingState.Completed(finalContent = "", finalThinkingContent = null, messageId = "m"))

        assertEquals(700L, timer.firstTokenMs)
        assertEquals("a second end is ignored", 5_000L, timer.totalMs)
        assertTrue("thinking is counted: ${timer.tokenCount}", timer.tokenCount!! > 100)
    }
}
