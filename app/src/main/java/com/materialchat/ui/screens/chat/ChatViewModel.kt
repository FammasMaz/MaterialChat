package com.materialchat.ui.screens.chat

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.local.preferences.EncryptedPreferences
import com.materialchat.di.IoDispatcher
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Persona
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.model.BookmarkCategory
import com.materialchat.domain.model.FusionConfig
import com.materialchat.domain.model.FusionModelSelection
import com.materialchat.domain.model.WebSearchConfig
import com.materialchat.domain.model.WebSearchProvider
import com.materialchat.domain.usecase.ExportConversationUseCase
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.usecase.BranchConversationUseCase
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.ManagePersonasUseCase
import com.materialchat.domain.usecase.ManageBookmarksUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import com.materialchat.domain.usecase.RedoWithModelUseCase
import com.materialchat.domain.usecase.RegenerateResponseUseCase
import com.materialchat.domain.usecase.RunFusionUseCase
import com.materialchat.domain.usecase.SendMessageUseCase
import com.materialchat.notifications.AppNotificationManager
import com.materialchat.ui.navigation.Screen
import com.materialchat.ui.screens.chat.components.ChatErrorCopy
import com.materialchat.util.AttachmentImporter
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import com.materialchat.di.ApplicationScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.math.abs

private const val MESSAGE_GROUP_TIME_WINDOW_MS = 5 * 60 * 1000L
private const val STREAMING_UI_UPDATE_INTERVAL_MS = 120L

/** One-phrase snackbar (no period) when edit-and-resend is submitted under a reply in flight. */
internal const val EDIT_WHILE_STREAMING_NOTICE = "Wait for the reply to finish before editing"
/** How often the context-window indicator may be recomputed while a reply is streaming. */
private const val HISTORY_TOKENS_MIN_INTERVAL_MS = 500L

