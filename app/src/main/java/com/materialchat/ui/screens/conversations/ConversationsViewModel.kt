package com.materialchat.ui.screens.conversations

import androidx.lifecycle.ViewModel
import com.materialchat.ui.theme.CopyRules
import androidx.lifecycle.viewModelScope
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Provider
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.usecase.CreateConversationUseCase
import com.materialchat.domain.usecase.GenerateConversationTitleUseCase
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private val generateConversationTitleUseCase: GenerateConversationTitleUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<ConversationsUiState>(ConversationsUiState.Loading)
    val uiState: StateFlow<ConversationsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ConversationsEvent>()
    val events: SharedFlow<ConversationsEvent> = _events.asSharedFlow()

    // Track expanded conversation groups by parent ID
    private val _expandedGroupIds = MutableStateFlow<Set<String>>(emptySet())
    private val _selectedFilter = MutableStateFlow(ConversationListFilter.ACTIVE)

    // Track multiple pending deletions: conversation ID -> delete job
    private val pendingDeletions = mutableMapOf<String, Job>()
    // Active conversations observer; cancelled and relaunched on retry() to avoid stacking collectors.
    private var observeJob: Job? = null

    // Set of conversation IDs pending deletion (for UI filtering). Kept as an
    // observable so undo restores the row immediately.
    private val pendingDeleteIds = MutableStateFlow<Set<String>>(emptySet())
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
                    appPreferences.listHapticsEnabled
                ) { globalEnabled, listEnabled -> globalEnabled && listEnabled },
                combine(
                    _expandedGroupIds,
                    _selectedFilter,
                    conversationRepository.observeStreamingConversationIds(),
                    pendingDeleteIds
                ) { expandedIds, selectedFilter, streamingIds, hiddenIds ->
                    ConversationListPrefs(expandedIds, selectedFilter, streamingIds, hiddenIds)
                }
            ) { conversationSets, providers, hapticsEnabled, listPrefs ->
                val activeProvider = providers.find { it.isActive }
                ConversationsData(
                    conversations = conversationSets.first,
                    archivedConversations = conversationSets.second,
                    providers = providers,
                    activeProvider = activeProvider,
                    hapticsEnabled = hapticsEnabled,
                    expandedIds = listPrefs.expandedIds,
                    selectedFilter = listPrefs.selectedFilter,
                    streamingConversationIds = listPrefs.streamingIds,
                    pendingDeleteIds = listPrefs.hiddenIds
                )
            }
                .distinctUntilChanged()
                .catch { e ->
                    _uiState.value = ConversationsUiState.Error(
                        message = CopyRules.failureLine("load conversations")
                    )
                }
                .collect { data ->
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
                        pinnedFirst = true
                    )
                    val archivedDisplay = buildDisplayData(
                        conversations = filteredArchivedConversations,
                        providers = data.providers,
                        expandedIds = data.expandedIds,
                        streamingConversationIds = data.streamingConversationIds,
                        pinnedFirst = false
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
        val expandedIds: Set<String>,
        val selectedFilter: ConversationListFilter,
        val streamingConversationIds: Set<String>,
        val pendingDeleteIds: Set<String>
    )

    private data class ConversationListPrefs(
        val expandedIds: Set<String>,
        val selectedFilter: ConversationListFilter,
        val streamingIds: Set<String>,
        val hiddenIds: Set<String>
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
                        message = CopyRules.failureLine("create the conversation")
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
                        message = CopyRules.failureLine("create a temporary conversation")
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
     * Initiates deletion of a conversation with undo capability.
     *
     * Supports multiple concurrent deletions - each gets its own timer.
     * Only the most recent deletion can be undone via the snackbar.
     */
    fun deleteConversation(conversation: Conversation) {
        val conversationId = conversation.id

        // Cancel any existing deletion job for this specific conversation (in case of re-delete)
        pendingDeletions[conversationId]?.cancel()

        // Track this conversation as pending deletion
        pendingDeleteIds.update { it + conversationId }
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
                    message = "Conversation deleted",
                    actionLabel = "Undo",
                    onAction = { undoDelete(conversationId) }
                )
            )
        }

        // Schedule actual deletion with its own job
        val deleteJob = viewModelScope.launch {
            delay(UNDO_DELAY_MS)
            performDelete(conversationId)
        }
        pendingDeletions[conversationId] = deleteJob
    }

    /**
     * Undoes a pending conversation deletion.
     *
     * @param conversationId The ID of the conversation to restore
     */
    fun undoDelete(conversationId: String) {
        // Cancel the deletion job for this conversation
        pendingDeletions[conversationId]?.cancel()
        pendingDeletions.remove(conversationId)
        pendingDeleteIds.update { it - conversationId }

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
        viewModelScope.launch {
            try {
                conversationRepository.archiveConversation(conversation.id)
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = "Chat archived",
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
        viewModelScope.launch {
            try {
                conversationRepository.unarchiveConversation(conversation.id)
                _events.emit(
                    ConversationsEvent.ShowSnackbar(
                        message = "Chat restored",
                        actionLabel = "Undo",
                        onAction = {
                            viewModelScope.launch {
                                conversationRepository.archiveConversation(conversation.id)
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

    /** Pins a chat to the top of the home list, or unpins it. */
    fun togglePinned(conversation: Conversation) {
        val pin = !conversation.isPinned
        viewModelScope.launch {
            try {
                conversationRepository.setConversationPinned(conversation.id, pin)
                _events.emit(ConversationsEvent.ShowSnackbar(message = if (pin) "Chat pinned" else "Chat unpinned"))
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
     */
    private suspend fun performDelete(conversationId: String) {
        try {
            getConversationsUseCase.deleteConversation(conversationId)
        } catch (e: Exception) {
            _events.emit(
                ConversationsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("delete the conversation")
                )
            )
        } finally {
            // Clean up tracking regardless of success/failure
            pendingDeletions.remove(conversationId)
            pendingDeleteIds.update { it - conversationId }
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
        streamingConversationIds: Set<String>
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
            messagePreview = null, // Message preview could be added later if needed
            isStreaming = id in streamingConversationIds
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
        pinnedFirst: Boolean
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
        val parentUiItems = parentConversations.map { it.toUiItem(providers, streamingConversationIds) }

        val groups = parentUiItems.mapIndexed { index, parentItem ->
            val parent = parentConversations[index]
            val branchesForParent = branchMap[parent.id].orEmpty()
            val parentHasActiveBranch = branchesForParent.any { it.id in streamingConversationIds }
            ConversationGroupUiItem(
                parent = parentItem.copy(isStreaming = parentItem.isStreaming || parentHasActiveBranch),
                branches = branchesForParent.map { it.toUiItem(providers, streamingConversationIds) },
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
                _events.emit(ConversationsEvent.ShowSnackbar(message = "Title updated"))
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

                _events.emit(ConversationsEvent.ShowSnackbar(message = "Generating title…"))

                val result = generateConversationTitleUseCase(
                    conversationId = conversation.id,
                    userMessage = firstUserMsg.content,
                    assistantResponse = firstAssistantMsg?.content?.takeIf { it.isNotBlank() }
                        ?: firstUserMsg.content
                )

                result.fold(
                    onSuccess = { title ->
                        _events.emit(ConversationsEvent.ShowSnackbar(message = "Title updated: $title"))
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

    companion object {
        private const val UNDO_DELAY_MS = 5000L
    }
}
