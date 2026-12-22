package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.util.TaskModelAssignmentCodec
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/** A title is only ever replaced by a better one: never by a fallback, never by a late automatic one. */
class GenerateConversationTitleUseCaseTest {
    private var answer: Result<String> = Result.success("")
    private val chat = object : ChatRepository by mockk<ChatRepository>() {
        override suspend fun generateSimpleCompletion(
            provider: Provider,
            prompt: String,
            model: String,
            systemPrompt: String?,
            reasoningEffort: ReasoningEffort
        ) = answer
    }
    private val conversations = mockk<ConversationRepository>(relaxed = true)
    private val providers = mockk<ProviderRepository>()
    private val preferences = mockk<AppPreferences>()
    private val generateTitle = GenerateConversationTitleUseCase(chat, conversations, providers, mockk(), preferences)

    @Before
    fun setUp() {
        every { preferences.titleGenerationModel } returns flowOf(TaskModelAssignmentCodec.chatModel())
        coEvery { conversations.getConversation("c") } returns
            Conversation(id = "c", title = "Trip to Lisbon", providerId = "p", modelName = "m")
        coEvery { providers.getProvider("p") } returns Provider.openAiTemplate()
        // What the database answers for a chat that already has a name.
        coEvery { conversations.nameUntitledConversation(any(), any(), any()) } returns false
    }

    @Test
    fun `asking for a new title while offline keeps the old one and reports the failure`() = runTest {
        answer = Result.failure(IOException("offline"))
        assertTrue(generateTitle("c", "question", "answer", replaceExisting = true).isFailure)
        coVerify(exactly = 0) { conversations.updateConversationTitle(any(), any()) }
        coVerify(exactly = 0) { conversations.updateConversationTitleAndIcon(any(), any(), any()) }
    }

    @Test
    fun `a deleted provider keeps the old title`() = runTest {
        coEvery { providers.getProvider("p") } returns null
        assertTrue(generateTitle("c", "question", "answer", replaceExisting = true).isFailure)
        coVerify(exactly = 0) { conversations.updateConversationTitle(any(), any()) }
    }

    @Test
    fun `asking for a new title replaces the old one`() = runTest {
        answer = Result.success("Portugal In Spring")
        assertEquals("Portugal In Spring", generateTitle("c", "question", "answer", replaceExisting = true).getOrThrow())
        coVerify(exactly = 1) { conversations.updateConversationTitleAndIcon("c", "Portugal In Spring", any()) }
    }

    @Test
    fun `a name typed while a new title is being written wins`() = runTest {
        answer = Result.success("Portugal In Spring")
        coEvery { conversations.getConversation("c") } returnsMany listOf("Trip to Lisbon", "My own name").map {
            Conversation(id = "c", title = it, providerId = "p", modelName = "m")
        }
        assertTrue(generateTitle("c", "question", "answer", replaceExisting = true).isFailure)
        coVerify(exactly = 0) { conversations.updateConversationTitleAndIcon(any(), any(), any()) }
        coVerify(exactly = 0) { conversations.updateConversationTitleGenerationMetadata(any(), any(), any(), any()) }
    }

    @Test
    fun `an automatic title does not replace a name typed in the meantime`() = runTest {
        answer = Result.success("Portugal In Spring")
        assertTrue(generateTitle("c", "question", "answer").isFailure)
        coVerify(exactly = 0) { conversations.updateConversationTitleAndIcon(any(), any(), any()) }
        coVerify(exactly = 0) { conversations.updateConversationTitleGenerationMetadata(any(), any(), any(), any()) }
    }
}
