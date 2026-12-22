package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.repository.ConversationRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutoArchiveConnectionChecksUseCaseTest {

    private val repository = mockk<ConversationRepository>(relaxed = true)
    private val preferences = mockk<AppPreferences>(relaxed = true)
    private lateinit var useCase: AutoArchiveConnectionChecksUseCase

    @Before
    fun setUp() {
        every { preferences.autoArchiveConnectionChecks } returns flowOf(true)
        every { preferences.connectionCheckSweepDone } returns flowOf(false)
        coEvery { repository.getBranchCount(any()) } returns 0
        useCase = AutoArchiveConnectionChecksUseCase(repository, preferences)
    }

    @Test
    fun `answered check chat is archived`() = runTest {
        stub(conversation(), messages("u up?" to "Yes!"))
        assertTrue(useCase.onReplyCompleted("c"))
        coVerify(exactly = 1) { repository.archiveConversation("c") }
    }

    @Test
    fun `real chat, branch, pinned, ephemeral, unanswered, or disabled is not archived`() = runTest {
        stub(conversation(), messages("u up?" to "Yes", "explain monads" to "Sure"))
        assertFalse(useCase.onReplyCompleted("c"))

        stub(conversation(parentId = "root"), messages("test" to "ok"))
        assertFalse(useCase.onReplyCompleted("c"))

        stub(conversation().copy(isPinned = true), messages("test" to "ok"))
        assertFalse(useCase.onReplyCompleted("c"))

        stub(conversation(isEphemeral = true), messages("test" to "ok"))
        assertFalse(useCase.onReplyCompleted("c"))

        stub(conversation(), messages("test" to ""))
        assertFalse(useCase.onReplyCompleted("c"))

        stub(conversation(), messages("test" to "ok"))
        coEvery { repository.getBranchCount("c") } returns 1
        assertFalse(useCase.onReplyCompleted("c"))
        coEvery { repository.getBranchCount("c") } returns 0

        every { preferences.autoArchiveConnectionChecks } returns flowOf(false)
        assertFalse(useCase.onReplyCompleted("c"))

        coVerify(exactly = 0) { repository.archiveConversation(any()) }
    }

    @Test
    fun `continuing an archived check chat with a real message unarchives it`() = runTest {
        stub(
            conversation(isArchived = true),
            messages("u up?" to "Yes!") + Message(conversationId = "c", role = MessageRole.USER, content = "ok now help me plan a trip")
        )
        assertTrue(useCase.onUserMessageSaved("c"))
        coVerify(exactly = 1) { repository.unarchiveConversation("c") }
    }

    @Test
    fun `acknowledging an archived check chat keeps it archived`() = runTest {
        stub(
            conversation(isArchived = true),
            messages("u up?" to "Yes!") + Message(conversationId = "c", role = MessageRole.USER, content = "thanks")
        )
        assertFalse(useCase.onUserMessageSaved("c"))
        coVerify(exactly = 0) { repository.unarchiveConversation(any()) }
    }

    @Test
    fun `manually archived real chat is never unarchived`() = runTest {
        stub(
            conversation(isArchived = true),
            messages("plan my week" to "Sure") + Message(conversationId = "c", role = MessageRole.USER, content = "and next week")
        )
        assertFalse(useCase.onUserMessageSaved("c"))
        coVerify(exactly = 0) { repository.unarchiveConversation(any()) }
    }

    @Test
    fun `sweep archives only qualifying candidates and runs once`() = runTest {
        coEvery { repository.getConnectionCheckCandidateIds(any(), any()) } returns listOf("a", "b")
        coEvery { repository.getMessages("a") } returns messages("you up" to "yep")
        coEvery { repository.getMessages("b") } returns messages("what is 2+2" to "4")

        assertEquals(1, useCase.sweepExisting())
        coVerify(exactly = 1) { repository.archiveConversation("a") }
        coVerify(exactly = 0) { repository.archiveConversation("b") }
        coVerify(exactly = 1) { preferences.setConnectionCheckSweepDone(true) }

        every { preferences.connectionCheckSweepDone } returns flowOf(true)
        assertEquals(0, useCase.sweepExisting())
    }

    private fun stub(conversation: Conversation, messages: List<Message>) {
        coEvery { repository.getConversation(conversation.id) } returns conversation
        coEvery { repository.getMessages(conversation.id) } returns messages
    }

    private fun conversation(
        isArchived: Boolean = false,
        isEphemeral: Boolean = false,
        parentId: String? = null
    ) = Conversation(
        id = "c",
        title = "New chat",
        providerId = "p",
        modelName = "m",
        isArchived = isArchived,
        isEphemeral = isEphemeral,
        parentId = parentId
    )

    private fun messages(vararg exchanges: Pair<String, String>): List<Message> = exchanges.flatMap { (user, reply) ->
        listOf(
            Message(conversationId = "c", role = MessageRole.USER, content = user),
            Message(conversationId = "c", role = MessageRole.ASSISTANT, content = reply)
        )
    }
}
