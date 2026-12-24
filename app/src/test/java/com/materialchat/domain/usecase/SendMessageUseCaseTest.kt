package com.materialchat.domain.usecase

import android.content.Context
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.model.WebSearchConfig
import com.materialchat.domain.model.WebSearchMetadata
import com.materialchat.domain.model.WebSearchProvider
import com.materialchat.domain.model.WebSearchResult
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.LocalModelRepository
import com.materialchat.domain.repository.PersonaRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.repository.WebSearchRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [SendMessageUseCase].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SendMessageUseCaseTest {

    private lateinit var chatRepository: ChatRepository
    private lateinit var conversationRepository: ConversationRepository
    private lateinit var providerRepository: ProviderRepository
    private lateinit var personaRepository: PersonaRepository
    private lateinit var webSearchRepository: WebSearchRepository
    private lateinit var localModelRepository: LocalModelRepository
    private lateinit var appPreferences: AppPreferences
    private lateinit var generateConversationTitleUseCase: GenerateConversationTitleUseCase
    private lateinit var recallMemoriesUseCase: RecallMemoriesUseCase
    private lateinit var extractMemoriesUseCase: ExtractMemoriesUseCase
    private lateinit var applicationScope: TestScope
    private lateinit var context: Context
    private lateinit var sendMessageUseCase: SendMessageUseCase
    private val chatHistoryMemory = mockk<ChatHistoryMemoryUseCase>(relaxed = true).also {
        coEvery { it.buildPromptSection(any(), any(), any(), any()) } returns null
    }

    private val testProvider = Provider(
        id = "provider-1",
        name = "Test Provider",
        type = ProviderType.OPENAI_COMPATIBLE,
        baseUrl = "https://api.test.com",
        defaultModel = "test-model",
        requiresApiKey = true,
        isActive = true
    )

    private val testConversation = Conversation(
        id = "conv-1",
        title = Conversation.generateDefaultTitle(),
        providerId = "provider-1",
        modelName = "test-model",
        createdAt = 1000L,
        updatedAt = 2000L
    )

    @Before
    fun setup() {
        chatRepository = mockk(relaxUnitFun = true)
        conversationRepository = mockk(relaxUnitFun = true)
        providerRepository = mockk()
        personaRepository = mockk()
        webSearchRepository = mockk()
        localModelRepository = mockk()
        appPreferences = mockk()
        generateConversationTitleUseCase = mockk()
        recallMemoriesUseCase = mockk()
        extractMemoriesUseCase = mockk()
        applicationScope = TestScope()
        context = mockk(relaxed = true)

        every { appPreferences.aiGeneratedTitlesEnabled } returns flowOf(false)
        every { appPreferences.defaultImageGenerationModel } returns flowOf(AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL)
        every { appPreferences.defaultImageOutputFormat } returns flowOf("png")
        every { appPreferences.titleGenerationModel } returns flowOf("")
        every { appPreferences.preferOnDeviceTitleModel } returns flowOf(true)

        sendMessageUseCase = SendMessageUseCase(
            chatRepository = chatRepository,
            conversationRepository = conversationRepository,
            providerRepository = providerRepository,
            personaRepository = personaRepository,
            webSearchRepository = webSearchRepository,
            localModelRepository = localModelRepository,
            appPreferences = appPreferences,
            generateConversationTitleUseCase = generateConversationTitleUseCase,
            recallMemoriesUseCase = recallMemoriesUseCase,
            extractMemoriesUseCase = extractMemoriesUseCase,
            autoArchiveConnectionChecks = mockk(relaxed = true),
            chatHistoryMemory = chatHistoryMemory,
            applicationScope = applicationScope,
            context = context
        )
    }

    @Test
    fun `invoke - emits Starting state first`() = runTest {
        setupSuccessfulFlow()

        val results = invokeUseCase().toList()

        assertTrue(results.first() is StreamingState.Starting)
    }

    @Test
    fun `invoke - saves user message and assistant placeholder`() = runTest {
        setupSuccessfulFlow()
        val capturedMessages = mutableListOf<Message>()
        coEvery { conversationRepository.addMessage(capture(capturedMessages)) } returnsMany listOf("msg-user", "msg-assistant")

        invokeUseCase(userContent = "Hello there!").toList()

        assertEquals(2, capturedMessages.size)
        val userMessage = capturedMessages[0]
        assertEquals(MessageRole.USER, userMessage.role)
        assertEquals("Hello there!", userMessage.content)
        assertEquals("conv-1", userMessage.conversationId)

        val assistantMessage = capturedMessages[1]
        assertEquals(MessageRole.ASSISTANT, assistantMessage.role)
        assertEquals("", assistantMessage.content)
        assertTrue(assistantMessage.isStreaming)
    }

    @Test
    fun `invoke - appends chat history context to the system prompt`() = runTest {
        setupSuccessfulFlow()
        coEvery { chatHistoryMemory.buildPromptSection(any(), any(), any(), any()) } returns ChatHistorySection(
            profile = "## Preferences\n- Prefers metric units (2026-11-02)",
            recentChats = "- 2026-12-01 · Lisbon trip: planning a March trip",
            now = 0L
        )
        val systemPromptSlot = slot<String>()
        every {
            chatRepository.sendMessage(
                provider = any(),
                messages = any(),
                model = any(),
                reasoningEffort = any(),
                systemPrompt = capture(systemPromptSlot),
                disableTools = any(),
                nativeWebSearch = any(),
                ownerId = any()
            )
        } returns completedFlow("Hello!")

        // "Hello!" (the default) is a connection check, which skips chat history on purpose.
        invokeUseCase(userContent = "Plan my weekend", systemPrompt = "Be helpful.").toList()

        val prompt = systemPromptSlot.captured
        assertTrue(prompt.startsWith("Be helpful."))
        assertTrue(prompt.contains("Prefers metric units"))
        assertTrue(prompt.contains("Lisbon trip: planning a March trip"))
    }

    @Test
    fun `invoke - history citation is hidden from the reply and recorded for the pill`() = runTest {
        setupSuccessfulFlow()
        coEvery { chatHistoryMemory.buildPromptSection(any(), any(), any(), any()) } returns ChatHistorySection(
            profile = "- Prefers metric units (2026-11-02)",
            recentChats = "- [c1] 2026-12-01 · Lisbon trip: planning a March trip",
            now = 0L,
            chats = listOf(com.materialchat.domain.model.ChatDigest("old-chat", "Lisbon trip", 1_764_547_200_000L, listOf("planning a March trip")))
        )
        every {
            chatRepository.sendMessage(any(), any(), any(), any(), any(), any(), any(), any())
        } returns completedFlow("Pack for 18°C in March.\n[[history: c1, profile]]")
        val metadata = mutableListOf<String?>()
        coEvery { conversationRepository.updateMessageMemoryMetadata(any(), captureNullable(metadata)) } returns Unit

        val states = invokeUseCase(userContent = "What should I pack?").toList()

        val completed = states.filterIsInstance<StreamingState.Completed>().single()
        assertEquals("Pack for 18°C in March.", completed.finalContent)
        val saved = kotlinx.serialization.json.Json.decodeFromString<com.materialchat.domain.model.MemoryMessageMetadata>(metadata.last()!!)
        assertEquals(listOf("old-chat"), saved.history.map { it.id })
        assertTrue(saved.profileUsed)
    }

    @Test
    fun `invoke - check-ins and disabled saved memories skip memory and history`() = runTest {
        setupSuccessfulFlow()
        every { appPreferences.referenceSavedMemories } returns flowOf(false)
        invokeUseCase(userContent = "Plan my weekend").toList()
        coVerify(exactly = 0) { recallMemoriesUseCase(any(), any(), any()) }

        every { appPreferences.referenceSavedMemories } returns flowOf(true)
        invokeUseCase(userContent = "u up?").toList()
        coVerify(exactly = 0) { recallMemoriesUseCase(any(), any(), any()) }
        // Only the first (real) message asked for chat history.
        coVerify(exactly = 1) { chatHistoryMemory.buildPromptSection(any(), any(), any(), any()) }
    }

    @Test
    fun `invoke - a chat started without memory never uses or saves memory`() = runTest {
        setupSuccessfulFlow(conversation = testConversation.copy(memoryDisabled = true))
        every { appPreferences.referenceSavedMemories } returns flowOf(true)

        invokeUseCase(userContent = "What do you know about me?").toList()

        coVerify(exactly = 0) { recallMemoriesUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { chatHistoryMemory.buildPromptSection(any(), any(), any(), any()) }
        coVerify(exactly = 0) { extractMemoriesUseCase(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `invoke - sends current conversation to chat repository`() = runTest {
        setupSuccessfulFlow()
        val providerSlot = slot<Provider>()
        val modelSlot = slot<String>()
        val reasoningSlot = slot<ReasoningEffort>()
        val systemPromptSlot = slot<String>()

        every {
            chatRepository.sendMessage(
                provider = capture(providerSlot),
                messages = any(),
                model = capture(modelSlot),
                reasoningEffort = capture(reasoningSlot),
                systemPrompt = capture(systemPromptSlot),
                disableTools = any(),
                nativeWebSearch = any(),
                ownerId = any()
            )
        } returns completedFlow("Hello!")

        invokeUseCase(systemPrompt = "Be helpful.").toList()

        assertEquals(testProvider.id, providerSlot.captured.id)
        assertEquals("test-model", modelSlot.captured)
        assertEquals(ReasoningEffort.HIGH, reasoningSlot.captured)
        assertEquals("Be helpful.", systemPromptSlot.captured)
    }

    @Test
    fun `invoke - updates final content and marks streaming false on completion`() = runTest {
        setupSuccessfulFlow()

        invokeUseCase().toList()

        coVerify { conversationRepository.updateMessageContent("msg-assistant", "Hello!") }
        coVerify { conversationRepository.setMessageStreaming("msg-assistant", false) }
        coVerify { conversationRepository.updateMessageDurations("msg-assistant", null, any()) }
    }

    @Test
    fun `invoke - an image reply stores no text speed and a text reply does`() = runTest {
        coEvery { chatRepository.generateImage(any(), any(), any(), any()) } returns Result.success(
            Attachment(uri = "file:///images/cat.png", mimeType = "image/png")
        )
        setupSuccessfulFlow(
            stream = flowOf(
                StreamingState.Streaming(content = "Hello", messageId = "provider-id"),
                StreamingState.Completed(finalContent = "Hello there, friend", messageId = "provider-id")
            )
        )
        invokeUseCase().toList()
        coVerify(exactly = 1) { conversationRepository.updateGenerationMetrics("msg-assistant", any(), match { it > 0 }) }

        setupSuccessfulFlow(
            stream = flowOf(
                StreamingState.Completed(finalContent = "[[materialchat.generate_image: a cat]]", messageId = "provider-id")
            )
        )
        invokeUseCase(userContent = "draw me a cat").toList()
        coVerify(exactly = 1) { conversationRepository.updateGenerationMetrics(any(), any(), any()) }
    }

    @Test
    fun `invoke - image tool completion keeps the streamed thinking on the saved row`() = runTest {
        // The reasoning is persisted during the stream via updateMessageContentWithThinking;
        // the image-tool branch then rewrites the whole row from the placeholder. Before the
        // fix that whole-row write carried thinkingContent = null and erased the reasoning.
        val thinking = "The user wants a picture of a cat, so I should call the image tool."
        setupSuccessfulFlow(
            stream = flowOf(
                StreamingState.Streaming(content = "", thinkingContent = thinking, messageId = "provider-id"),
                StreamingState.Completed(
                    finalContent = "[[materialchat.generate_image: a tabby cat on a windowsill]]",
                    finalThinkingContent = thinking,
                    messageId = "provider-id"
                )
            )
        )
        coEvery { chatRepository.generateImage(any(), any(), any(), any()) } returns Result.success(
            Attachment(uri = "file:///images/cat.png", mimeType = "image/png")
        )
        val savedRows = mutableListOf<Message>()
        coEvery { conversationRepository.updateMessage(capture(savedRows)) } returns Unit

        invokeUseCase(userContent = "draw me a cat").toList()

        assertEquals(1, savedRows.size)
        val saved = savedRows.single()
        assertEquals("msg-assistant", saved.id)
        assertEquals(thinking, saved.thinkingContent)
        assertEquals(1, saved.attachments.size)
        assertTrue(!saved.isStreaming)
    }

    @Test
    fun `invoke - image tool failure keeps the streamed thinking on the saved row`() = runTest {
        val thinking = "Image tool call needed."
        setupSuccessfulFlow(
            stream = flowOf(
                StreamingState.Completed(
                    finalContent = "[[materialchat.generate_image: a cat]]",
                    finalThinkingContent = thinking,
                    messageId = "provider-id"
                )
            )
        )
        coEvery { chatRepository.generateImage(any(), any(), any(), any()) } returns
            Result.failure(RuntimeException("quota"))
        val savedRows = mutableListOf<Message>()
        coEvery { conversationRepository.updateMessage(capture(savedRows)) } returns Unit

        invokeUseCase(userContent = "draw me a cat").toList()

        assertEquals(thinking, savedRows.single().thinkingContent)
        assertTrue(savedRows.single().content.startsWith("Image generation failed"))
    }

    @Test
    fun `invoke - emits Streaming and Completed states with assistant message id`() = runTest {
        setupSuccessfulFlow()

        val results = invokeUseCase().toList()

        assertTrue(results[0] is StreamingState.Starting)
        val streamingState = results[1] as StreamingState.Streaming
        assertEquals("msg-assistant", streamingState.messageId)
        val completedState = results[2] as StreamingState.Completed
        assertEquals("msg-assistant", completedState.messageId)
    }

    @Test
    fun `invoke - falls back to simple title when AI titles are disabled`() = runTest {
        setupSuccessfulFlow()

        invokeUseCase(userContent = "What is the capital of France?").toList()

        coVerify { conversationRepository.nameUntitledConversation("conv-1", "What is the capital of France?", any()) }
    }

    /** The system prompt of the only request, with titles written by the chat model unless [fromReply] is off. */
    private suspend fun promptOf(answer: String, fromReply: Boolean = true, title: String = "New Chat"): String {
        setupSuccessfulFlow(conversation = testConversation.copy(title = title))
        every { appPreferences.aiGeneratedTitlesEnabled } returns flowOf(true)
        every { appPreferences.titlesFromReply } returns flowOf(fromReply)
        val prompt = slot<String>()
        every {
            chatRepository.sendMessage(any(), any(), any(), any(), capture(prompt), any(), any(), any())
        } returns completedFlow(answer)
        val states = invokeUseCase(userContent = "Which insurance is cheaper?").toList()
        applicationScope.runCurrent()
        assertEquals("The first one.", states.filterIsInstance<StreamingState.Completed>().single().finalContent)
        coVerify { conversationRepository.updateMessageContent("msg-assistant", "The first one.") }
        return prompt.captured
    }

    @Test
    fun `invoke - the first answer names the chat without a second request`() = runTest {
        val prompt = promptOf("The first one.\n[[chat: 🚗 | Car insurance | Comparing two offers]]")

        assertTrue(prompt, prompt.startsWith("System\n\n") && "[[chat:" in prompt)
        coVerify(exactly = 1) { conversationRepository.nameUntitledConversation("conv-1", "Car insurance", "🚗") }
        coVerify(exactly = 1) { conversationRepository.setConversationSummary("conv-1", "Comparing two offers") }
        coVerify(exactly = 1) {
            conversationRepository.updateConversationTitleGenerationMetadata("conv-1", "provider-1", "test-model", any())
        }
        coVerify(exactly = 0) { generateConversationTitleUseCase(any(), any(), any()) }
    }

    @Test
    fun `invoke - an answer that leaves its title out is named by the title model`() = runTest {
        promptOf("The first one.")
        coVerify(exactly = 1) { generateConversationTitleUseCase("conv-1", "Which insurance is cheaper?", "The first one.") }
    }

    @Test
    fun `invoke - with titles from a second request the chat model is not asked`() = runTest {
        assertEquals("System", promptOf("The first one.", fromReply = false))
        coVerify(exactly = 1) { generateConversationTitleUseCase("conv-1", any(), any()) }
    }

    @Test
    fun `invoke - a chat that has a title is not named again`() = runTest {
        assertEquals("System", promptOf("The first one.", title = "My own title"))
        coVerify(exactly = 0) { conversationRepository.nameUntitledConversation(any(), any(), any()) }
        coVerify(exactly = 0) { generateConversationTitleUseCase(any(), any(), any()) }
    }

    @Test
    fun `invoke - does not update title if conversation already has custom title`() = runTest {
        setupSuccessfulFlow(conversation = testConversation.copy(title = "Existing Title"))

        invokeUseCase().toList()

        coVerify(exactly = 0) { conversationRepository.nameUntitledConversation(any(), any(), any()) }
        coVerify(exactly = 0) { generateConversationTitleUseCase(any(), any(), any()) }
    }

    @Test
    fun `invoke - handles error state correctly`() = runTest {
        val error = RuntimeException("Network error")
        setupSuccessfulFlow(
            stream = flowOf(
                StreamingState.Streaming(content = "Par", messageId = "provider-id"),
                StreamingState.Error(error = error, partialContent = "Par", messageId = "provider-id")
            )
        )

        val results = invokeUseCase().toList()

        assertTrue(results.last() is StreamingState.Error)
        coVerify { conversationRepository.updateMessageContent("msg-assistant", "Par") }
        coVerify { conversationRepository.setMessageStreaming("msg-assistant", false) }
    }

    @Test
    fun `invoke - handles cancelled state correctly`() = runTest {
        setupSuccessfulFlow(
            stream = flowOf(
                StreamingState.Streaming(content = "Partial", messageId = "provider-id"),
                StreamingState.Cancelled(partialContent = "Partial", messageId = "provider-id")
            )
        )

        val results = invokeUseCase().toList()

        assertTrue(results.last() is StreamingState.Cancelled)
        coVerify { conversationRepository.updateMessageContent("msg-assistant", "Partial") }
        coVerify { conversationRepository.setMessageStreaming("msg-assistant", false) }
    }

    @Test
    fun `stopping while the empty reply is being saved removes it`() = runTest {
        setupSuccessfulFlow()
        val added = mutableListOf<Message>()
        coEvery { conversationRepository.addMessage(any()) } coAnswers {
            val message = firstArg<Message>()
            added += message
            if (message.role == MessageRole.ASSISTANT) awaitCancellation()
            message.id
        }

        val send = launch { invokeUseCase().collect {} }
        runCurrent()
        send.cancelAndJoin()

        val emptyReply = added.single { it.role == MessageRole.ASSISTANT }
        coVerify(exactly = 1) { conversationRepository.deleteMessage(emptyReply.id) }
    }

    @Test
    fun `stopping before the first word removes the empty reply`() = runTest {
        setupSuccessfulFlow(stream = flow { awaitCancellation() })

        val send = launch { invokeUseCase().collect {} }
        runCurrent()
        send.cancelAndJoin()

        coVerify(exactly = 1) { conversationRepository.deleteMessage("msg-assistant") }
    }

    @Test
    fun `stopping after the first words keeps them`() = runTest {
        setupSuccessfulFlow(stream = flow {
            emit(StreamingState.Streaming(content = "Half an ans", messageId = "provider-id"))
            awaitCancellation()
        })

        val send = launch { invokeUseCase().collect {} }
        runCurrent()
        send.cancelAndJoin()

        coVerify { conversationRepository.updateMessageContent("msg-assistant", "Half an ans") }
        coVerify { conversationRepository.setMessageStreaming("msg-assistant", false) }
        coVerify(exactly = 0) { conversationRepository.deleteMessage(any()) }
    }

    @Test
    fun `invoke - web search injects results, persists sources, and disables provider tools`() = runTest {
        val query = "What changed in Kotlin recently?"
        val messages = listOf(
            Message(
                id = "msg-user",
                conversationId = "conv-1",
                role = MessageRole.USER,
                content = query
            )
        )
        val config = WebSearchConfig(
            isEnabled = true,
            provider = WebSearchProvider.SEARXNG,
            maxResults = 1,
            searxngBaseUrl = "https://search.example.com"
        )
        val metadata = WebSearchMetadata(
            query = query,
            provider = WebSearchProvider.SEARXNG,
            results = listOf(
                WebSearchResult(
                    index = 1,
                    url = "https://kotlinlang.org/news",
                    title = "Kotlin News",
                    snippet = "Kotlin released new tooling updates.",
                    domain = "kotlinlang.org"
                )
            ),
            searchDurationMs = 42L
        )
        val systemPromptSlot = slot<String>()
        val disableToolsSlot = slot<Boolean>()

        setupSuccessfulFlow(messages = messages)
        coEvery { webSearchRepository.search(query, config) } returns Result.success(metadata)
        every {
            chatRepository.sendMessage(
                provider = any(),
                messages = any(),
                model = any(),
                reasoningEffort = any(),
                systemPrompt = capture(systemPromptSlot),
                disableTools = capture(disableToolsSlot),
                nativeWebSearch = any(),
                ownerId = any()
            )
        } returns completedFlow("Kotlin released new tooling updates. [1]")

        invokeUseCase(userContent = query, webSearchConfig = config).toList()

        assertTrue(systemPromptSlot.captured.orEmpty().contains("[MATERIALCHAT_WEB_SEARCH]"))
        assertTrue(systemPromptSlot.captured.orEmpty().contains("Kotlin News"))
        assertTrue(disableToolsSlot.captured)
        coVerify { conversationRepository.updateMessageWebSearchMetadata("msg-assistant", any()) }
    }

    @Test(expected = IllegalStateException::class)
    fun `invoke - throws exception when conversation not found`() = runTest {
        coEvery { conversationRepository.getConversation("conv-invalid") } returns null

        sendMessageUseCase(
            conversationId = "conv-invalid",
            userContent = "Hi",
            systemPrompt = "System",
            reasoningEffort = ReasoningEffort.HIGH
        ).toList()
    }

    @Test(expected = IllegalStateException::class)
    fun `invoke - throws exception when provider not found`() = runTest {
        coEvery { conversationRepository.getConversation("conv-1") } returns testConversation
        coEvery { providerRepository.getProvider("provider-1") } returns null

        invokeUseCase().toList()
    }

    @Test
    fun `cancel - cancels only the owning conversation`() {
        every { chatRepository.cancelStreaming("conv-1") } returns Unit

        sendMessageUseCase.cancel("conv-1")

        verify(exactly = 1) { chatRepository.cancelStreaming("conv-1") }
        verify(exactly = 0) { chatRepository.cancelStreaming("other-conversation") }
    }

    private fun invokeUseCase(
        userContent: String = "Hello!",
        systemPrompt: String = "System",
        webSearchConfig: WebSearchConfig = WebSearchConfig()
    ) = sendMessageUseCase(
        conversationId = "conv-1",
        userContent = userContent,
        systemPrompt = systemPrompt,
        reasoningEffort = ReasoningEffort.HIGH,
        webSearchConfig = webSearchConfig
    )

    private fun setupSuccessfulFlow(
        conversation: Conversation = testConversation,
        messages: List<Message> = listOf(
            Message(
                id = "msg-user",
                conversationId = "conv-1",
                role = MessageRole.USER,
                content = "Hello!"
            )
        ),
        stream: kotlinx.coroutines.flow.Flow<StreamingState> = completedFlow("Hello!")
    ) {
        coEvery { conversationRepository.getConversation("conv-1") } returns conversation
        coEvery { providerRepository.getProvider("provider-1") } returns testProvider
        coEvery { conversationRepository.addMessage(any()) } returnsMany listOf("msg-user", "msg-assistant")
        coEvery { conversationRepository.getMessages("conv-1") } returns messages
        coEvery { conversationRepository.updateMessageContent(any(), any()) } returns Unit
        coEvery { conversationRepository.updateMessageContentWithThinking(any(), any(), any()) } returns Unit
        coEvery { conversationRepository.setMessageStreaming(any(), any()) } returns Unit
        coEvery { conversationRepository.updateMessageDurations(any(), any(), any()) } returns Unit
        coEvery { conversationRepository.nameUntitledConversation(any(), any(), any()) } returns true
        coEvery { conversationRepository.updateMessageWebSearchMetadata(any(), any()) } returns Unit
        coEvery { conversationRepository.updateMessageMemoryMetadata(any(), any()) } returns Unit
        coEvery { generateConversationTitleUseCase(any(), any(), any()) } returns Result.success("Generated Title")
        coEvery { recallMemoriesUseCase(any(), any(), any()) } returns emptyList()
        coEvery { extractMemoriesUseCase(any(), any(), any(), any(), any(), any(), any(), any()) } returns emptyList()
        every {
            chatRepository.sendMessage(
                provider = any(),
                messages = any(),
                model = any(),
                reasoningEffort = any(),
                systemPrompt = any(),
                disableTools = any(),
                nativeWebSearch = any(),
                ownerId = any()
            )
        } returns stream
    }

    private fun completedFlow(content: String) = flowOf(
        StreamingState.Streaming(content = content.take(5), messageId = "provider-id"),
        StreamingState.Completed(finalContent = content, messageId = "provider-id")
    )
}
