package com.materialchat.ui.screens.chat

import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "1/2" switcher belongs to the answer that was redone, wherever each chat went afterwards. */
class AnswerVersionsTest {
    private val original = Conversation(id = "original", title = "Chat", providerId = "p", modelName = "model-a")
    private val redone = Conversation(
        id = "redone", title = "Chat", providerId = "p", modelName = "model-b", parentId = original.id, branchSourceMessageId = "q1"
    )
    private val q1 = message("q1", original.id, MessageRole.USER, at = 1)
    private val a1 = message("a1", original.id, MessageRole.ASSISTANT, at = 2)
    private val q2 = message("q2", original.id, MessageRole.USER, at = 3)
    private val a2 = message("a2", original.id, MessageRole.ASSISTANT, at = 4)
    // A branch holds a copy of the question: another id, the same time.
    private val q1Copy = message("q1-copy", redone.id, MessageRole.USER, at = 1)
    private val a1b = message("a1b", redone.id, MessageRole.ASSISTANT, at = 5)
    private val q3 = message("q3", redone.id, MessageRole.USER, at = 6)
    private val a3 = message("a3", redone.id, MessageRole.ASSISTANT, at = 7)

    @Test
    fun `the original keeps its switcher after a follow-up question`() = runTest {
        val messages = listOf(q1, a1, q2, a2)
        val versions = versions(original, messages, listOf(redone))

        assertEquals(setOf("q1"), versions.keys)
        assertEquals(SiblingInfo(0, 2, listOf(SiblingEntry("original", "model-a"), SiblingEntry("redone", "model-b"))), versions["q1"])
        assertEquals("the switcher sits under the first answer", versions["q1"], versions[answeredQuestionId(messages, 1)])
        assertNull("and not under the follow-up", versions[answeredQuestionId(messages, 3)])
    }

    @Test
    fun `the redone chat keeps its switcher after a follow-up question`() = runTest {
        val messages = listOf(q1Copy, a1b, q3, a3)
        val versions = versions(redone, messages, listOf(redone))

        assertEquals(setOf("q1-copy"), versions.keys)
        assertEquals(1, versions["q1-copy"]?.currentIndex)
        assertNull(versions[answeredQuestionId(messages, 3)])
    }

    @Test
    fun `two answers of one chat can each have versions`() = runTest {
        val second = redone.copy(id = "second", modelName = "model-c", branchSourceMessageId = "q2")
        val versions = versions(original, listOf(q1, a1, q2, a2), listOf(redone, second))

        assertEquals(listOf("original", "redone"), versions["q1"]?.siblings?.map { it.conversationId })
        assertEquals(listOf("original", "second"), versions["q2"]?.siblings?.map { it.conversationId })
    }

    @Test
    fun `a chat without redone answers has no switcher`() = runTest {
        val plainBranch = Conversation(id = "plain", title = "Chat", providerId = "p", modelName = "model-a", parentId = original.id)
        assertTrue(versions(plainBranch, listOf(q1Copy, a1b), listOf(redone)).isEmpty())
        assertTrue(versions(original, listOf(q1, a1), emptyList()).isEmpty())
    }

    @Test
    fun `only the last reply to a question carries the switcher`() {
        val partial = message("a1-old", original.id, MessageRole.ASSISTANT, at = 2)
        val messages = listOf(q1, partial, a1)
        assertNull(answeredQuestionId(messages, 0))
        assertNull(answeredQuestionId(messages, 1))
        assertEquals("q1", answeredQuestionId(messages, 2))
    }

    private suspend fun versions(chat: Conversation, messages: List<Message>, branches: List<Conversation>) =
        findAnswerVersions(
            conversation = chat,
            messages = messages,
            redoBranches = branches,
            getMessage = { id -> listOf(q1, a1, q2, a2).find { it.id == id } },
            getConversation = { id -> listOf(original, redone).find { it.id == id } }
        )

    private fun message(id: String, chat: String, role: MessageRole, at: Long) =
        Message(id = id, conversationId = chat, role = role, content = id, createdAt = at)
}
