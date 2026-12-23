package com.materialchat.domain.usecase

import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.repository.ConversationRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What a new branch copies, and which answers count as versions of each other. */
class BranchConversationUseCaseTest {
    private val repository = mockk<ConversationRepository>(relaxed = true)
    private val created = mutableListOf<Conversation>()
    private val copied = mutableListOf<Message>()
    private val original = Conversation(id = "original", title = "Chat", providerId = "p", modelName = "a")
    private val redone = Conversation(
        id = "redone", title = "Chat", providerId = "p", modelName = "b", parentId = "original", branchSourceMessageId = "q1"
    )
    private val branch = BranchConversationUseCase(repository)
    private val redo = RedoWithModelUseCase(repository, branch)

    @Before
    fun setUp() {
        coEvery { repository.createConversation(capture(created)) } answers { firstArg<Conversation>().id }
        coEvery { repository.addMessage(capture(copied)) } answers { firstArg<Message>().id }
        coEvery { repository.getConversation("original") } returns original
        coEvery { repository.getConversation("redone") } returns redone
        val q1 = message("q1", "original", MessageRole.USER, 1)
        coEvery { repository.getMessage("q1") } returns q1
        coEvery { repository.getMessages("original") } returns listOf(q1, message("a1", "original", MessageRole.ASSISTANT, 2))
        coEvery { repository.getMessages("redone") } returns listOf(
            message("q1-copy", "redone", MessageRole.USER, 1),
            message("a1b", "redone", MessageRole.ASSISTANT, 3),
            message("q2", "redone", MessageRole.USER, 4),
            message("a2", "redone", MessageRole.ASSISTANT, 5)
        )
    }

    @Test
    fun `editing the first message starts from an empty branch`() = runTest {
        branch("original", upToMessageId = null)

        assertEquals("original", created.single().parentId)
        assertTrue(copied.isEmpty())
    }

    @Test
    fun `a plain branch of a redone chat is not another version of its answer`() = runTest {
        branch("redone", upToMessageId = "a1b")

        assertNull(created.single().branchSourceMessageId)
    }

    @Test
    fun `redoing a redone answer makes a third version of the same answer`() = runTest {
        redo("redone", "a1b", "c")

        assertEquals("q1", created.single().branchSourceMessageId)
    }

    @Test
    fun `redoing a later answer starts versions of that answer`() = runTest {
        redo("redone", "a2", "c")

        assertEquals("q2", created.single().branchSourceMessageId)
    }

    private fun message(id: String, chat: String, role: MessageRole, at: Long) =
        Message(id = id, conversationId = chat, role = role, content = id, createdAt = at)
}
