package com.materialchat.ui.screens.conversations

import androidx.compose.material3.SnackbarHostState
import app.cash.turbine.test
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.MatchType
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.usecase.CreateConversationUseCase
import com.materialchat.domain.usecase.GenerateConversationTitleUseCase
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import com.materialchat.ui.screens.search.SearchResultUiItem
import com.materialchat.ui.screens.search.SearchUiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Regression coverage for the delete/undo contract on the conversation list.
 *
 * A conversation is hidden while its deletion is pending so the snackbar can
 * offer Undo. Undo must put the row back on screen immediately; previously the
 * id was dropped from the pending set without re-emitting state, so the row
 * stayed invisible until an unrelated database or preference change arrived.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConversationsViewModelTest {

    private val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    private val archived = MutableStateFlow<List<Conversation>>(emptyList())
    private val streamingIds = MutableStateFlow<Set<String>>(emptySet())
    private val providers = MutableStateFlow<List<Provider>>(emptyList())

    private val repository = mockk<ConversationRepository>(relaxed = true)
    private val getConversations = mockk<GetConversationsUseCase>(relaxed = true)
    private val createConversation = mockk<CreateConversationUseCase>(relaxed = true)
    private val manageProviders = mockk<ManageProvidersUseCase>(relaxed = true)
    private val preferences = mockk<AppPreferences>(relaxed = true)
    private val chatSummaries = MutableStateFlow(true)
    private val applicationScope = CoroutineScope(SupervisorJob())

    @Before
    fun setUp() {
        every { getConversations.observeConversations() } returns conversations
        every { repository.observeArchivedConversations() } returns archived
        every { repository.observeStreamingConversationIds() } returns streamingIds
        every { manageProviders.observeProviders() } returns providers
        every { preferences.hapticsEnabled } returns flowOf(true)
        every { preferences.listHapticsEnabled } returns flowOf(true)
        every { preferences.chatSummaries } returns chatSummaries
        coEvery { getConversations.deleteConversation(any()) } returns Unit
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `pending deletion hides the conversation and undo restores it`() = runTest {
        val viewModel = createViewModel()
        val conversation = conversation("keep-me")
        conversations.value = listOf(conversation)
        runCurrent()
        assertEquals(listOf(conversation.id), visible(viewModel))

        viewModel.deleteConversation(conversation)
        runCurrent()
        assertEquals(emptyList<String>(), visible(viewModel))

        viewModel.undoDelete(conversation.id)
        runCurrent()

        assertEquals(listOf(conversation.id), visible(viewModel))
        val state = viewModel.uiState.value as ConversationsUiState.Success
        assertNull("Undo must not leave the deleted row in state", state.deletedConversation)
    }

    @Test
    fun `undo works for as long as the snackbar is on screen`() = runTest {
        val viewModel = createViewModel()
        val conversation = conversation("survivor")
        conversations.value = listOf(conversation)
        runCurrent()

        viewModel.events.test {
            viewModel.deleteConversation(conversation)
            runCurrent()
            val shown = awaitItem() as ConversationsEvent.ShowSnackbar
            // Accessibility settings can keep a snackbar up for minutes.
            advanceTimeBy(120_000)
            coVerify(exactly = 0) { getConversations.deleteConversation(any()) }
            shown.onAction?.invoke()
            shown.onDismissed?.invoke()
            advanceUntilIdle()
            assertEquals("Deletion cancelled", (awaitItem() as ConversationsEvent.ShowSnackbar).message)
        }

        coVerify(exactly = 0) { getConversations.deleteConversation(conversation.id) }
        assertEquals(listOf(conversation.id), visible(viewModel))
    }

    @Test
    fun `deletion commits when the snackbar goes and undo then claims nothing`() = runTest {
        val viewModel = createViewModel()
        val conversation = conversation("gone")
        conversations.value = listOf(conversation, conversation("other"))
        coEvery { getConversations.deleteConversation("gone") } answers {
            conversations.value = conversations.value.filterNot { it.id == "gone" }
        }
        runCurrent()

        viewModel.events.test {
            viewModel.deleteConversation(conversation)
            runCurrent()
            val shown = awaitItem() as ConversationsEvent.ShowSnackbar
            shown.onDismissed?.invoke()
            advanceUntilIdle()
            shown.onAction?.invoke()
            advanceUntilIdle()
            expectNoEvents()
        }

        coVerify(exactly = 1) { getConversations.deleteConversation("gone") }
        assertEquals(listOf("other"), visible(viewModel))
    }

    @Test
    fun `a failed delete brings the chat back and says so`() = runTest {
        val viewModel = createViewModel()
        val conversation = conversation("stuck")
        conversations.value = listOf(conversation)
        coEvery { getConversations.deleteConversation("stuck") } throws IllegalStateException("disk full")
        runCurrent()

        viewModel.events.test {
            viewModel.deleteConversation(conversation)
            runCurrent()
            (awaitItem() as ConversationsEvent.ShowSnackbar).onDismissed?.invoke()
            advanceUntilIdle()
            assertEquals(null, (awaitItem() as ConversationsEvent.ShowSnackbar).actionLabel)
        }
        assertEquals(listOf("stuck"), visible(viewModel))
    }

    @Test
    fun `deleting a chat hides and counts the branches that go with it`() = runTest {
        val viewModel = createViewModel()
        val parent = conversation("parent")
        conversations.value = listOf(
            parent,
            conversation("branch").copy(parentId = "parent"),
            conversation("second-branch").copy(parentId = "parent"),
            conversation("other")
        )
        runCurrent()

        viewModel.events.test {
            viewModel.deleteConversation(parent)
            runCurrent()
            val shown = awaitItem() as ConversationsEvent.ShowSnackbar
            assertEquals("Chat and 2 branches deleted", shown.message)
            val state = viewModel.uiState.value as ConversationsUiState.Success
            assertEquals("branches must not turn into chats", listOf("other"), state.conversationGroups.map { it.parent.conversation.id })

            shown.onAction?.invoke()
            runCurrent()
            cancelAndIgnoreRemainingEvents()
        }
        val state = viewModel.uiState.value as ConversationsUiState.Success
        assertEquals(setOf("parent", "other"), state.conversationGroups.map { it.parent.conversation.id }.toSet())
    }

    @Test
    fun `undo snackbar action restores the conversation`() = runTest {
        val viewModel = createViewModel()
        val conversation = conversation("snackbar")
        conversations.value = listOf(conversation)
        runCurrent()

        viewModel.events.test {
            viewModel.deleteConversation(conversation)
            runCurrent()
            val shown = awaitItem() as ConversationsEvent.ShowSnackbar
            shown.onAction?.invoke()
            runCurrent()
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(listOf(conversation.id), visible(viewModel))
    }

    @Test
    fun `immediate main dispatcher loads on construction without retry`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        conversations.value = listOf(conversation("startup"))
        val viewModel = ConversationsViewModel(
            getConversationsUseCase = getConversations,
            createConversationUseCase = createConversation,
            manageProvidersUseCase = manageProviders,
            conversationRepository = repository,
            appPreferences = preferences,
            generateConversationTitleUseCase = mockk(relaxed = true),
            applicationScope = applicationScope
        )
        runCurrent()
        assertEquals(listOf("startup"), visible(viewModel))
    }

    /** Built inside the test body so the ViewModel shares the test scheduler. */
    @Test
    fun `pinned chats come first and each part keeps its order`() = runTest {
        val viewModel = createViewModel()
        conversations.value = listOf(
            conversation("newest"),
            conversation("pinned-newer").copy(isPinned = true),
            conversation("middle"),
            conversation("pinned-older").copy(isPinned = true)
        )
        // Archived chats keep their archive order even when they were pinned before.
        archived.value = listOf(
            conversation("archived-new").copy(isArchived = true),
            conversation("archived-pinned").copy(isArchived = true, isPinned = true)
        )
        runCurrent()

        assertEquals(listOf("pinned-newer", "pinned-older", "newest", "middle"), visible(viewModel))
        val state = viewModel.uiState.value as ConversationsUiState.Success
        assertEquals(visible(viewModel), state.conversationGroups.map { it.parent.conversation.id })
        assertEquals(listOf("archived-new", "archived-pinned"), state.archivedConversations.map { it.conversation.id })
    }

    @Test
    fun `summaries leave the list when they are turned off`() = runTest {
        val viewModel = createViewModel()
        conversations.value = listOf(conversation("a").copy(summary = "Comparing two offers"), conversation("b"))
        runCurrent()
        fun shown() = (viewModel.uiState.value as ConversationsUiState.Success).conversationGroups.map { it.parent.summary }
        assertEquals(listOf("Comparing two offers", null), shown())

        chatSummaries.value = false
        runCurrent()
        assertEquals(listOf(null, null), shown())
    }

    @Test
    fun `toggling a pin flips the stored flag`() = runTest {
        val viewModel = createViewModel()
        viewModel.togglePinned(conversation("a"))
        viewModel.togglePinned(conversation("b").copy(isPinned = true))
        runCurrent()

        coVerify(exactly = 1) { repository.setConversationPinned("a", true) }
        coVerify(exactly = 1) { repository.setConversationPinned("b", false) }
    }

    @Test
    fun `archiving or restoring a branch counts the whole chat it takes along`() = runTest {
        val viewModel = createViewModel()
        conversations.value = listOf(conversation("parent"), conversation("branch").copy(parentId = "parent"), conversation("other"))
        archived.value = listOf(conversation("old").copy(isArchived = true, archiveTime = 42L))
        runCurrent()

        viewModel.events.test {
            viewModel.archiveConversation(conversations.value[1])
            runCurrent()
            assertEquals("Chat and 1 branch archived", (awaitItem() as ConversationsEvent.ShowSnackbar).message)

            viewModel.unarchiveConversation(archived.value.single())
            runCurrent()
            val restored = awaitItem() as ConversationsEvent.ShowSnackbar
            assertEquals("Chat restored", restored.message)
            restored.onAction?.invoke()
            runCurrent()
        }
        // Undo puts it back where it was in the archive, not at the top.
        coVerify(exactly = 1) { repository.archiveConversation("old", 42L) }
    }

    @Test
    fun `the provider behind a title goes by its name`() = runTest {
        val viewModel = createViewModel()
        providers.value = listOf(
            Provider(id = "3f2a", name = "My server", type = ProviderType.OPENAI_COMPATIBLE, baseUrl = "", defaultModel = "", requiresApiKey = false)
        )
        conversations.value = listOf(
            conversation("a").copy(titleGeneratedByProviderId = "3f2a"),
            conversation("b").copy(titleGeneratedByProviderId = "deleted")
        )
        runCurrent()

        val state = viewModel.uiState.value as ConversationsUiState.Success
        assertEquals(listOf("My server", null), state.conversations.map { it.titleProviderName })
    }

    @Test
    fun `a confirmation gives way to an undo instead of ending or outliving it`() = runTest {
        val host = SnackbarHostState()
        var undoGone = 0
        launch { host.show(ConversationsEvent.ShowSnackbar("Chat deleted", "Undo", onDismissed = { undoGone++ })) }
        runCurrent()
        launch { host.show(ConversationsEvent.ShowSnackbar("Chat pinned", isConfirmation = true)) }
        runCurrent()
        assertEquals("Chat deleted", host.currentSnackbarData?.visuals?.message)
        assertEquals(0, undoGone)

        launch { host.show(ConversationsEvent.ShowSnackbar("No provider configured", "Settings")) }
        runCurrent()
        assertEquals("No provider configured", host.currentSnackbarData?.visuals?.message)
        assertEquals(1, undoGone)

        host.currentSnackbarData?.dismiss()
        runCurrent()
        assertNull("nothing was left waiting", host.currentSnackbarData)
    }

    @Test
    fun `pinning only confirms and a delete does not`() = runTest {
        val viewModel = createViewModel()
        viewModel.events.test {
            viewModel.togglePinned(conversation("a"))
            runCurrent()
            assertTrue((awaitItem() as ConversationsEvent.ShowSnackbar).isConfirmation)
            viewModel.deleteConversation(conversation("a"))
            runCurrent()
            assertFalse((awaitItem() as ConversationsEvent.ShowSnackbar).isConfirmation)
        }
    }

    @Test
    fun `search does not offer a chat that is being deleted`() = runTest {
        val viewModel = createViewModel()
        conversations.value = listOf(conversation("kept"), conversation("branch").copy(parentId = "kept"), conversation("gone"))
        archived.value = listOf(conversation("archived").copy(isArchived = true))
        runCurrent()
        val found = SearchUiState.Results(
            query = "q",
            results = listOf("kept", "branch", "gone", "archived").map {
                SearchResultUiItem(it, it, it, null, MatchType.TITLE, emptyList(), "", "model")
            },
            totalResults = 4
        )
        assertEquals(found, found.onlyChatsOf(viewModel.uiState.value))
        assertEquals("nothing is dropped before the list has loaded", found, found.onlyChatsOf(ConversationsUiState.Loading))

        viewModel.deleteConversation(conversation("gone"))
        runCurrent()
        val shown = found.onlyChatsOf(viewModel.uiState.value) as SearchUiState.Results
        assertEquals(listOf("kept", "branch", "archived"), shown.results.map { it.conversationId })
        assertEquals(3, shown.totalResults)

        val onlyGone = found.copy(results = found.results.filter { it.id == "gone" })
        assertEquals(SearchUiState.Empty("q"), onlyGone.onlyChatsOf(viewModel.uiState.value))
    }

    private fun TestScope.createViewModel(): ConversationsViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return ConversationsViewModel(
            getConversationsUseCase = getConversations,
            createConversationUseCase = createConversation,
            manageProvidersUseCase = manageProviders,
            conversationRepository = repository,
            appPreferences = preferences,
            generateConversationTitleUseCase = mockk<GenerateConversationTitleUseCase>(relaxed = true),
            applicationScope = applicationScope
        )
    }

    private fun visible(viewModel: ConversationsViewModel): List<String> =
        when (val state = viewModel.uiState.value) {
            is ConversationsUiState.Success -> state.conversations.map { it.conversation.id }
            is ConversationsUiState.Empty -> emptyList()
            else -> error("Unexpected state $state")
        }

    private fun conversation(id: String) = Conversation(
        id = id,
        title = id,
        providerId = "provider",
        modelName = "model",
        createdAt = 1L,
        updatedAt = 1L
    )
}
