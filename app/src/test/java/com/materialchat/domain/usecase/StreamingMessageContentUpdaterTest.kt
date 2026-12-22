package com.materialchat.domain.usecase

import com.materialchat.domain.repository.ConversationRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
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
    fun `the last words before a pause are saved without waiting for the next ones`() = runTest {
        updater.onStreaming("Let me", null)
        updater.onStreaming("Let me look", null)
        updater.onStreaming("Let me look that up", null)
        coVerify(exactly = 0) { repository.updateMessageContent("m", "Let me look that up") }

        advanceUntilIdle()

        coVerify(exactly = 1) { repository.updateMessageContent("m", "Let me look that up") }
        coVerify(exactly = 0) { repository.updateMessageContent("m", "Let me look") }
    }

    @Test
    fun `a delayed save never lands after the finished reply`() = runTest {
        updater.onStreaming("a", null)
        updater.onStreaming("a b", null)
        updater.persistFinal("a b c", null)

        advanceUntilIdle()

        coVerify(exactly = 0) { repository.updateMessageContent("m", "a b") }
        coVerify(exactly = 1) { repository.updateMessageContent("m", "a b c") }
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