/**
 * ViewModel for the Chat screen.
 *
 * Manages the chat state, message sending, and streaming responses.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getConversationsUseCase: GetConversationsUseCase,
    private val sendMessageUseCase: SendMessageUseCase,
    private val regenerateResponseUseCase: RegenerateResponseUseCase,
    private val exportConversationUseCase: ExportConversationUseCase,
    private val conversationRepository: ConversationRepository,
    private val branchConversationUseCase: BranchConversationUseCase,
    private val redoWithModelUseCase: RedoWithModelUseCase,
    private val manageBookmarksUseCase: ManageBookmarksUseCase,
    private val runFusionUseCase: RunFusionUseCase,
    private val manageProvidersUseCase: ManageProvidersUseCase,
    private val managePersonasUseCase: ManagePersonasUseCase,
    private val appPreferences: AppPreferences,
    private val encryptedPreferences: EncryptedPreferences,
    private val appNotificationManager: AppNotificationManager,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val conversationId: String = checkNotNull(
        savedStateHandle[Screen.Chat.ARG_CONVERSATION_ID]
    )

    private val autoSend: Boolean = savedStateHandle[Screen.Chat.ARG_AUTO_SEND] ?: false

    private val _uiState = MutableStateFlow<ChatUiState>(ChatUiState.Loading)
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ChatEvent>()
    val events: SharedFlow<ChatEvent> = _events.asSharedFlow()

    private var streamingJob: Job? = null
    private var fusionJob: Job? = null
    private val composerLock = Any()
    private var isCleared = false
    private var lastStreamingUiUpdateMs: Long = 0L
    private var lastStreamingUiMessageId: String? = null
    private var currentSystemPrompt: String = AppPreferences.DEFAULT_SYSTEM_PROMPT
    private var currentHapticsEnabled: Boolean = AppPreferences.DEFAULT_HAPTICS_ENABLED
    private var currentReasoningEffort: ReasoningEffort = AppPreferences.DEFAULT_REASONING_EFFORT
    private var currentBeautifulModelNamesEnabled: Boolean = AppPreferences.DEFAULT_BEAUTIFUL_MODEL_NAMES
    private var currentAlwaysShowThinking: Boolean = false
    private var currentShowTokenCounter: Boolean = false
    private var currentWebSearchEnabled: Boolean = false
    private var currentWebSearchProvider: WebSearchProvider = WebSearchProvider.EXA
    private var currentSearxngBaseUrl: String = AppPreferences.DEFAULT_SEARXNG_BASE_URL
    private var currentWebSearchMaxResults: Int = AppPreferences.DEFAULT_WEB_SEARCH_MAX_RESULTS
    private var autoSendTriggered: Boolean = false
    private var siblingInfo: SiblingInfo? = null
    private var currentPersona: Persona? = null
    private val activeConversationId = MutableStateFlow(conversationId)
    private val overrideModel: String? = savedStateHandle[Screen.Chat.ARG_OVERRIDE_MODEL]
    // Tracks the message ID being regenerated to prevent overlap artifacts
    private var regeneratingMessageId: String? = null

    /**
     * The context-window estimate walks the whole history on every database emission, and Room
     * invalidates the message table ~15x a second while a reply streams. During a stream only the
     * trailing message grows, so the indicator is recomputed at most this often; a change in the
     * message count or the end of the stream always recomputes immediately.
     */
    private var lastHistoryTokensKey: Pair<Int, Int>? = null
    private var lastHistoryTokensValue: Int = 0
    private var lastHistoryTokensAtMs: Long = 0L

    /** Last [historyTokensOf] result, keyed by the list instance it was counted for. */
    @Volatile
    private var historyTokensMemo: Pair<List<MessageUiItem>, Int>? = null

    /** Bookmarks can finish loading before the conversation does; kept here until it has. */
    @Volatile
    private var loadedBookmarkIds: Set<String> = emptySet()

    private var conversationJob: Job? = null

    init {
        cleanUpStuckStreamingMessages()
        loadConversation()
        loadSystemPrompt()
        loadHapticsPreference()
        loadReasoningEffort()
        loadBeautifulModelNamesPreference()
        loadAlwaysShowThinkingPreference()
        loadShowTokenCounterPreference()
        loadWebSearchPreferences()
        loadSiblings()
        loadPersona()
        loadBookmarkStates()
    }

    /**
     * Cleans up messages stuck with isStreaming=true from a previous session.
     * This happens when the app was killed mid-stream or after a crash.
     * Only cleans messages older than 5 minutes to avoid interfering with
     * active background streaming (which runs on applicationScope).
     */
    private fun cleanUpStuckStreamingMessages() {
        viewModelScope.launch(ioDispatcher) {
            try {
                val messages = conversationRepository.getMessages(conversationId)
                val staleThreshold = System.currentTimeMillis() - 5 * 60 * 1000L
                for (message in messages) {
                    if (message.isStreaming && message.createdAt < staleThreshold) {
                        conversationRepository.setMessageStreaming(message.id, false)
                    }
                }
            } catch (_: Exception) {
                // Best-effort cleanup
            }
        }
    }

    /**
     * Loads the conversation and observes message updates.
     */
    private fun loadConversation() {
        conversationJob?.cancel()
        conversationJob = viewModelScope.launch {
            try {
                // Get initial conversation details for provider info
                val initialConversation = getConversationsUseCase.getConversation(conversationId)
                if (initialConversation == null) {
                    _uiState.value = ChatUiState.Error("Conversation not found")
                    return@launch
                }

                // Get provider info
                val providers = manageProvidersUseCase.observeProviders().first()

                // Observe conversation and messages reactively, switching on activeConversationId
                activeConversationId.flatMapLatest { currentId ->
                    combine(
                        getConversationsUseCase.observeConversation(currentId),
                        getConversationsUseCase.observeMessages(currentId)
                    ) { conversation, messages ->
                        Triple(currentId, conversation, messages)
                    }
                }
                    .catch { _ ->
                        // Classified copy only: a Room / flow failure has no user-readable text.
                        _uiState.value = ChatUiState.Error(
                            message = ChatErrorCopy.COULD_NOT_LOAD_CONVERSATION
                        )
                    }
                    .collect { (observedId, conversation, messages) ->
                        if (observedId != activeConversationId.value) return@collect
                        if (conversation == null) {
                            _uiState.value = ChatUiState.Error("Conversation not found")
                            return@collect
                        }

                        val currentState = _uiState.value
                        val sameConversation = (currentState as? ChatUiState.Success)
                            ?.takeIf { it.conversationId == observedId }
                        val streamingStateAtCollect = sameConversation?.streamingState ?: StreamingState.Idle

                        // Filter out the message being regenerated to prevent overlap artifacts.
                        // The DB may still contain the old message for a few frames after deleteMessage()
                        // is called in RegenerateResponseUseCase.
                        val filteredMessages = if (regeneratingMessageId != null) {
                            messages.filter { it.id != regeneratingMessageId }.also { filtered ->
                                // Clear the flag once the message is actually gone from DB
                                if (filtered.size == messages.size) {
                                    // Message was already deleted from DB, clear flag
                                } else if (streamingStateAtCollect !is StreamingState.Idle) {
                                    // Keep filtering while streaming
                                } else {
                                    regeneratingMessageId = null
                                }
                            }
                        } else {
                            messages
                        }

                        // Find the last assistant message index
                        val lastAssistantIndex = filteredMessages.indexOfLast {
                            it.role == MessageRole.ASSISTANT
                        }

                        // Generation speed stats: last response + conversation average
                        val statsHolder = if (lastAssistantIndex >= 0) {
                            val completed = filteredMessages.filter {
                                it.role == MessageRole.ASSISTANT &&
                                    it.generatedTokenCount != null && it.firstTokenLatencyMs != null &&
                                    it.totalDurationMs != null
                            }
                            fun tpsOf(m: com.materialchat.domain.model.Message): Double? {
                                val gen = m.totalDurationMs!! - (m.firstTokenLatencyMs ?: 0L)
                                return if (gen > 0) m.generatedTokenCount!! * 1000.0 / gen else null
                            }
                            val last = completed.lastOrNull()
                            GenerationStatLine(
                                lastTps = last?.let(::tpsOf),
                                lastTtftMs = last?.firstTokenLatencyMs,
                                avgTps = completed.mapNotNull(::tpsOf).takeIf { it.size >= 2 }
                                    ?.average(),
                                avgTtftMs = completed.mapNotNull { it.firstTokenLatencyMs }
                                    .takeIf { it.size >= 2 }?.average()?.toLong()
                            )
                        } else {
                            null
                        }

                        val messageItems = filteredMessages.mapIndexed { index, message ->
                            val isSiblingTarget = index == lastAssistantIndex &&
                                    message.role == MessageRole.ASSISTANT
                            MessageUiItem(
                                message = message,
                                isLastAssistantMessage = index == lastAssistantIndex &&
                                        message.role == MessageRole.ASSISTANT,
                                generationStats = if (index == lastAssistantIndex &&
                                    message.role == MessageRole.ASSISTANT && !message.isStreaming
                                ) statsHolder else null,
                                showActions = message.role == MessageRole.ASSISTANT ||
                                        message.role == MessageRole.USER,
                                groupPosition = resolveGroupPosition(filteredMessages, index),
                                siblingInfo = if (isSiblingTarget) siblingInfo else null,
                                showModelLabel = message.modelName != null &&
                                        message.modelName != conversation.modelName,
                                isErrored = isErroredReply(
                                    message = message,
                                    isLastAssistantMessage = index == lastAssistantIndex &&
                                        message.role == MessageRole.ASSISTANT,
                                    streamingState = streamingStateAtCollect
                                )
                            )
                        }

                        val hasBranches = sameConversation?.hasBranches ?: (
                            conversation.parentId != null ||
                                conversationRepository.getBranchCount(observedId) > 0
                            )
                        // Only history is expensive to estimate. Do not capture composer
                        // ownership across this suspension: a send may commit or fail here.
                        val historyTokens = withContext(ioDispatcher) {
                            val sizeKey = filteredMessages.size to
                                filteredMessages.sumOf { it.content.length + (it.thinkingContent?.length ?: 0) }
                            val now = System.currentTimeMillis()
                            val streaming = filteredMessages.any { it.isStreaming }
                            val keyChanged = sizeKey != lastHistoryTokensKey
                            val stale = now - lastHistoryTokensAtMs >= HISTORY_TOKENS_MIN_INTERVAL_MS
                            val countChanged = lastHistoryTokensKey?.first != sizeKey.first
                            if (keyChanged && (!streaming || stale || countChanged) || lastHistoryTokensAtMs == 0L) {
                                lastHistoryTokensKey = sizeKey
                                lastHistoryTokensValue = ContextWindowEstimator.estimate(
                                    messages = filteredMessages,
                                    draft = "",
                                    pendingAttachments = emptyList(),
                                    systemPrompt = "",
                                    modelName = conversation.modelName
                                ).usedTokens
                                lastHistoryTokensAtMs = now
                            }
                            lastHistoryTokensValue
                        }
                        if (observedId != activeConversationId.value) return@collect

                        // Merge database fields into the latest state atomically. Rebuilding
                        // Success from the earlier snapshot can resurrect committed images
                        // or erase a refused draft, model selection, or fusion controls.
                        _uiState.update { state ->
                            if (observedId != activeConversationId.value) return@update state
                            val latest = (state as? ChatUiState.Success)
                                ?.takeIf { it.conversationId == observedId }
                            // Another version of the answer is still the same chat to the user:
                            // what they were typing or attaching stays in the composer.
                            val previous = state as? ChatUiState.Success
                            val base = latest ?: ChatUiState.Success(
                                conversationId = observedId,
                                conversationTitle = conversation.title,
                                providerName = "Unknown provider",
                                modelName = conversation.modelName,
                                messages = emptyList(),
                                hapticsEnabled = currentHapticsEnabled,
                                reasoningEffort = currentReasoningEffort,
                                beautifulModelNamesEnabled = currentBeautifulModelNamesEnabled,
                                alwaysShowThinking = currentAlwaysShowThinking,
                                slideDirection = previous?.slideDirection ?: 0,
                                inputText = previous?.inputText.orEmpty(),
                                pendingAttachments = previous?.pendingAttachments.orEmpty(),
                                quotedMessage = previous?.quotedMessage,
                                fusionConfig = previous?.fusionConfig ?: FusionConfig(),
                                bookmarkedMessageIds = loadedBookmarkIds,
                                persona = currentPersona,
                                showTokenCounter = currentShowTokenCounter
                            )
                            val modelsMatchProvider = base.availableModels.all {
                                it.providerId == conversation.providerId
                            }
                            val updated = base.copy(
                                conversationTitle = conversation.title,
                                conversationIcon = conversation.icon,
                                isEphemeral = conversation.isEphemeral,
                                isMemoryOff = conversation.memoryDisabled,
                                isArchived = conversation.isArchived,
                                providerName = providers.find { it.id == conversation.providerId }?.name
                                    ?: "Unknown provider",
                                messages = messageItems,
                                availableModels = if (modelsMatchProvider) base.availableModels else emptyList(),
                                isLoadingModels = modelsMatchProvider && base.isLoadingModels,
                                hasBranches = hasBranches
                            )
                            val draftUsage = buildContextWindowUsage(
                                modelName = updated.modelName,
                                messages = emptyList(),
                                inputText = updated.inputText,
                                pendingAttachments = updated.pendingAttachments,
                                availableModels = updated.availableModels,
                                quotedMessage = updated.quotedMessage
                            )
                            updated.copy(contextWindowUsage = draftUsage.copy(
                                usedTokens = historyTokens + draftUsage.usedTokens
                            ))
                        }

                        // Scroll only when a message is added to the chat on screen. The first load is
                        // positioned by the screen itself, and the count is taken after filtering:
                        // during a regenerate the old answer is still stored, so counting it asked
                        // for a scroll on every save and the list kept jumping.
                        val previousMessageCount = sameConversation?.messages?.size
                        if (previousMessageCount != null && filteredMessages.size > previousMessageCount) {
                            _events.emit(ChatEvent.ScrollToBottom)
                        }

                        // Auto-send logic: if navigated with autoSend=true, trigger regenerate once
                        if (autoSend && !autoSendTriggered && _uiState.value is ChatUiState.Success) {
                            autoSendTriggered = true
                            regenerateResponse(overrideModelName = overrideModel)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.value = ChatUiState.Error(
                    message = ChatErrorCopy.COULD_NOT_LOAD_CONVERSATION
                )
            }
        }
    }

    /**
     * Loads the persona associated with the conversation (if any).
     */
    private fun loadPersona() {
        viewModelScope.launch {
            try {
                val conversation = getConversationsUseCase.getConversation(conversationId)
                val personaId = conversation?.personaId
                if (personaId != null) {
                    currentPersona = managePersonasUseCase.getPersonaById(personaId)
                    updateSuccess { currentState ->
                        currentState.copy(persona = currentPersona)
                    }
                }
            } catch (_: Exception) {
                // Persona loading is non-critical
            }
        }
    }

    /**
     * Loads the system prompt from preferences.
     */
    private fun loadSystemPrompt() {
        viewModelScope.launch {
            appPreferences.systemPrompt.collect { prompt ->
                currentSystemPrompt = prompt
                updateSuccess { currentState ->
                    currentState.withUpdatedContextWindowUsage()
                }
            }
        }
    }

    /**
     * Loads the haptics preference and updates UI state when it changes.
     */
    private fun loadHapticsPreference() {
        viewModelScope.launch {
            combine(
                appPreferences.hapticsEnabled,
                appPreferences.chatHapticsEnabled
            ) { globalEnabled, chatEnabled -> globalEnabled && chatEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    currentHapticsEnabled = enabled
                    updateSuccess { currentState ->
                        currentState.copy(hapticsEnabled = enabled)
                    }
                }
        }
    }

    /**
     * Loads the reasoning effort preference and updates UI state when it changes.
     */
    private fun loadReasoningEffort() {
        viewModelScope.launch {
            appPreferences.reasoningEffort.collect { effort ->
                currentReasoningEffort = effort
                updateSuccess { currentState ->
                    currentState.copy(reasoningEffort = effort)
                }
            }
        }
    }

    /**
     * Loads the beautiful model names preference and updates UI state when it changes.
     */
    private fun loadBeautifulModelNamesPreference() {
        viewModelScope.launch {
            appPreferences.beautifulModelNamesEnabled.collect { enabled ->
                currentBeautifulModelNamesEnabled = enabled
                updateSuccess { currentState ->
                    currentState.copy(beautifulModelNamesEnabled = enabled)
                }
            }
        }
    }

    /**
     * Loads the always show thinking preference and updates UI state when it changes.
     */
    private fun loadAlwaysShowThinkingPreference() {
        viewModelScope.launch {
            appPreferences.alwaysShowThinking.collect { enabled ->
                currentAlwaysShowThinking = enabled
                updateSuccess { currentState ->
                    currentState.copy(alwaysShowThinking = enabled)
                }
            }
        }
    }

    /**
     * Loads the show token counter preference and updates UI state when it changes.
     */
    private fun loadShowTokenCounterPreference() {
        viewModelScope.launch {
            appPreferences.showTokenCounter.collect { enabled ->
                currentShowTokenCounter = enabled
                updateSuccess { currentState ->
                    currentState.copy(showTokenCounter = enabled)
                }
            }
        }
    }

    /**
     * Loads web search preferences.
     */
    private fun loadWebSearchPreferences() {
        viewModelScope.launch {
            appPreferences.webSearchEnabled.collect { enabled ->
                currentWebSearchEnabled = enabled
            }
        }
        viewModelScope.launch {
            appPreferences.webSearchProvider.collect { provider ->
                currentWebSearchProvider = try {
                    WebSearchProvider.valueOf(provider)
                } catch (_: Exception) {
                    WebSearchProvider.EXA
                }
            }
        }
        viewModelScope.launch {
            appPreferences.searxngBaseUrl.collect { url ->
                currentSearxngBaseUrl = url
            }
        }
        viewModelScope.launch {
            appPreferences.webSearchMaxResults.collect { maxResults ->
                currentWebSearchMaxResults = maxResults
            }
        }
    }

    private suspend fun buildCurrentWebSearchConfig(): WebSearchConfig {
        if (!currentWebSearchEnabled) {
            return WebSearchConfig()
        }

        val apiKey = if (currentWebSearchProvider == WebSearchProvider.EXA) {
            encryptedPreferences.getApiKey("web_search_exa") ?: ""
        } else {
            ""
        }

        return WebSearchConfig(
            isEnabled = true,
            provider = currentWebSearchProvider,
            apiKey = apiKey,
            maxResults = currentWebSearchMaxResults,
            searxngBaseUrl = currentSearxngBaseUrl
        )
    }

    /**
     * Changes the loaded state atomically. Streaming, bookmark and database writers run on other
     * threads, so reading the state and assigning a copy later could undo what they just wrote
     * (for example bring back "streaming" after the reply had finished).
     */
    private inline fun updateSuccess(transform: (ChatUiState.Success) -> ChatUiState.Success) {
        _uiState.update { state -> if (state is ChatUiState.Success) transform(state) else state }
    }

    /**
     * Updates the input text.
     */
    fun updateInputText(text: String) {
        updateSuccess { currentState ->
            currentState.withUpdatedContextWindowUsage(inputText = text)
        }
    }

    /**
     * Quotes a message for reply — sets quoted message state and prefills input context.
     * The quoted text is shown as a preview above the input and prepended on send.
     */
    fun quoteMessage(messageId: String) {
        val currentState = _uiState.value
        if (currentState is ChatUiState.Success) {
            val message = currentState.messages.find { it.message.id == messageId }?.message
            if (message != null && message.content.isNotEmpty()) {
                updateSuccess { latest -> latest.withUpdatedContextWindowUsage(quotedMessage = message) }
            }
        }
    }

    /**
     * Clears the currently quoted message.
     */
    fun clearQuote() {
        updateSuccess { currentState ->
            currentState.withUpdatedContextWindowUsage(quotedMessage = null)
        }
    }

    private fun resolveGroupPosition(
        messages: List<Message>,
        index: Int
    ): MessageGroupPosition {
        val message = messages[index]
        if (message.role == MessageRole.SYSTEM) {
            return MessageGroupPosition.Single
        }

        val previous = messages.getOrNull(index - 1)
        val next = messages.getOrNull(index + 1)

        val groupedWithPrevious = previous?.let { isGroupedMessage(message, it) } ?: false
        val groupedWithNext = next?.let { isGroupedMessage(next, message) } ?: false

        return when {
            groupedWithPrevious && groupedWithNext -> MessageGroupPosition.Middle
            groupedWithPrevious -> MessageGroupPosition.Last
            groupedWithNext -> MessageGroupPosition.First
            else -> MessageGroupPosition.Single
        }
    }

    private fun isGroupedMessage(
        current: Message,
        other: Message
    ): Boolean {
        if (current.role != other.role || current.role == MessageRole.SYSTEM) {
            return false
        }

        val timeGap = abs(current.createdAt - other.createdAt)
        return timeGap <= MESSAGE_GROUP_TIME_WINDOW_MS
    }

    private fun buildContextWindowUsage(
        modelName: String,
        messages: List<Message>,
        inputText: String,
        pendingAttachments: List<Attachment>,
        availableModels: List<AiModel>,
        quotedMessage: Message? = null
    ): ContextWindowUsage {
        val explicitWindow = availableModels.firstOrNull { model ->
            model.id == modelName || model.name == modelName
        }?.contextWindowTokens
        return ContextWindowEstimator.estimate(
            messages = messages,
            draft = draftTextForContext(inputText, quotedMessage),
            pendingAttachments = pendingAttachments,
            systemPrompt = currentSystemPrompt,
            modelName = modelName,
            explicitContextWindowTokens = explicitWindow
        )
    }

    private fun ChatUiState.Success.withUpdatedContextWindowUsage(
        inputText: String = this.inputText,
        pendingAttachments: List<Attachment> = this.pendingAttachments,
        modelName: String = this.modelName,
        availableModels: List<AiModel> = this.availableModels,
        quotedMessage: Message? = this.quotedMessage
    ): ChatUiState.Success {
        return copy(
            inputText = inputText,
            pendingAttachments = pendingAttachments,
            modelName = modelName,
            availableModels = availableModels,
            quotedMessage = quotedMessage,
            contextWindowUsage = buildContextWindowUsage(
                modelName = modelName,
                messages = emptyList(),
                inputText = inputText,
                pendingAttachments = pendingAttachments,
                availableModels = availableModels,
                quotedMessage = quotedMessage
            ).let { draft -> draft.copy(usedTokens = draft.usedTokens + historyTokensOf(messages)) }
        )
    }

    /**
     * Tokens of the messages already in the chat. This runs on every key press, so the count is
     * kept for as long as the list is the same instance instead of splitting every message again.
     */
    private fun historyTokensOf(items: List<MessageUiItem>): Int {
        historyTokensMemo?.let { (known, tokens) -> if (known === items) return tokens }
        val tokens = ContextWindowEstimator.estimate(
            messages = items.map { it.message },
            draft = "",
            pendingAttachments = emptyList(),
            systemPrompt = "",
            modelName = ""
        ).usedTokens
        historyTokensMemo = items to tokens
        return tokens
    }

    private fun draftTextForContext(inputText: String, quotedMessage: Message?): String {
        return quotedMessage?.content?.takeIf { it.isNotBlank() }?.let { quoted ->
            "$quoted\n\n$inputText"
        } ?: inputText
    }

    /**
     * Adds an image attachment to the pending attachments list.
     *
     * @param attachment The attachment to add
     */
    fun addAttachment(attachment: Attachment) {
        updateSuccess { currentState ->
            currentState.withUpdatedContextWindowUsage(
                pendingAttachments = currentState.pendingAttachments + attachment
            )
        }
    }

    /**
     * Removes an image attachment from the pending attachments list.
     *
     * @param attachment The attachment to remove
     */
    fun removeAttachment(attachment: Attachment) {
        updateSuccess { currentState ->
            currentState.withUpdatedContextWindowUsage(
                pendingAttachments = currentState.pendingAttachments.filter { it.id != attachment.id }
            )
        }
    }

    /**
     * Clears all pending attachments.
     */
    fun clearAttachments() {
        updateSuccess { currentState ->
            currentState.withUpdatedContextWindowUsage(pendingAttachments = emptyList())
        }
    }

    /**
     * Sends the current message.
     * If fusion mode is enabled, delegates to sendFusionMessage instead.
     */
    fun sendMessage() {
        sendCurrentInput(forceImageGeneration = false)
    }

    /**
     * Generates an image from the current input using the default image model.
     */
    fun generateImage() {
        sendCurrentInput(forceImageGeneration = true)
    }

    private fun isImageGenerationModelId(modelId: String): Boolean {
        val model = modelId.substringAfter('/', modelId).lowercase()
        return model.startsWith("gpt-image-") || model == "gpt-image-2"
    }

    private fun sendCurrentInput(forceImageGeneration: Boolean) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        val selectedModelIsImage = isImageGenerationModelId(currentState.modelName)
        val shouldGenerateImage = forceImageGeneration || selectedModelIsImage
        if (shouldGenerateImage && currentState.inputText.isBlank()) {
            viewModelScope.launch {
                _events.emit(ChatEvent.ShowSnackbar("Describe the image you want to create first"))
            }
            return
        }
        if (!shouldGenerateImage && !currentState.canSend) return
        if (shouldGenerateImage && currentState.isStreaming) return
        if (shouldGenerateImage && currentState.hasAttachments) {
            viewModelScope.launch {
                _events.emit(ChatEvent.ShowSnackbar(
                    "Image generation supports text only. Remove the attached images or switch to a chat model."
                ))
            }
            return
        }

        // If fusion is enabled and configured, use fusion flow
        if (!shouldGenerateImage && currentState.fusionConfig.isEnabled &&
            currentState.fusionConfig.selectedModels.size >= 2 &&
            currentState.fusionConfig.judgeModel != null
        ) {
            sendFusionMessage()
            return
        }

        val messageContent = currentState.inputText.trim()
        val attachments = if (shouldGenerateImage) emptyList() else currentState.pendingAttachments.toList()
        val quotedMessage = if (shouldGenerateImage) null else currentState.quotedMessage
        val imageModelOverride = currentState.modelName.takeIf { selectedModelIsImage }

        val finalContent = withQuote(messageContent, quotedMessage)

        // Clear input, attachments, and quote immediately
        updateSuccess { latest -> latest.withUpdatedContextWindowUsage(
            inputText = "",
            pendingAttachments = emptyList()
        ).copy(
            streamingState = StreamingState.Starting,
            quotedMessage = null
        ) }

        val targetConversationId = currentState.conversationId
        val userMessageSaved = AtomicBoolean(false)

        // Use applicationScope so streaming survives navigation away / ViewModel destruction.
        streamingJob = applicationScope.launch(ioDispatcher) {
            try {
                val webSearchConfig = buildCurrentWebSearchConfig()

                sendMessageUseCase(
                    conversationId = targetConversationId,
                    userContent = finalContent,
                    attachments = attachments,
                    systemPrompt = currentSystemPrompt,
                    reasoningEffort = currentReasoningEffort,
                    webSearchConfig = webSearchConfig,
                    forceImageGeneration = shouldGenerateImage,
                    imageModelOverride = imageModelOverride,
                    onUserMessageSaved = { userMessageSaved.set(true) }
                ).collect { state ->
                    updateStreamingState(state, targetConversationId)
                    if (state is StreamingState.Completed) {
                        appNotificationManager.notifyChatResponseComplete(
                            conversationId = targetConversationId,
                            preview = state.finalContent
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateStreamingState(
                    StreamingState.Error(error = e),
                    targetConversationId
                )
            }
        }.also { job ->
            // Also runs if Stop cancels the coroutine before its body ever starts.
            job.invokeOnCompletion {
                if (!userMessageSaved.get()) restoreUnsentDraft(currentState)
            }
        }
    }

    /** The text that is sent: the quoted message as a block quote, then what the user typed. */
    private fun withQuote(content: String, quotedMessage: Message?): String {
        if (quotedMessage == null) return content
        val quotedLines = quotedMessage.content.lines().joinToString("\n") { "> $it" }
        return "$quotedLines\n\n$content"
    }

    /** Only the persistence acknowledgement can transfer a draft's file ownership. */
    private fun restoreUnsentDraft(draft: ChatUiState.Success) {
        synchronized(composerLock) {
            val current = _uiState.value
            if (isCleared || current !is ChatUiState.Success ||
                current.conversationId != draft.conversationId ||
                activeConversationId.value != draft.conversationId
            ) {
                draft.pendingAttachments.forEach { AttachmentImporter.discard(appContext, it) }
                return
            }
            _uiState.update { state ->
                if (state !is ChatUiState.Success || state.conversationId != draft.conversationId) {
                    state
                } else {
                    val pending = (state.pendingAttachments + draft.pendingAttachments).distinctBy { it.uri }
                    state.withUpdatedContextWindowUsage(
                        inputText = state.inputText.ifEmpty { draft.inputText },
                        pendingAttachments = pending,
                        quotedMessage = state.quotedMessage ?: draft.quotedMessage
                    )
                }
            }
        }
    }

    /**
     * Updates the streaming state in the UI.
     */
    private fun updateStreamingState(state: StreamingState, expectedConversationId: String? = null) {
        if (expectedConversationId != null && activeConversationId.value != expectedConversationId) return
        // Clear regenerating ID when streaming completes or errors
        if (state is StreamingState.Completed || state is StreamingState.Error || state is StreamingState.Cancelled) {
            regeneratingMessageId = null
            lastStreamingUiUpdateMs = 0L
            lastStreamingUiMessageId = null
        }

        val stateForUi = when (state) {
            is StreamingState.Streaming -> {
                val now = System.currentTimeMillis()
                val sameMessage = lastStreamingUiMessageId == state.messageId
                if (sameMessage && now - lastStreamingUiUpdateMs < STREAMING_UI_UPDATE_INTERVAL_MS) {
                    return
                }
                lastStreamingUiUpdateMs = now
                lastStreamingUiMessageId = state.messageId
                // Message text is rendered from the throttled Room stream; keeping the
                // large accumulated string here just forces extra StateFlow equality work.
                StreamingState.Streaming(content = "", thinkingContent = null, messageId = state.messageId)
            }
            is StreamingState.Completed -> StreamingState.Idle
            is StreamingState.Error -> StreamingState.Error(
                error = state.error,
                partialContent = null,
                messageId = state.messageId,
                httpStatus = state.httpStatus
            )
            is StreamingState.Cancelled -> StreamingState.Cancelled(
                partialContent = null,
                messageId = state.messageId
            )
            else -> state
        }

        _uiState.update { currentState ->
            if (currentState is ChatUiState.Success &&
                (expectedConversationId == null || currentState.conversationId == expectedConversationId)
            ) {
                // An Error re-derives the errored flag of every item: the use case's Room
                // write (isStreaming = false) and this emission race, and whichever lands
                // last must leave a thinking-only failed reply marked errored (isErroredReply).
                val messages = if (stateForUi is StreamingState.Error) {
                    currentState.messages.map { item ->
                        val errored = isErroredReply(item.message, item.isLastAssistantMessage, stateForUi)
                        if (errored == item.isErrored) item else item.copy(isErrored = errored)
                    }
                } else {
                    currentState.messages
                }
                currentState.copy(streamingState = stateForUi, messages = messages)
            } else {
                currentState
            }
        }

        // Show error message to user when streaming error occurs
        if (state is StreamingState.Error) {
            viewModelScope.launch {
                // Classified failures (HTTP status, connectivity) show the class line the
                // bubble shows; unclassified ones keep their own text as the only diagnostic.
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.snackbar(state)
                    )
                )
            }
        }
    }

    /**
     * Cancels the current streaming request.
     */
    fun cancelStreaming() {
        val currentState = _uiState.value as? ChatUiState.Success
        streamingJob?.cancel()
        streamingJob = null
        fusionJob?.cancel()
        fusionJob = null
        sendMessageUseCase.cancel(activeConversationId.value)
        regenerateResponseUseCase.cancel(activeConversationId.value)
        regeneratingMessageId = null

        if (currentState != null) {
            val streamingMessages = currentState.messages
                .map { it.message }
                .filter { it.isStreaming }

            val updatedMessages = currentState.messages.mapNotNull { item ->
                val message = item.message
                when {
                    !message.isStreaming -> item
                    shouldRemoveCancelledPlaceholder(message) -> null
                    else -> item.copy(message = message.copy(isStreaming = false))
                }
            }

            // Cancellation can restore an unsaved draft synchronously. Keep that
            // latest composer state instead of copying the pre-cancel snapshot.
            _uiState.update { latest ->
                if (latest is ChatUiState.Success && latest.conversationId == currentState.conversationId) {
                    latest.copy(
                        messages = updatedMessages,
                        streamingState = StreamingState.Idle,
                        isFusionRunning = false,
                        fusionResult = null
                    )
                } else latest
            }

            if (streamingMessages.isNotEmpty()) {
                viewModelScope.launch(ioDispatcher) {
                    streamingMessages.forEach { message ->
                        runCatching {
                            if (shouldRemoveCancelledPlaceholder(message)) {
                                conversationRepository.deleteMessage(message.id)
                            } else {
                                conversationRepository.setMessageStreaming(message.id, false)
                            }
                        }
                    }
                }
            }
            return
        }

        updateSuccess { currentStateFallback ->
            currentStateFallback.copy(
                streamingState = StreamingState.Idle,
                isFusionRunning = false,
                fusionResult = null
            )
        }
    }

    private fun shouldRemoveCancelledPlaceholder(message: Message): Boolean {
        return message.role == MessageRole.ASSISTANT &&
            message.content.isBlank() &&
            message.thinkingContent.isNullOrBlank() &&
            !message.hasAttachments
    }

    /**
     * Copies a message content to clipboard.
     */
    fun copyMessage(content: String) {
        viewModelScope.launch {
            // The actual clipboard operation will be handled by the UI
            _events.emit(ChatEvent.MessageCopied)
        }
    }

    /**
     * Navigates back to the conversations list.
     */
    fun navigateBack() {
        viewModelScope.launch {
            val conversation = getConversationsUseCase.getConversation(activeConversationId.value)
            if (conversation?.isEphemeral == true) {
                val hasActiveStreamingMessage = conversationRepository
                    .getMessages(activeConversationId.value)
                    .any { it.isStreaming }

                if (hasActiveStreamingMessage) {
                    // Let background image/chat generation finish and make the chat visible
                    // from the home screen while it is still active.
                    conversationRepository.updateConversation(
                        conversation.copy(isEphemeral = false)
                    )
                } else {
                    cancelStreaming()
                    runCatching {
                        conversationRepository.deleteConversation(conversation.parentId ?: conversation.id)
                    }
                }
            }
            _events.emit(ChatEvent.NavigateBack)
        }
    }

    /**
     * Loads available models from the provider.
     */
    fun loadModels() {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (currentState.isLoadingModels) return

        updateSuccess { latest -> latest.copy(isLoadingModels = true) }

        viewModelScope.launch {
            try {
                val conversation = getConversationsUseCase.getConversation(activeConversationId.value)
                if (conversation == null) {
                    updateSuccess { latest -> latest.copy(isLoadingModels = false) }
                    return@launch
                }

                val provider = manageProvidersUseCase.getProvider(conversation.providerId)
                if (provider == null) {
                    updateSuccess { updatedState ->
                        updatedState.withUpdatedContextWindowUsage(
                            availableModels = emptyList()
                        ).copy(isLoadingModels = false)
                    }
                    _events.emit(
                        ChatEvent.ShowSnackbar(
                            message = "Current provider is missing. Check provider settings."
                        )
                    )
                    return@launch
                }

                val modelsResult = manageProvidersUseCase.fetchModels(provider.id)
                val models = modelsResult.getOrElse { emptyList() }
                    .filterNot { isImageGenerationModelId(it.id) }
                    .map { model -> model.copy(providerId = provider.id) }

                updateSuccess { updatedState ->
                    updatedState.withUpdatedContextWindowUsage(
                        availableModels = models
                    ).copy(isLoadingModels = false)
                }

                modelsResult.exceptionOrNull()?.let { error ->
                    _events.emit(
                        ChatEvent.ShowSnackbar(
                            message = ChatErrorCopy.action(error, ChatErrorCopy.couldNotLoadModels(provider.name))
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateSuccess { updatedState ->
                    updatedState.copy(isLoadingModels = false)
                }
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_LOAD_MODELS)
                    )
                )
            }
        }
    }

    /**
     * Changes the model for this conversation.
     */
    fun changeModel(model: AiModel) {
        if ((_uiState.value as? ChatUiState.Success)?.isStreaming != false) return
        viewModelScope.launch {
            try {
                getConversationsUseCase.updateConversationProviderAndModel(
                    conversationId = activeConversationId.value,
                    providerId = model.providerId,
                    modelName = model.id
                )

                updateSuccess { currentState ->
                    currentState.withUpdatedContextWindowUsage(modelName = model.id)
                }

                // Save as last used model if the setting is enabled
                if (appPreferences.rememberLastModel.first()) {
                    appPreferences.setLastUsedModel(model.id)
                }

                _events.emit(ChatEvent.ModelChanged(model.name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_CHANGE_MODEL)
                    )
                )
            }
        }
    }

    /**
     * Updates the reasoning effort preference.
     */
    fun updateReasoningEffort(effort: ReasoningEffort) {
        currentReasoningEffort = effort
        updateSuccess { currentState ->
            currentState.copy(reasoningEffort = effort)
        }
        viewModelScope.launch {
            appPreferences.setReasoningEffort(effort)
        }
    }

    /**
     * Regenerates the last AI response.
     *
     * @param overrideModelName Optional model name to use instead of conversation default
     */
    fun regenerateResponse(overrideModelName: String? = null) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (currentState.isStreaming) return

        // Immediately remove the last assistant message from the UI to prevent
        // ghosting while the database deletion propagates via Flow.
        // Without this, the old reply stays visible for a few frames alongside
        // the streaming indicator, creating a "previous reply in background" artifact.
        val filteredMessages = currentState.messages.toMutableList().also { list ->
            val lastAssistantIdx = list.indexOfLast { it.message.role == MessageRole.ASSISTANT }
            if (lastAssistantIdx >= 0) {
                regeneratingMessageId = list[lastAssistantIdx].message.id
                list.removeAt(lastAssistantIdx)
            }
        }

        updateSuccess { latest -> latest.copy(
            streamingState = StreamingState.Starting,
            messages = filteredMessages
        ) }

        // Use applicationScope so streaming survives navigation away / ViewModel destruction.
        val targetConversationId = activeConversationId.value
        streamingJob = applicationScope.launch(ioDispatcher) {
            try {
                regenerateResponseUseCase(
                    conversationId = targetConversationId,
                    systemPrompt = currentSystemPrompt,
                    reasoningEffort = currentReasoningEffort,
                    overrideModelName = overrideModelName,
                    webSearchConfig = buildCurrentWebSearchConfig()
                ).collect { state ->
                    updateStreamingState(state, targetConversationId)
                    // Notify when completed and app is in background
                    if (state is StreamingState.Completed) {
                        appNotificationManager.notifyChatResponseComplete(
                            conversationId = targetConversationId,
                            preview = state.finalContent
                        )
                    }
                }
            } catch (e: CancellationException) {
                // Stop: cancelStreaming() has already put the UI at Idle. Treating the
                // cancellation as a failure re-armed the errored state and raised a snackbar
                // carrying the coroutine's cancellation text.
                throw e
            } catch (e: Exception) {
                // updateStreamingState raises the one classified snackbar for an Error; a
                // second, unclassified "Failed to regenerate response" line doubled it.
                updateStreamingState(
                    StreamingState.Error(
                        error = e,
                        partialContent = null,
                        messageId = null
                    ),
                    targetConversationId
                )
            }
        }
    }

    /**
     * Creates a branch from the conversation at the specified message.
     * The branch includes all messages up to and including the target message.
     *
     * @param messageId The ID of the message to branch from
     */
    fun branchFromMessage(messageId: String) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (currentState.isStreaming) return

        viewModelScope.launch {
            try {
                val newConversationId = branchConversationUseCase(
                    sourceConversationId = activeConversationId.value,
                    upToMessageId = messageId
                )
                _events.emit(ChatEvent.NavigateToBranch(newConversationId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_BRANCH)
                    )
                )
            }
        }
    }

    // ========== Edit & Resend ==========

    /**
     * Starts editing a user message.
     */
    fun startEditingMessage(messageId: String) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        // Edit-and-resend branches and auto-sends; like regenerate, branch and redo it
        // waits for the reply in flight (the screen hides the action meanwhile).
        if (currentState.isStreaming) return
        val message = currentState.messages.find { it.message.id == messageId }?.message ?: return
        updateSuccess { latest -> latest.copy(
            editingMessageId = messageId,
            editingText = message.content
        ) }
    }

    /**
     * Updates the editing text.
     */
    fun updateEditingText(text: String) {
        updateSuccess { currentState ->
            currentState.copy(editingText = text)
        }
    }

    /**
     * Cancels the current editing operation.
     */
    fun cancelEditing() {
        updateSuccess { currentState ->
            currentState.copy(editingMessageId = null, editingText = "")
        }
    }

    /**
     * Submits the edited message by creating a branch.
     */
    fun submitEditedMessage() {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        val editingMessageId = currentState.editingMessageId ?: return
        if (currentState.isStreaming) {
            // The editor was open before a reply started (regenerate, a composer send).
            // Keep the draft; say why nothing happened instead of branching under a stream.
            viewModelScope.launch {
                _events.emit(ChatEvent.ShowSnackbar(message = EDIT_WHILE_STREAMING_NOTICE))
            }
            return
        }
        val editedText = currentState.editingText.trim()
        if (editedText.isEmpty()) return

        val messages = currentState.messages.map { it.message }
        val editingIndex = messages.indexOfFirst { it.id == editingMessageId }
        if (editingIndex == -1) return

        if (editingIndex == 0) {
            viewModelScope.launch {
                _events.emit(ChatEvent.ShowSnackbar(
                    // CopyRules: a phrase never opens with "Cannot" (banned verb family).
                    message = "The first message cannot be edited"
                ))
            }
            return
        }

        val branchFromId = messages[editingIndex - 1].id
        // Editing rewrites the text only; the images the user attached stay with
        // the message. They are shared files, so the copy is reference-counted.
        val originalAttachments = messages[editingIndex].attachments

        // Clear editing state
        updateSuccess { latest -> latest.copy(editingMessageId = null, editingText = "") }
        val sourceConversationId = activeConversationId.value

        viewModelScope.launch {
            try {
                val newConversationId = branchConversationUseCase(
                    sourceConversationId = sourceConversationId,
                    upToMessageId = branchFromId
                )

                val editedMessage = Message(
                    id = java.util.UUID.randomUUID().toString(),
                    conversationId = newConversationId,
                    role = MessageRole.USER,
                    content = editedText,
                    attachments = originalAttachments
                )
                conversationRepository.addMessage(editedMessage)

                _events.emit(ChatEvent.NavigateToBranch(
                    conversationId = newConversationId,
                    autoSend = true
                ))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The editor was closed optimistically above; a failed branch must hand the
                // edited text back instead of discarding it with the snackbar (W7 walk).
                _uiState.update { state ->
                    if (state is ChatUiState.Success &&
                        state.conversationId == sourceConversationId &&
                        state.editingMessageId == null
                    ) {
                        state.copy(editingMessageId = editingMessageId, editingText = currentState.editingText)
                    } else state
                }
                _events.emit(ChatEvent.ShowSnackbar(
                    message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_RESEND_EDIT)
                ))
            }
        }
    }

    /**
     * Shows export options for the conversation.
     */
    fun showExportOptions() {
        updateSuccess { currentState ->
            currentState.copy(showExportSheet = true)
        }
    }

    /**
     * Hides the export options bottom sheet.
     */
    fun hideExportOptions() {
        updateSuccess { currentState ->
            currentState.copy(showExportSheet = false, isExporting = false)
        }
    }

    /**
     * Exports the conversation in the specified format.
     *
     * @param format The export format to use
     */
    fun exportConversation(format: ExportConversationUseCase.ExportFormat) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (currentState.isExporting) return

        updateSuccess { latest -> latest.copy(isExporting = true) }

        viewModelScope.launch {
            try {
                val result = exportConversationUseCase(activeConversationId.value, format)
                result.fold(
                    onSuccess = { exportResult ->
                        // Hide the export sheet first
                        updateSuccess { updatedState ->
                            updatedState.copy(
                                showExportSheet = false,
                                isExporting = false
                            )
                        }
                        // Emit share event
                        _events.emit(
                            ChatEvent.ShareContent(
                                content = exportResult.content,
                                filename = exportResult.filename,
                                mimeType = exportResult.mimeType
                            )
                        )
                    },
                    onFailure = { error ->
                        updateSuccess { updatedState ->
                            updatedState.copy(isExporting = false)
                        }
                        _events.emit(
                            ChatEvent.ShowSnackbar(
                                message = ChatErrorCopy.action(error, ChatErrorCopy.COULD_NOT_EXPORT)
                            )
                        )
                    }
                )
            } catch (e: Exception) {
                updateSuccess { updatedState ->
                    updatedState.copy(isExporting = false)
                }
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_EXPORT)
                    )
                )
            }
        }
    }

    /**
     * Loads sibling branch info for redo-with-model navigation.
     * Observes sibling branches and computes SiblingInfo for the last assistant message.
     * Re-evaluates when activeConversationId changes (inline sibling switching).
     */
    private fun loadSiblings() {
        viewModelScope.launch {
            try {
                activeConversationId.collectLatest { currentId ->
                    val conversation = getConversationsUseCase.getConversation(currentId)
                    if (conversation == null) {
                        siblingInfo = null
                        refreshSiblingInfoInState()
                        return@collectLatest
                    }

                    // Only load siblings for conversations that have a branchSourceMessageId,
                    // or for root conversations that might be parents of sibling branches
                    val parentId: String
                    val branchSourceMsgId: String

                    when {
                        conversation.branchSourceMessageId != null -> {
                            // This is a branch with sibling tracking
                            parentId = conversation.parentId ?: run {
                                siblingInfo = null
                                refreshSiblingInfoInState()
                                return@collectLatest
                            }
                            branchSourceMsgId = conversation.branchSourceMessageId
                        }
                        conversation.parentId == null -> {
                            // This is a root conversation — check if any branches have it as parent
                            parentId = conversation.id
                            val messages = getConversationsUseCase.getMessages(currentId)
                            val lastUserMessage = messages.lastOrNull { it.role == MessageRole.USER }
                            if (lastUserMessage == null) {
                                siblingInfo = null
                                refreshSiblingInfoInState()
                                return@collectLatest
                            }
                            branchSourceMsgId = lastUserMessage.id
                        }
                        else -> {
                            // Branch without branchSourceMessageId (legacy branch), no sibling nav
                            siblingInfo = null
                            refreshSiblingInfoInState()
                            return@collectLatest
                        }
                    }

                    getConversationsUseCase.observeSiblingBranches(parentId, branchSourceMsgId)
                        .collect { siblings ->
                            if (siblings.isEmpty()) {
                                siblingInfo = null
                                refreshSiblingInfoInState()
                                return@collect
                            }

                            // Build sibling list: root/parent is always index 0
                            val entries = mutableListOf<SiblingEntry>()

                            if (conversation.parentId == null) {
                                // Root conversation: add itself as the first entry
                                val rootMessages = getConversationsUseCase.getMessages(currentId)
                                val rootLastAssistant = rootMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                                entries.add(SiblingEntry(
                                    conversationId = conversation.id,
                                    modelName = rootLastAssistant?.modelName ?: conversation.modelName
                                ))
                            } else {
                                // Branch: add the parent as the first entry
                                val parent = getConversationsUseCase.getConversation(parentId)
                                if (parent != null) {
                                    val parentMessages = getConversationsUseCase.getMessages(parentId)
                                    val parentLastAssistant = parentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                                    entries.add(SiblingEntry(
                                        conversationId = parent.id,
                                        modelName = parentLastAssistant?.modelName ?: parent.modelName
                                    ))
                                }
                            }

                            // Add all sibling branches (use response model name, not conversation model)
                            for (sibling in siblings) {
                                val siblingMessages = getConversationsUseCase.getMessages(sibling.id)
                                val siblingLastAssistant = siblingMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                                entries.add(SiblingEntry(
                                    conversationId = sibling.id,
                                    modelName = siblingLastAssistant?.modelName ?: sibling.modelName
                                ))
                            }

                            val totalCount = entries.size
                            if (totalCount <= 1) {
                                siblingInfo = null
                                refreshSiblingInfoInState()
                                return@collect
                            }

                            val currentIndex = entries.indexOfFirst { it.conversationId == currentId }
                            if (currentIndex == -1) {
                                siblingInfo = null
                                refreshSiblingInfoInState()
                                return@collect
                            }

                            siblingInfo = SiblingInfo(
                                currentIndex = currentIndex,
                                totalCount = totalCount,
                                siblings = entries
                            )
                            refreshSiblingInfoInState()
                        }
                }
            } catch (_: Exception) {
                // Silently fail — sibling navigation is optional
            }
        }
    }

    /**
     * Refreshes siblingInfo on the last assistant message in current UI state.
     */
    private fun refreshSiblingInfoInState() {
        updateSuccess { state ->
            state.copy(
                messages = state.messages.map { item ->
                    if (item.isLastAssistantMessage) item.copy(siblingInfo = siblingInfo) else item
                }
            )
        }
    }

    /**
     * Shows the redo model picker for the given assistant message.
     */
    fun showRedoModelPicker(messageId: String) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (currentState.isStreaming) return

        updateSuccess { latest -> latest.copy(
            showRedoModelPicker = true,
            redoTargetMessageId = messageId
        ) }

        // Ensure models are loaded
        if (currentState.availableModels.isEmpty()) {
            loadModels()
        }
    }

    /**
     * Hides the redo model picker.
     */
    fun hideRedoModelPicker() {
        updateSuccess { currentState ->
            currentState.copy(
                showRedoModelPicker = false,
                redoTargetMessageId = null
            )
        }
    }

    /**
     * Redo the response with a different model.
     * Creates a branch and navigates to it with autoSend=true.
     */
    fun redoWithModel(model: AiModel) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (currentState.isStreaming) return

        val targetMessageId = currentState.redoTargetMessageId ?: return

        // Hide picker immediately
        updateSuccess { latest -> latest.copy(
            showRedoModelPicker = false,
            redoTargetMessageId = null
        ) }

        viewModelScope.launch {
            try {
                val newConversationId = redoWithModelUseCase(
                    conversationId = activeConversationId.value,
                    targetAssistantMessageId = targetMessageId,
                    newModelName = model.id
                )
                _events.emit(ChatEvent.NavigateToBranch(
                    conversationId = newConversationId,
                    autoSend = true,
                    overrideModel = model.id
                ))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_REDO)
                    )
                )
            }
        }
    }

    /**
     * Navigates to a sibling conversation inline (no page navigation).
     * Switches the active conversation and triggers a slide animation.
     *
     * @param targetConversationId The conversation ID to switch to
     * @param direction -1 for previous (slide from left), 1 for next (slide from right)
     */
    fun navigateToSibling(targetConversationId: String, direction: Int) {
        // Stop only reaches the chat on screen, so never leave one while its reply is arriving.
        if ((_uiState.value as? ChatUiState.Success)?.isStreaming == true) return
        updateSuccess { it.copy(slideDirection = direction) }
        activeConversationId.value = targetConversationId
    }

    // ========== Bookmark Operations ==========

    /**
     * Loads bookmark states for all messages in the current conversation.
     * Observes bookmark changes reactively to keep the UI in sync.
     */
    private fun loadBookmarkStates() {
        viewModelScope.launch(ioDispatcher) {
            activeConversationId.collectLatest { currentId ->
                try {
                    val messages = getConversationsUseCase.getMessages(currentId)
                    val bookmarkedIds = mutableSetOf<String>()
                    for (message in messages) {
                        if (manageBookmarksUseCase.isMessageBookmarked(message.id)) {
                            bookmarkedIds.add(message.id)
                        }
                    }
                    loadedBookmarkIds = bookmarkedIds
                    updateSuccess { it.copy(bookmarkedMessageIds = bookmarkedIds) }
                } catch (_: Exception) {
                    // Bookmark state loading is best-effort
                }
            }
        }
    }

    /**
     * Toggles the bookmark state for a message (quick bookmark with default category).
     */
    fun toggleBookmark(messageId: String) {
        viewModelScope.launch(ioDispatcher) {
            try {
                val isNowBookmarked = manageBookmarksUseCase.toggleBookmark(
                    messageId = messageId,
                    conversationId = activeConversationId.value
                )
                _uiState.update { currentState ->
                    if (currentState is ChatUiState.Success) {
                        val updatedIds = if (isNowBookmarked) {
                            currentState.bookmarkedMessageIds + messageId
                        } else {
                            currentState.bookmarkedMessageIds - messageId
                        }
                        currentState.copy(bookmarkedMessageIds = updatedIds)
                    } else currentState
                }
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = if (isNowBookmarked) "Message bookmarked" else "Bookmark removed"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_UPDATE_BOOKMARK)
                    )
                )
            }
        }
    }

    /**
     * Shows the add bookmark bottom sheet for a specific message.
     */
    fun showAddBookmarkSheet(messageId: String) {
        updateSuccess { currentState ->
            currentState.copy(
                showAddBookmarkSheet = true,
                bookmarkTargetMessageId = messageId
            )
        }
    }

    /**
     * Hides the add bookmark bottom sheet.
     */
    fun hideAddBookmarkSheet() {
        updateSuccess { currentState ->
            currentState.copy(
                showAddBookmarkSheet = false,
                bookmarkTargetMessageId = null
            )
        }
    }

    /**
     * Adds a bookmark with full metadata (category, tags, note).
     * Called from the AddBookmarkSheet.
     */
    fun addBookmarkWithDetails(
        category: BookmarkCategory,
        tags: List<String>,
        note: String?
    ) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        val messageId = currentState.bookmarkTargetMessageId ?: return

        // Hide sheet immediately
        updateSuccess { latest -> latest.copy(
            showAddBookmarkSheet = false,
            bookmarkTargetMessageId = null
        ) }

        viewModelScope.launch(ioDispatcher) {
            try {
                // Remove existing bookmark first if present
                manageBookmarksUseCase.removeBookmarkByMessageId(messageId)

                // Add new bookmark with details
                val isNowBookmarked = manageBookmarksUseCase.toggleBookmark(
                    messageId = messageId,
                    conversationId = activeConversationId.value,
                    category = category,
                    tags = tags,
                    note = note
                )
                _uiState.update { state ->
                    if (state is ChatUiState.Success) {
                        state.copy(
                            bookmarkedMessageIds = state.bookmarkedMessageIds + messageId
                        )
                    } else state
                }
                _events.emit(ChatEvent.ShowSnackbar(message = "Message bookmarked"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(
                    ChatEvent.ShowSnackbar(
                        message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_UPDATE_BOOKMARK)
                    )
                )
            }
        }
    }

    /**
     * Retries loading the conversation.
     */
    fun retry() {
        _uiState.value = ChatUiState.Loading
        loadConversation()
    }

    override fun onCleared() {
        super.onCleared()
        synchronized(composerLock) {
            isCleared = true
            discardPendingAttachments()
        }
        // Streaming now runs on applicationScope and will complete in the background.
        // We only cancel fusion jobs (which are less critical) and UI cleanup.
        fusionJob?.cancel()
        // NOTE: We intentionally do NOT cancel streamingJob here — it runs on
        // applicationScope so it can complete even after the user navigates away.
        // The use case handles DB cleanup (setMessageStreaming(false)) on completion,
        // error, or cancellation within its own flow.
    }

    /**
     * Deletes images that were picked but never sent. Leaving the screen abandons
     * the composer, so nothing can reference those files afterwards.
     */
    private fun discardPendingAttachments() {
        val pending = (_uiState.value as? ChatUiState.Success)?.pendingAttachments.orEmpty()
        pending.forEach { AttachmentImporter.discard(appContext, it) }
    }

    // ========== Fusion Methods ==========

    /**
     * Toggles fusion mode on/off.
     * When enabling, shows the model selector. When disabling, clears the config.
     */
    fun toggleFusionMode() {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return

        val isCurrentlyEnabled = currentState.fusionConfig.isEnabled

        if (isCurrentlyEnabled) {
            // Disable fusion
            updateSuccess { latest -> latest.copy(
                fusionConfig = FusionConfig(),
                showFusionModelSelector = false,
                fusionResult = null
            ) }
        } else {
            // Show the model selector to configure fusion
            updateSuccess { latest -> latest.copy(
                showFusionModelSelector = true
            ) }
            // Ensure models are loaded
            if (currentState.availableModels.isEmpty()) {
                loadModels()
            }
        }
    }

    /**
     * Shows the fusion model selector bottom sheet.
     */
    fun showFusionModelSelector() {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return

        updateSuccess { latest -> latest.copy(showFusionModelSelector = true) }

        if (currentState.availableModels.isEmpty()) {
            loadModels()
        }
    }

    /**
     * Hides the fusion model selector bottom sheet.
     */
    fun hideFusionModelSelector() {
        updateSuccess { currentState ->
            currentState.copy(showFusionModelSelector = false)
        }
    }

    /**
     * Toggles a model's selection for fusion.
     */
    fun toggleFusionModel(model: AiModel) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return

        val currentConfig = currentState.fusionConfig
        val currentSelections = currentConfig.selectedModels.toMutableList()
        val existing = currentSelections.find { it.modelName == model.id }

        if (existing != null) {
            currentSelections.remove(existing)
        } else if (currentSelections.size < 3) {
            // Look up provider for this model
            val conversation = null // We'll use the conversation's provider
            currentSelections.add(
                FusionModelSelection(
                    modelName = model.id,
                    providerId = model.providerId
                )
            )
        }

        updateSuccess { latest -> latest.copy(
            fusionConfig = currentConfig.copy(selectedModels = currentSelections)
        ) }
    }

    /**
     * Sets the judge model for fusion synthesis.
     */
    fun setFusionJudgeModel(model: AiModel) {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return

        updateSuccess { latest -> latest.copy(
            fusionConfig = currentState.fusionConfig.copy(
                judgeModel = FusionModelSelection(
                    modelName = model.id,
                    providerId = model.providerId
                )
            )
        ) }
    }

    /**
     * Confirms the fusion configuration and enables fusion mode.
     */
    fun confirmFusionConfig() {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return

        val config = currentState.fusionConfig
        if (config.selectedModels.size < 2 || config.judgeModel == null) return

        updateSuccess { latest -> latest.copy(
            fusionConfig = config.copy(isEnabled = true),
            showFusionModelSelector = false
        ) }
    }

    /**
     * Sends the current message using the fusion pipeline.
     * Queries multiple models in parallel, then synthesizes via judge model.
     */
    private fun sendFusionMessage() {
        val currentState = _uiState.value
        if (currentState !is ChatUiState.Success) return
        if (!currentState.canSend) return

        val messageContent = withQuote(currentState.inputText.trim(), currentState.quotedMessage)
        // Attachments belong to this send; hand them to the pipeline before the
        // composer clears so images are neither dropped nor left as orphan files.
        val attachments = currentState.pendingAttachments.toList()

        // Clear input immediately
        updateSuccess { latest -> latest.withUpdatedContextWindowUsage(
            inputText = "",
            pendingAttachments = emptyList(),
            quotedMessage = null
        ).copy(
            streamingState = StreamingState.Starting,
            isFusionRunning = true,
            fusionResult = null
        ) }

        val targetConversationId = currentState.conversationId
        val userMessageSaved = AtomicBoolean(false)

        fusionJob = viewModelScope.launch(ioDispatcher) {
            try {
                runFusionUseCase(
                    conversationId = targetConversationId,
                    userContent = messageContent,
                    fusionConfig = currentState.fusionConfig,
                    systemPrompt = currentSystemPrompt,
                    reasoningEffort = currentReasoningEffort,
                    attachments = attachments,
                    onUserMessageSaved = { userMessageSaved.set(true) }
                ).collect { result ->
                    _uiState.update { state ->
                        if (state is ChatUiState.Success &&
                            state.conversationId == targetConversationId
                        ) {
                            state.copy(
                                fusionResult = result,
                                streamingState = if (result.synthesizedResponse != null && !result.isSynthesizing) {
                                    StreamingState.Idle
                                } else {
                                    StreamingState.Starting
                                },
                                isFusionRunning = result.isSynthesizing || result.synthesizedResponse == null
                            )
                        } else state
                    }
                }

                _uiState.update { state ->
                    if (state is ChatUiState.Success &&
                        state.conversationId == targetConversationId
                    ) {
                        state.copy(
                            streamingState = StreamingState.Idle,
                            isFusionRunning = false
                        )
                    } else state
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (state is ChatUiState.Success &&
                        state.conversationId == targetConversationId
                    ) {
                        state.copy(
                            streamingState = StreamingState.Error(error = e),
                            isFusionRunning = false
                        )
                    } else state
                }
                if (activeConversationId.value == targetConversationId) {
                    _events.emit(
                        ChatEvent.ShowSnackbar(message = ChatErrorCopy.action(e, ChatErrorCopy.COULD_NOT_RUN_FUSION))
                    )
                }
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (!userMessageSaved.get()) restoreUnsentDraft(currentState)
            }
        }
    }
}
