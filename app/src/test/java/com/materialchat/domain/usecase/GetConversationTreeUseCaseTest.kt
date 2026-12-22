package com.materialchat.domain.usecase

import com.materialchat.domain.model.Conversation
import com.materialchat.domain.repository.ConversationRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GetConversationTreeUseCaseTest {
    private val repository = mockk<ConversationRepository>()

    @Test
    fun `the tree counts messages without loading them`() = runTest {
        val root = Conversation(id = "root", title = "Root", providerId = "p", modelName = "m")
        val branch = Conversation(id = "branch", title = "Branch", providerId = "p", modelName = "m", parentId = "root")
        coEvery { repository.getConversation("root") } returns root
        coEvery { repository.getConversation("branch") } returns branch
        coEvery { repository.getBranches("root") } returns listOf(branch)
        coEvery { repository.getBranches("branch") } returns emptyList()
        coEvery { repository.getMessageCount("root") } returns 12
        coEvery { repository.getMessageCount("branch") } returns 3

        val tree = GetConversationTreeUseCase(repository)("branch")!!

        assertEquals("root" to 12, tree.id to tree.messageCount)
        assertEquals(listOf("branch" to 3), tree.children.map { it.id to it.messageCount })
        assertTrue(tree.children.single().isCurrentConversation)
        coVerify(exactly = 0) { repository.getMessages(any()) }
    }
}
