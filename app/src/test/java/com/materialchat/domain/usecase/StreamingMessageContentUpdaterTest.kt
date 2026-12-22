package com.materialchat.domain.usecase

import com.materialchat.domain.repository.ConversationRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingMessageContentUpdaterTest {
    private val repository = mockk<ConversationRepository>(relaxed = true)

    /** An interval no test run reaches, so only the first token is saved on its own. */
    private val updater = StreamingMessageContentUpdater(repository, "m", minIntervalMs = 60_000)

    @Test
    fun `nothing written between saves is lost at the end`() = runTest {
        assertTrue(updater.onStreaming("a", null))
        val long = "a".repeat(20_000)
        assertFalse(updater.onStreaming(long, null))
        updater.persistFinal(long + "end", null)
        coVerify(exactly = 1) { repository.updateMessageContent("m", long + "end") }
    }

    @Test
    fun `stopping keeps the text received so far`() = runTest {
        updater.onStreaming("a", null)
        val long = "b".repeat(5_000)
        updater.onStreaming(long, null)
        updater.flush()
        coVerify(exactly = 1) { repository.updateMessageContent("m", long) }
    }
}
