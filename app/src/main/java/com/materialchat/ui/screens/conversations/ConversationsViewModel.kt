package com.materialchat.ui.screens.conversations

import androidx.lifecycle.ViewModel
import com.materialchat.ui.theme.CopyRules
import androidx.lifecycle.viewModelScope
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.di.ApplicationScope
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Provider
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.usecase.CreateConversationUseCase
import com.materialchat.domain.usecase.GenerateConversationTitleUseCase
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

/**
 * ViewModel for the Conversations screen.
 *
 * Manages the list of conversations and handles user interactions.
 * Supports branch grouping where branches are displayed under their parent conversations.
 */
@HiltViewModel
class ConversationsViewModel @Inject constructor(
    private val getConversationsUseCase: GetConversationsUseCase,
    private val createConversationUseCase: CreateConversationUseCase,
    private val manageProvidersUseCase: ManageProvidersUseCase,
    private val conversationRepository: ConversationRepository,
    private val appPreferences: AppPreferences,
    private val generateConversationTitleUseCase: GenerateConversationTitleUseCase,
    @ApplicationScope private val applicationScope: CoroutineScope
) : ViewModel() {

    private val _uiState = MutableStateFlow<ConversationsUiState>(ConversationsUiState.Loading)
    val uiState: StateFlow<ConversationsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ConversationsEvent>()
    val events: SharedFlow<ConversationsEvent> = _events.asSharedFlow()

    // Track expanded conversation groups by parent ID
    private val _expandedGroupIds = MutableStateFlow<Set<String>>(emptySet())
    private val _selectedFilter = MutableStateFlow(ConversationListFilter.ACTIVE)

    // Deletions the user can still undo: chat ID -> every row it hides (the chat and its branches).
    // An entry leaves exactly once, by undo or by commit, so the two can never both happen.
    private val undoableDeletions = mutableMapOf<String, Set<String>>()
    // Every stored chat, for finding the branches a deletion takes with it.
    private var knownConversations: List<Conversation> = emptyList()
    // Active conversations observer; cancelled and relaunched on retry() to avoid stacking collectors.
    private var observeJob: Job? = null

    // Set of conversation IDs pending deletion (for UI filtering). Kept as an
    // observable so undo restores the row immediately.
    private val pendingDeleteIds = MutableStateFlow<Set<String>>(emptySet())
    private val dateLabelContext = MutableStateFlow(DateLabelContext())
    // Most recent deletion for undo functionality
    private var lastDeletedConversation: Conversation? = null

    // Main.immediate can start collection during construction, so every field
    // used by the observer must be initialized before launching it.
    init {
        observeConversations()
    }

    /**
     * Observes conversations and provider changes to update the UI state.
     * Groups root conversations with their branches.
     */
    private fun observeConversations() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                combine(
                    getConversationsUseCase.observeConversations(),
                    conversationRepository.observeArchivedConversations()
                ) { conversations, archivedConversations ->
                    conversations to archivedConversations
                },
                manageProvidersUseCase.observeProviders(),
                combine(
                    appPreferences.hapticsEnabled,
                    appPreferences.listHapticsEnabled,
                    appPreferences.chatSummaries
                ) { globalEnabled, listEnabled, summaries -> (globalEnabled && listEnabled) to summaries },
                combine(
                    _expandedGroupIds,
                    _selectedFilter,
                    conversationRepository.observeStreamingConversationIds(),
                    pendingDeleteIds,
                    dateLabelContext
                ) { expandedIds, selectedFilter, streamingIds, hiddenIds, dateContext ->
                    ConversationListPrefs(expandedIds, selectedFilter, streamingIds, hiddenIds, dateContext)
                }
            ) { conversationSets, providers, (hapticsEnabled, showSummaries), listPrefs ->
                val activeProvider = providers.find { it.isActive }
                ConversationsData(
                    conversations = conversationSets.first,
                    archivedConversations = conversationSets.second,
                    providers = providers,
                    activeProvider = activeProvider,
                    hapticsEnabled = hapticsEnabled,
                    showSummaries = showSummaries,
                    expandedIds = listPrefs.expandedIds,
                    selectedFilter = listPrefs.selectedFilter,
                    streamingConversationIds = listPrefs.streamingIds,
                    pendingDeleteIds = listPrefs.hiddenIds,
                    dateLabelContext = listPrefs.dateLabelContext
                )
            }
                .distinctUntilChanged()
                .catch { e ->
                    _uiState.value = ConversationsUiState.Error(
                        message = CopyRules.failureLine("load your chats")
                    )
                }
                .collect { data ->
                    knownConversations = data.conversations + data.archivedConversations
                    dropFinishedDeletions()
                    val pendingDeletes = data.pendingDeleteIds
                    val filteredActiveConversations =
                        data.conversations.filterNot { it.id in pendingDeletes }
                    val filteredArchivedConversations =
                        data.archivedConversations.filterNot { it.id in pendingDeletes }

                    val activeDisplay = buildDisplayData(
                        conversations = filteredActiveConversations,
                        providers = data.providers,
                        expandedIds = data.expandedIds,
                        streamingConversationIds = data.streamingConversationIds,
                        pinnedFirst = true,
                        showSummaries = data.showSummaries
                    )
                    val archivedDisplay = buildDisplayData(
                        conversations = filteredArchivedConversations,
                        providers = data.providers,
                        expandedIds = data.expandedIds,
                        streamingConversationIds = data.streamingConversationIds,
                        pinnedFirst = false,
                        showSummaries = data.showSummaries
                    )

                    val hasAnyConversation =
                        activeDisplay.groups.isNotEmpty() || archivedDisplay.groups.isNotEmpty()

                    _uiState.value = if (!hasAnyConversation) {
                        ConversationsUiState.Empty(
                            hasActiveProvider = data.activeProvider != null,
                            hapticsEnabled = data.hapticsEnabled
                        )
                    } else {
                        ConversationsUiState.Success(
                            conversations = activeDisplay.flatList,
                            conversationGroups = activeDisplay.groups,
                            archivedConversations = archivedDisplay.flatList,
                            archivedConversationGroups = archivedDisplay.groups,
                            selectedFilter = data.selectedFilter,
                            activeProvider = data.activeProvider,
                            deletedConversation = lastDeletedConversation,
                            hapticsEnabled = data.hapticsEnabled
                        )
                    }
                }
        }
    }

    /**
     * Internal data class for combining conversation flows.
     */
    private data class ConversationsData(
        val conversations: List<Conversation>,
        val archivedConversations: List<Conversation>,
        val providers: List<Provider>,
        val activeProvider: Provider?,
        val hapticsEnabled: Boolean,
        val showSummaries: Boolean,
        val expandedIds: Set<String>,
        val selectedFilter: ConversationListFilter,
        val streamingConversationIds: Set<String>,
        val pendingDeleteIds: Set<String>,
        // Only here so a new day, time zone or language rebuilds the date labels.
        val dateLabelContext: DateLabelContext
    )

    private data class ConversationListPrefs(
        val expandedIds: Set<String>,
        val selectedFilter: ConversationListFilter,
        val streamingIds: Set<String>,
        val hiddenIds: Set<String>,
        val dateLabelContext: DateLabelContext
    )

    /** What a date label depends on besides its own timestamp. */
    private data class DateLabelContext(
        val day: LocalDate = LocalDate.now(),
        val zone: ZoneId = ZoneId.systemDefault(),
        val locale: Locale = Locale.getDefault()
    )

    private data class ConversationDisplayData(
        val flatList: List<ConversationUiItem>,
        val groups: List<ConversationGroupUiItem>
    )

    /**
     * Toggles the expanded state of a conversation group.
     *
     * @param parentId The ID of the parent conversation
     */
    fun toggleGroupExpanded(parentId: String) {
        val currentExpanded = _expandedGroupIds.value
        _expandedGroupIds.value = if (parentId in currentExpanded) {
            currentExpanded - parentId
        } else {
            currentExpanded + parentId
        }
    }

    /** Rebuilds the date labels if the day, time zone or language changed since they were made. */
    fun refreshDateLabels() {
        dateLabelContext.value = DateLabelContext()
    }

    fun selectFilter(filter: ConversationListFilter) {
        _selectedFilter.value = filter
    }

    /**
     * Creates a new conversation and navigates to it.
     */
    fun createNewConversation() {
        viewModelScope.launch {
            try {
                val conversationId = createConversationUseCase()
                _events.emit(ConversationsEvent.NavigateToChat(conversationId))
            } catch (e: IllegalStateException) {
                _events.emit(ConversationsEvent.ShowNoProviderError)
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("create the chat")
                    )
                )
            }
        }
    }

    /**
     * Creates a new temporary conversation and navigates to it.
     */
    fun createTemporaryConversation() {
        viewModelScope.launch {
            try {
                val conversationId = createConversationUseCase.temporary()
                _events.emit(ConversationsEvent.NavigateToChat(conversationId))
            } catch (e: IllegalStateException) {
                _events.emit(ConversationsEvent.ShowNoProviderError)
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("create a temporary chat")
                    )
                )
            }
        }
    }

    /**
     * Opens an existing conversation.
     */
    fun openConversation(conversationId: String) {
        viewModelScope.launch {
            _events.emit(ConversationsEvent.NavigateToChat(conversationId))
        }
    }

    /**
     * Navigates to the settings screen.
     */
    fun navigateToSettings() {
        viewModelScope.launch {
            _events.emit(ConversationsEvent.NavigateToSettings)
        }
    }

    /**
     * Hides a conversation and offers Undo. Nothing is erased while the snackbar is on screen:
     * the screen reports when it goes away without Undo, and only then the delete runs.
     * The database deletes branches with their parent, so they are hidden and counted too.
     */
    fun deleteConversation(conversation: Conversation) {
        val conversationId = conversation.id
        val hiddenRows = withBranches(conversationId, knownConversations)

        undoableDeletions[conversationId] = hiddenRows
        pendingDeleteIds.update { it + hiddenRows }
        lastDeletedConversation = conversation

        // Update state to remove the conversation visually
        val currentState = _uiState.value
        if (currentState is ConversationsUiState.Success) {
            val hidden = pendingDeleteIds.value
            val updatedActiveGroups = currentState.conversationGroups.filterGroups(hidden)
            val updatedArchivedGroups = currentState.archivedConversationGroups.filterGroups(hidden)
            val updatedConversations = currentState.conversations.filterNot {
                it.conversation.id in hidden
            }
            val updatedArchivedConversations = currentState.archivedConversations.filterNot {
                it.conversation.id in hidden
            }

            val hasAnyConversation = updatedActiveGroups.isNotEmpty() || updatedArchivedGroups.isNotEmpty()

            _uiState.value = if (!hasAnyConversation) {
                ConversationsUiState.Empty(
                    hasActiveProvider = currentState.activeProvider != null,
                    hapticsEnabled = currentState.hapticsEnabled
                )
            } else {
                currentState.copy(
                    conversations = updatedConversations,
                    conversationGroups = updatedActiveGroups,
                    archivedConversations = updatedArchivedConversations,
                    archivedConversationGroups = updatedArchivedGroups,
                    deletedConversation = conversation
                )
            }
        }

        // Show undo snackbar
        viewModelScope.launch {
            _events.emit(
                ConversationsEvent.ShowSnackbar(
                    message = countedMessage(hiddenRows, "deleted"),
                    actionLabel = "Undo",
                    onAction = { undoDelete(conversationId) },
                    onDismissed = { commitDelete(conversationId) }
                )
            )
        }
    }

    /** Erases a deleted chat for good; does nothing once it was undone or already committed. */
    private fun commitDelete(conversationId: String) {
        val hiddenRows = undoableDeletions.remove(conversationId) ?: return
        // Not viewModelScope: leaving the app must not cancel a delete the user asked for.
        applicationScope.launch(Dispatchers.Main.immediate) { performDelete(conversationId, hiddenRows) }
    }

    /** Stops hiding deleted rows once the database no longer has them, so a restored backup shows again. */
    private fun dropFinishedDeletions() {
        val needed = knownConversations.mapTo(mutableSetOf()) { it.id }
        undoableDeletions.values.forEach(needed::addAll)
        pendingDeleteIds.update { hidden -> hidden.filterTo(mutableSetOf()) { it in needed } }
    }

    override fun onCleared() {
        undoableDeletions.keys.toList().forEach(::commitDelete)
    }

    /**
     * Undoes a pending conversation deletion.
     *
     * @param conversationId The ID of the conversation to restore
     */
    fun undoDelete(conversationId: String) {
        // Too late once the delete was committed: never claim it was cancelled.
        val hiddenRows = undoableDeletions.remove(conversationId) ?: return
        pendingDeleteIds.update { it - hiddenRows }

        // Clear last deleted if it matches
        if (lastDeletedConversation?.id == conversationId) {
            lastDeletedConversation = null
        }

        // Restore immediately: the pending-delete flow re-emits the list without
        // waiting for the database or another preference change.
        val currentState = _uiState.value
        if (currentState is ConversationsUiState.Success) {
            _uiState.value = currentState.copy(deletedConversation = null)
        }
        viewModelScope.launch {
            _events.emit(
                ConversationsEvent.ShowSnackbar(message = "Deletion cancelled")
            )
        }
    }

    /**
     * Undoes the most recent pending deletion (legacy support).
     */
    fun undoDelete() {
        lastDeletedConversation?.let { undoDelete(it.id) }
    }

    fun archiveConversation(conversation: Conversation) {
        val wholeChat = wholeChatOf(conversation)
        viewModelScope.launch {
            try {
                conversationRepository.archiveConversation(conversation.id)
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = countedMessage(wholeChat, "archived"),
                        actionLabel = "Undo",
                        onAction = {
                            viewModelScope.launch {
                                conversationRepository.unarchiveConversation(conversation.id)
                            }
                        }
                    )
                )
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("archive the chat")
                    )
                )
            }
        }
    }

    fun unarchiveConversation(conversation: Conversation) {
        val wholeChat = wholeChatOf(conversation)
        viewModelScope.launch {
            try {
                conversationRepository.unarchiveConversation(conversation.id)
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = countedMessage(wholeChat, "restored"),
                        actionLabel = "Undo",
                        onAction = {
                            viewModelScope.launch {
                                conversationRepository.archiveConversation(conversation.id, conversation.archiveTime)
                            }
                        }
                    )
                )
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("restore the chat")
                    )
                )
            }
        }
    }

    /** What archiving or restoring [conversation] moves: a branch takes its whole chat along. */
    private fun wholeChatOf(conversation: Conversation): Set<String> =
        withBranches(conversation.parentId ?: conversation.id, knownConversations)

    /** Pins a chat to the top of the home list, or unpins it. */
    fun togglePinned(conversation: Conversation) {
        val pin = !conversation.isPinned
        viewModelScope.launch {
            try {
                conversationRepository.setConversationPinned(conversation.id, pin)
                _events.emit(ConversationsEvent.ShowSnackbar(message = if (pin) "Chat pinned" else "Chat unpinned", isConfirmation = true))
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine(if (pin) "pin the chat" else "unpin the chat")
                    )
                )
            }
        }
    }

    /**
     * Performs the actual deletion of a conversation.
     *
     * @param conversationId The ID of the conversation to delete
     * @param hiddenRows The rows hidden while the deletion was pending
     */
    private suspend fun performDelete(conversationId: String, hiddenRows: Set<String>) {
        try {
            getConversationsUseCase.deleteConversation(conversationId)
            // The rows stay hidden until the list itself drops them (see dropFinishedDeletions):
            // showing them again here would flash the deleted chat back for a frame.
        } catch (e: Exception) {
            pendingDeleteIds.update { it - hiddenRows }
            _events.emit(
                ConversationsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("delete the chat")
                )
            )
        } finally {
            if (lastDeletedConversation?.id == conversationId) {
                lastDeletedConversation = null
            }
        }
    }

    /**
     * Retries loading conversations after an error.
     */
    fun retry() {
        _uiState.value = ConversationsUiState.Loading
        observeConversations()
    }

    /**
     * Converts a domain Conversation to a UI item with additional display data.
     */
    private fun Conversation.toUiItem(
        providers: List<Provider>,
        streamingConversationIds: Set<String>,
        showSummaries: Boolean
    ): ConversationUiItem {
        val provider = providers.find { it.id == providerId }
        val relativeTime = if (isArchived && archiveTime != null) {
            "Archived ${formatRelativeTime(archiveTime)}"
        } else {
            formatRelativeTime(updatedAt)
        }

        return ConversationUiItem(
            conversation = this,
            providerName = provider?.name ?: "Unknown provider",
            relativeTime = relativeTime,
            summary = summary?.takeIf { showSummaries },
            isStreaming = id in streamingConversationIds,
            titleProviderName = providers.find { it.id == titleGeneratedByProviderId }?.name
        )
    }

    /**
     * Formats a timestamp to a compact single-line date label (see [RelativeDateLabel]).
     * DateUtils' relative spans ("4 novembre") were long enough to be squeezed into
     * one glyph per line next to a long model id.
     */
    private fun formatRelativeTime(timestamp: Long): String {
        return RelativeDateLabel.format(timestampMs = timestamp, nowMs = System.currentTimeMillis())
    }

    private fun buildDisplayData(
        conversations: List<Conversation>,
        providers: List<Provider>,
        expandedIds: Set<String>,
        streamingConversationIds: Set<String>,
        pinnedFirst: Boolean,
        showSummaries: Boolean
    ): ConversationDisplayData {
        val (branches, roots) = conversations.partition { it.isBranch }
        val rootIds = roots.map { it.id }.toSet()
        val parentConversations = conversations.filter { conversation ->
            conversation.parentId == null || conversation.parentId !in rootIds
        }.let { parents ->
            // Stable sort: pinned chats first, each part keeping its most-recent-first order.
            if (pinnedFirst) parents.sortedByDescending { it.isPinned } else parents
        }
        val branchMap = branches.groupBy { it.parentId!! }

        // Build parent UI items once; reused for both the flat list and the grouped list
        // (previously toUiItem was invoked twice per parent on every emission).
        val parentUiItems = parentConversations.map { it.toUiItem(providers, streamingConversationIds, showSummaries) }

        val groups = parentUiItems.mapIndexed { index, parentItem ->
            val parent = parentConversations[index]
            val branchesForParent = branchMap[parent.id].orEmpty()
            val parentHasActiveBranch = branchesForParent.any { it.id in streamingConversationIds }
            ConversationGroupUiItem(
                parent = parentItem.copy(isStreaming = parentItem.isStreaming || parentHasActiveBranch),
                branches = branchesForParent.map { it.toUiItem(providers, streamingConversationIds, showSummaries) },
                isExpanded = parent.id in expandedIds
            )
        }

        return ConversationDisplayData(
            flatList = parentUiItems,
            groups = groups
        )
    }

    private fun List<ConversationGroupUiItem>.filterGroups(hiddenIds: Set<String>): List<ConversationGroupUiItem> {
        return filter { it.parent.conversation.id !in hiddenIds }
            .map { group ->
                group.copy(
                    branches = group.branches.filterNot { it.conversation.id in hiddenIds }
                )
            }
    }

    /**
     * Renames a conversation with a new title.
     */
    fun renameConversation(conversationId: String, newTitle: String) {
        viewModelScope.launch {
            try {
                conversationRepository.updateConversationTitle(conversationId, newTitle)
                _events.emit(ConversationsEvent.ShowSnackbar(message = "Title updated", isConfirmation = true))
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("update the title")
                    )
                )
            }
        }
    }

    /**
     * Retries AI-powered title generation for a conversation.
     */
    fun retryTitleGeneration(conversation: Conversation) {
        viewModelScope.launch {
            try {
                val messages = conversationRepository.getMessages(conversation.id)
                val firstUserMsg = messages.firstOrNull { it.role == MessageRole.USER }
                val firstAssistantMsg = messages.firstOrNull {
                    it.role == MessageRole.ASSISTANT && it.content.isNotBlank()
                } ?: messages.firstOrNull { it.role == MessageRole.ASSISTANT }

                if (firstUserMsg == null) {
                    _events.emit(ConversationsEvent.ShowSnackbar(message = "No user message to title"))
                    return@launch
                }

                _events.emit(ConversationsEvent.ShowSnackbar(message = "Generating title…", isConfirmation = true))

                val result = generateConversationTitleUseCase(
                    conversationId = conversation.id,
                    userMessage = firstUserMsg.content,
                    assistantResponse = firstAssistantMsg?.content?.takeIf { it.isNotBlank() }
                        ?: firstUserMsg.content,
                    replaceExisting = true
                )

                result.fold(
                    onSuccess = { title ->
                        _events.emit(ConversationsEvent.ShowSnackbar(message = "Title updated: $title", isConfirmation = true))
                    },
                    onFailure = { error ->
                        _events.emit(
                            ConversationsEvent.ShowSnackbar(
                                message = CopyRules.failureLine("generate a title")
                            )
                        )
                    }
                )
            } catch (e: Exception) {
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("generate a title")
                    )
                )
            }
        }
    }
}

/** "Chat archived", or "Chat and 2 branches archived" when its branches went along. */
private fun countedMessage(rows: Set<String>, done: String): String = when (val branches = rows.size - 1) {
    0 -> "Chat $done"
    1 -> "Chat and 1 branch $done"
    else -> "Chat and $branches branches $done"
}

/** [conversationId] and every chat branched from it, at any depth. */
private fun withBranches(conversationId: String, conversations: List<Conversation>): Set<String> {
    var found = setOf(conversationId)
    while (true) {
        val next = found + conversations.filter { it.parentId in found }.map { it.id }
        if (next.size == found.size) return found
        found = next
    }
}
