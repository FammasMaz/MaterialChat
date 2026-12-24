package com.materialchat.ui.screens.chat

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderHttpException
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.usecase.BranchConversationUseCase
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import com.materialchat.domain.usecase.RegenerateResponseUseCase
import com.materialchat.domain.usecase.SendMessageUseCase
import com.materialchat.ui.navigation.Screen
import com.materialchat.ui.screens.chat.components.ChatErrorCopy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Streaming / cancel / error coherence at the view-model seam (W6 chat part 4): the bubble,
 * action row, composer, masthead pulse and scroll FAB all read `streamingState` (through
 * `isStreaming`) and the one `ShowSnackbar` per failure, so these transitions are what the
 * surfaces agree on.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelStreamingCoherenceTest {
    private val conversation = Conversation(
        id = "conversation", title = "Saved chat", providerId = "provider", modelName = "model"
    )
    private val user = Message(id = "u1", conversationId = conversation.id, role = MessageRole.USER, content = "question")
    private val assistant = Message(id = "a1", conversationId = conversation.id, role = MessageRole.ASSISTANT, content = "answer")
    /** A reply whose stream delivered thinking tokens and nothing else (W8 chat part 4). */
    private val thinkingOnly = Message(
        id = "a2", conversationId = conversation.id, role = MessageRole.ASSISTANT,
        content = "", thinkingContent = "reasoning so far", isStreaming = true
    )
    private val conversations = MutableStateFlow<Conversation?>(conversation)
    private val messages = MutableStateFlow(listOf(user, assistant))
    private val repository = mockk<ConversationRepository>(relaxed = true)
    private val providers = mockk<ManageProvidersUseCase>(relaxed = true)
    private val preferences = mockk<AppPreferences>(relaxUnitFun = true)
    // Unit-returning calls (`cancel(conversationId)` from Stop) need no answer; the streams do.
    private val send = mockk<SendMessageUseCase>(relaxUnitFun = true)
    private val regenerate = mockk<RegenerateResponseUseCase>(relaxUnitFun = true)
    private val branch = mockk<BranchConversationUseCase>(relaxed = true)
    private val context = mockk<Context>(relaxed = true)
    private val store = ViewModelStore()

    /** A reply that starts and then stays open until Stop cancels it. */
    private val openStream = flow<StreamingState> {
        emit(StreamingState.Streaming(content = "", thinkingContent = null, messageId = "a2"))
        awaitCancellation()
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `a picker left open when streaming starts cannot change the active model`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns openStream
        val (viewModel, events) = createViewModel()
        viewModel.regenerateResponse()
        runCurrent()
        assertTrue(state(viewModel).isStreaming)
        viewModel.changeModel(AiModel("other", providerId = "provider"))
        runCurrent()
        assertEquals(conversation.modelName, state(viewModel).modelName)
        assertTrue(events.none { it is ChatEvent.ModelChanged })
        viewModel.cancelStreaming()
        runCurrent()
    }

    @Test
    fun `Stop during regenerate returns to Idle with no errored state and no snackbar`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns openStream
        val (viewModel, events) = createViewModel()

        viewModel.regenerateResponse()
        runCurrent()
        assertTrue(state(viewModel).isStreaming)

        viewModel.cancelStreaming()
        runCurrent()

        assertEquals(StreamingState.Idle, state(viewModel).streamingState)
        assertTrue("no snackbar for a user Stop: $events", events.none { it is ChatEvent.ShowSnackbar })
    }

    @Test
    fun `a failed regenerate raises exactly one classified snackbar and types the error`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns flow {
            throw ProviderHttpException(429, "raw provider body")
        }
        val (viewModel, events) = createViewModel()

        viewModel.regenerateResponse()
        runCurrent()

        val error = state(viewModel).streamingState as StreamingState.Error
        assertEquals(429, error.httpStatus)
        assertEquals(ChatErrorCopy.RATE_LIMITED, ChatErrorCopy.notice(error))
        val snackbars = events.filterIsInstance<ChatEvent.ShowSnackbar>()
        assertEquals("one snackbar, the class line: $snackbars", listOf(ChatErrorCopy.RATE_LIMITED), snackbars.map { it.message })
    }

    @Test
    fun `a failed edit-and-resend hands the edited text back and raises one classified line`() = runTest {
        val followUp = Message(id = "u2", conversationId = conversation.id, role = MessageRole.USER, content = "second question")
        messages.value = listOf(user, assistant, followUp)
        coEvery { branch(any(), any(), any()) } throws IllegalStateException("Source conversation not found")
        val (viewModel, events) = createViewModel()

        viewModel.startEditingMessage(followUp.id)
        viewModel.updateEditingText("second question, edited")
        viewModel.submitEditedMessage()
        runCurrent()

        val state = state(viewModel)
        assertEquals("the editor reopens on the same message", followUp.id, state.editingMessageId)
        assertEquals("second question, edited", state.editingText)
        assertTrue("no navigation on a failed branch: $events", events.none { it is ChatEvent.NavigateToBranch })
        val snackbars = events.filterIsInstance<ChatEvent.ShowSnackbar>().map { it.message }
        assertEquals(listOf(ChatErrorCopy.COULD_NOT_RESEND_EDIT), snackbars)
        assertTrue(snackbars.none { it.contains("Source conversation") })
    }

    @Test
    fun `a failed branch with a typed status shows the class line and never the exception text`() = runTest {
        coEvery { branch(any(), any(), any()) } throws ProviderHttpException(503, "upstream body")
        val (viewModel, events) = createViewModel()

        viewModel.branchFromMessage(assistant.id)
        runCurrent()

        assertEquals(
            listOf(ChatErrorCopy.SERVER_ERROR),
            events.filterIsInstance<ChatEvent.ShowSnackbar>().map { it.message }
        )
        assertTrue(events.none { it is ChatEvent.NavigateToBranch })
    }

    @Test
    fun `editing cannot start while a reply is streaming`() = runTest {
        every { send(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns openStream
        val (viewModel, _) = createViewModel()
        viewModel.updateInputText("follow-up")
        viewModel.sendMessage()
        runCurrent()
        assertTrue(state(viewModel).isStreaming)

        viewModel.startEditingMessage(user.id)
        runCurrent()

        assertNull(state(viewModel).editingMessageId)
    }

    @Test
    fun `submitting an edit opened before a stream keeps the draft and notices`() = runTest {
        every { send(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns openStream
        val (viewModel, events) = createViewModel()
        viewModel.startEditingMessage(user.id)
        viewModel.updateEditingText("edited question")
        viewModel.updateInputText("follow-up")
        viewModel.sendMessage()
        runCurrent()
        assertTrue(state(viewModel).isStreaming)

        viewModel.submitEditedMessage()
        runCurrent()

        assertEquals(user.id, state(viewModel).editingMessageId)
        assertEquals("edited question", state(viewModel).editingText)
        assertEquals(
            listOf(EDIT_WHILE_STREAMING_NOTICE),
            events.filterIsInstance<ChatEvent.ShowSnackbar>().map { it.message }
        )
        assertTrue(events.none { it is ChatEvent.NavigateToBranch })
    }

    @Test
    fun `Stop on a reply that holds only thinking leaves a cancelled reply, not a failed one`() = runTest {
        every { send(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns openStream
        val (viewModel, events) = createViewModel()
        viewModel.updateInputText("follow-up")
        viewModel.sendMessage()
        runCurrent()
        messages.value = listOf(user, assistant, thinkingOnly)
        runCurrent()
        assertTrue(state(viewModel).isStreaming)

        viewModel.cancelStreaming()
        runCurrent()
        // The use case's Room write (isStreaming = false) lands after the Stop.
        messages.value = listOf(user, assistant, thinkingOnly.copy(isStreaming = false))
        runCurrent()

        val item = state(viewModel).messages.last()
        assertEquals(thinkingOnly.id, item.message.id)
        assertFalse(item.message.isStreaming)
        assertFalse("a Stop is a cancelled reply, never a failed one: $item", item.isErrored)
        assertEquals(StreamingState.Idle, state(viewModel).streamingState)
        assertTrue("no snackbar for a user Stop: $events", events.none { it is ChatEvent.ShowSnackbar })
    }

    @Test
    fun `a reply that failed after only thinking is errored whichever of the Room write and the error lands last`() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        every { send(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns flow {
            emit(StreamingState.Streaming(content = "", thinkingContent = thinkingOnly.thinkingContent, messageId = thinkingOnly.id))
            firstGate.await()
            throw ProviderHttpException(503, "raw provider body")
        }
        val (viewModel, events) = createViewModel()

        // Order A: the error lands while Room still marks the reply streaming, the write follows.
        viewModel.updateInputText("follow-up")
        viewModel.sendMessage()
        runCurrent()
        messages.value = listOf(user, assistant, thinkingOnly)
        runCurrent()
        firstGate.complete(Unit)
        runCurrent()
        assertTrue(state(viewModel).streamingState is StreamingState.Error)
        messages.value = listOf(user, assistant, thinkingOnly.copy(isStreaming = false))
        runCurrent()
        val afterWrite = state(viewModel).messages.last()
        assertEquals(thinkingOnly.id, afterWrite.message.id)
        assertTrue("errored once the write lands: $afterWrite", afterWrite.isErrored)
        assertFalse("the older reply never turns red", state(viewModel).messages.first { it.message.id == assistant.id }.isErrored)

        // Order B: Room already holds the stopped reply when the error lands (the use case
        // writes isStreaming = false before it emits the Error, so this is the production order).
        val gate = CompletableDeferred<Unit>()
        val second = thinkingOnly.copy(id = "a3")
        every { send(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns flow {
            emit(StreamingState.Streaming(content = "", thinkingContent = second.thinkingContent, messageId = second.id))
            gate.await()
            throw ProviderHttpException(503, "raw provider body")
        }
        viewModel.updateInputText("again")
        viewModel.sendMessage()
        runCurrent()
        assertTrue(state(viewModel).isStreaming)
        messages.value = listOf(user, assistant, thinkingOnly.copy(isStreaming = false), second.copy(isStreaming = false))
        runCurrent()
        assertFalse("not errored while the stream is still open", state(viewModel).messages.last().isErrored)
        gate.complete(Unit)
        runCurrent()
        val afterError = state(viewModel).messages.last()
        assertEquals(second.id, afterError.message.id)
        assertTrue("errored once the error lands: $afterError", afterError.isErrored)

        val snackbars = events.filterIsInstance<ChatEvent.ShowSnackbar>().map { it.message }
        assertEquals(listOf(ChatErrorCopy.SERVER_ERROR, ChatErrorCopy.SERVER_ERROR), snackbars)
    }

    @Test
    fun `a reply still arriving when the chat is opened again can be stopped and blocks a second send`() = runTest {
        val arriving = thinkingOnly.copy(content = "half a rep")
        messages.value = listOf(user, assistant, arriving)
        val (viewModel, _) = createViewModel()
        viewModel.updateInputText("another question")

        assertTrue("the composer must offer Stop", state(viewModel).isStreaming)
        assertFalse(state(viewModel).canSend)

        viewModel.cancelStreaming()
        runCurrent()

        assertFalse(state(viewModel).isStreaming)
        assertEquals("half a rep", state(viewModel).messages.last().message.content)
        coVerify { repository.setMessageStreaming(arriving.id, false) }
    }

    @Test
    fun `a stopped reply does not start arriving again when an older save comes in`() = runTest {
        val arriving = thinkingOnly.copy(content = "half a rep")
        messages.value = listOf(user, assistant, arriving)
        val (viewModel, _) = createViewModel()

        viewModel.cancelStreaming()
        messages.value = listOf(user, assistant, arriving.copy(content = "half a reply"))
        runCurrent()

        assertFalse(state(viewModel).isStreaming)
    }

    @Test
    fun `answering an unanswered question keeps the answer above it on screen`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns openStream
        val followUp = Message(id = "u2", conversationId = conversation.id, role = MessageRole.USER, content = "edited question")
        messages.value = listOf(user, assistant, followUp)
        val (viewModel, _) = createViewModel()

        viewModel.regenerateResponse()
        runCurrent()
        assertEquals(listOf("u1", "a1", "u2"), shownIds(viewModel))

        messages.value = listOf(user, assistant, followUp, thinkingOnly)
        runCurrent()
        assertEquals(listOf("u1", "a1", "u2", "a2"), shownIds(viewModel))
    }

    @Test
    fun `stopping a regenerate before anything was saved brings the old answer back`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns openStream
        val (viewModel, _) = createViewModel()

        viewModel.regenerateResponse()
        runCurrent()
        assertEquals("the old answer leaves at once", listOf("u1"), shownIds(viewModel))

        viewModel.cancelStreaming()
        runCurrent()
        assertEquals(listOf("u1", "a1"), shownIds(viewModel))
    }

    @Test
    fun `opening a chat during a regenerate shows only the new answer`() = runTest {
        messages.value = listOf(user, assistant, thinkingOnly)
        val (viewModel, _) = createViewModel()

        assertEquals(listOf("u1", "a2"), shownIds(viewModel))
    }

    @Test
    fun `the first message can be edited`() = runTest {
        coEvery { branch(any(), any(), any()) } returns "edited chat"
        val (viewModel, events) = createViewModel()

        viewModel.startEditingMessage(user.id)
        viewModel.updateEditingText("better question")
        viewModel.submitEditedMessage()
        runCurrent()

        coVerify { branch(conversation.id, null, null) }
        coVerify { repository.addMessage(match { it.conversationId == "edited chat" && it.content == "better question" }) }
        assertEquals(listOf("edited chat"), events.filterIsInstance<ChatEvent.NavigateToBranch>().map { it.conversationId })
    }

    @Test
    fun `a branch can be made while a reply arrives`() = runTest {
        coEvery { branch(any(), any(), any()) } returns "copy"
        messages.value = listOf(user, assistant, user.copy(id = "u2"), thinkingOnly)
        val (viewModel, events) = createViewModel()

        viewModel.branchFromMessage(assistant.id)
        runCurrent()

        assertEquals(listOf("copy"), events.filterIsInstance<ChatEvent.NavigateToBranch>().map { it.conversationId })
    }

    @Test
    fun `an edited question is answered once, also after Android closed the app`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns openStream
        val handle = SavedStateHandle(
            mapOf(Screen.Chat.ARG_CONVERSATION_ID to conversation.id, Screen.Chat.ARG_AUTO_SEND to true)
        )
        messages.value = listOf(user)
        createViewModel(handle)
        verify(exactly = 1) { regenerate(any(), any(), any(), any(), any()) }

        messages.value = listOf(user, assistant)
        createViewModel(handle)
        verify(exactly = 1) { regenerate(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `unsent text and an open edit survive a restart of the app`() = runTest {
        val handle = SavedStateHandle(mapOf(Screen.Chat.ARG_CONVERSATION_ID to conversation.id))
        val (before, _) = createViewModel(handle)
        before.updateInputText("a long question")
        before.startEditingMessage(user.id)
        before.updateEditingText("half an edit")
        runCurrent()

        val (after, _) = createViewModel(handle)

        assertEquals("a long question", state(after).inputText)
        assertEquals(user.id, state(after).editingMessageId)
        assertEquals("half an edit", state(after).editingText)
    }

    @Test
    fun `an answer that arrives while its chat is not on screen is marked as new until the chat opens`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns
            flowOf(StreamingState.Completed(finalContent = "done", messageId = "a2"))
        val (viewModel, _) = createViewModel()

        viewModel.regenerateResponse()
        runCurrent()
        coVerify(exactly = 1) { repository.setConversationUnread(conversation.id, true) }
        coVerify(exactly = 0) { repository.setConversationUnread(conversation.id, false) }

        viewModel.onScreenShown()
        runCurrent()
        coVerify(exactly = 1) { repository.setConversationUnread(conversation.id, false) }
        viewModel.onScreenHidden()
    }

    @Test
    fun `an answer the user watches arrive is not marked as new`() = runTest {
        every { regenerate(any(), any(), any(), any(), any()) } returns
            flowOf(StreamingState.Completed(finalContent = "done", messageId = "a2"))
        val (viewModel, _) = createViewModel()
        viewModel.onScreenShown()

        viewModel.regenerateResponse()
        runCurrent()
        coVerify(exactly = 0) { repository.setConversationUnread(any(), true) }
        viewModel.onScreenHidden()
    }

    private fun shownIds(viewModel: ChatViewModel) = state(viewModel).messages.map { it.message.id }

    private fun TestScope.createViewModel(
        handle: SavedStateHandle = SavedStateHandle(mapOf(Screen.Chat.ARG_CONVERSATION_ID to conversation.id))
    ): Pair<ChatViewModel, List<ChatEvent>> {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        coEvery { repository.getConversation(conversation.id) } returns conversation
        coEvery { repository.getMessages(conversation.id) } answers { messages.value }
        every { repository.observeConversation(conversation.id) } returns conversations
        every { repository.observeMessages(conversation.id) } returns messages
        every { providers.observeProviders() } returns flowOf(listOf(Provider(
            id = "provider", name = "Test", type = ProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://unused.invalid", defaultModel = "model", requiresApiKey = false
        )))
        every { preferences.systemPrompt } returns flowOf(AppPreferences.DEFAULT_SYSTEM_PROMPT)
        every { preferences.hapticsEnabled } returns flowOf(true)
        every { preferences.chatHapticsEnabled } returns flowOf(true)
        every { preferences.reasoningEffort } returns flowOf(ReasoningEffort.HIGH)
        every { preferences.beautifulModelNamesEnabled } returns flowOf(true)
        every { preferences.alwaysShowThinking } returns flowOf(false)
        every { preferences.showTokenCounter } returns flowOf(true)
        every { preferences.webSearchEnabled } returns flowOf(false)
        every { preferences.webSearchProvider } returns flowOf("EXA")
        every { preferences.searxngBaseUrl } returns flowOf("https://unused.invalid")
        every { preferences.webSearchMaxResults } returns flowOf(5)
        every { preferences.rememberLastModel } returns flowOf(false)
        val viewModel = ChatViewModel(
            savedStateHandle = handle,
            getConversationsUseCase = GetConversationsUseCase(repository),
            sendMessageUseCase = send,
            regenerateResponseUseCase = regenerate,
            exportConversationUseCase = mockk(relaxed = true),
            conversationRepository = repository,
            branchConversationUseCase = branch,
            redoWithModelUseCase = mockk(relaxed = true),
            manageBookmarksUseCase = mockk(relaxed = true),
            runFusionUseCase = mockk(relaxed = true),
            chatVs = mockk(relaxed = true) { every { observe(any()) } returns flowOf(null) },
            getRecentModels = mockk { coEvery { this@mockk.invoke() } returns emptyList() },
            manageProvidersUseCase = providers,
            managePersonasUseCase = mockk(relaxed = true),
            appPreferences = preferences,
            encryptedPreferences = mockk(relaxed = true),
            appNotificationManager = mockk(relaxed = true),
            ioDispatcher = dispatcher,
            applicationScope = backgroundScope,
            appContext = context
        )
        store.put("chat", viewModel)
        val events = mutableListOf<ChatEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }
        runCurrent()
        assertTrue(viewModel.uiState.value is ChatUiState.Success)
        return viewModel to events
    }

    private fun state(viewModel: ChatViewModel): ChatUiState.Success = viewModel.uiState.value as ChatUiState.Success
}
