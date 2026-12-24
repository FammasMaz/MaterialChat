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
import com.materialchat.domain.model.Bookmark
import com.materialchat.domain.model.ChatVsPhase
import com.materialchat.domain.model.ChatVsState
import com.materialchat.domain.model.Conversation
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
import com.materialchat.domain.usecase.ChatVsManager
import com.materialchat.domain.usecase.ChatVsRequest
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.GetRecentModelsUseCase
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
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.math.abs

private const val MESSAGE_GROUP_TIME_WINDOW_MS = 5 * 60 * 1000L
private const val STREAMING_UI_UPDATE_INTERVAL_MS = 120L

/** One-phrase snackbar (no period) when edit-and-resend is submitted under a reply in flight. */
internal const val EDIT_WHILE_STREAMING_NOTICE = "Wait for the reply to finish before editing"
private const val KEY_INPUT_TEXT = "unsent_text"
private const val KEY_EDITING_ID = "editing_message_id"
private const val KEY_EDITING_TEXT = "editing_text"
private const val MAX_KEPT_TEXT = 50_000

/**
 * Replies being written, by chat. They go on when their screen is closed, and Stop has to reach
 * them from the screen that opens the chat again.
 */
private val activeReplies = ConcurrentHashMap<String, Job>()

private fun trackReply(conversationId: String, job: Job) {
    activeReplies[conversationId] = job
    job.invokeOnCompletion { activeReplies.remove(conversationId, job) }
}

/** The chat on screen right now. An answer that arrives in any other chat is marked as new in the chat list. */
@Volatile
private var chatOnScreen: String? = null

/** What the notification says about a vs: a text of its own would show one answer before the other. */
private const val VS_READY_NOTICE = "Two answers are ready. Pick the better one."

/** What the database and the running vs say about the open chat. */
private data class StoredChat(
    val id: String,
    val conversation: Conversation?,
    val messages: List<Message>,
    val vs: ChatVsState?
)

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
    private val savedStateHandle: SavedStateHandle,
    private val getConversationsUseCase: GetConversationsUseCase,
    private val sendMessageUseCase: SendMessageUseCase,
    private val regenerateResponseUseCase: RegenerateResponseUseCase,
    private val exportConversationUseCase: ExportConversationUseCase,
    private val conversationRepository: ConversationRepository,
    private val branchConversationUseCase: BranchConversationUseCase,
    private val redoWithModelUseCase: RedoWithModelUseCase,
    private val manageBookmarksUseCase: ManageBookmarksUseCase,
    private val runFusionUseCase: RunFusionUseCase,
    private val chatVs: ChatVsManager,
    private val getRecentModels: GetRecentModelsUseCase,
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
    /** Answers that exist in more than one version, by the id of the question they answer. */
    private var answerVersions: Map<String, SiblingInfo> = emptyMap()
    /** After switching to another version: when the question it answers was asked. */
    private var questionToShowAt: Long? = null
    private var currentPersona: Persona? = null
    private val activeConversationId = MutableStateFlow(conversationId)
    private var isScreenShown = false
    private val overrideModel: String? = savedStateHandle[Screen.Chat.ARG_OVERRIDE_MODEL]
    /** The answer a new one is about to replace; it leaves the screen before the new one is stored. */
    @Volatile
    private var regeneratingMessageId: String? = null
    /** Replies the user stopped. The database hears about it a moment later than the screen. */
    @Volatile
    private var stoppedMessageIds: Set<String> = emptySet()
    /** Raised to show the stored messages again when no database change will do it. */
    private val messagesRefresh = MutableStateFlow(0)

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
        keepUnsentText()
        keepUsedModelsFresh()
    }

    /**
     * Keeps what the user is writing across a restart of the app: Android closes apps in the
     * background, and a long message was gone when the user came back.
     */
    private fun keepUnsentText() {
        viewModelScope.launch {
            _uiState.filterIsInstance<ChatUiState.Success>()
                .map { Triple(it.inputText, it.editingMessageId, it.editingText) }
                .distinctUntilChanged()
                .collect { (inputText, editingMessageId, editingText) ->
                    // The system refuses to store very large states and closes the app instead.
                    savedStateHandle[KEY_INPUT_TEXT] = inputText.takeIf { it.length <= MAX_KEPT_TEXT }
                    savedStateHandle[KEY_EDITING_ID] = editingMessageId
                    savedStateHandle[KEY_EDITING_TEXT] = editingText.takeIf { it.length <= MAX_KEPT_TEXT }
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
                    _uiState.value = ChatUiState.Error("Chat not found")
                    return@launch
                }

                // Get provider info
                val providers = manageProvidersUseCase.observeProviders().first()

                // Observe conversation and messages reactively, switching on activeConversationId
                activeConversationId.flatMapLatest { currentId ->
                    combine(
                        getConversationsUseCase.observeConversation(currentId),
                        getConversationsUseCase.observeMessages(currentId),
                        chatVs.observe(currentId),
                        messagesRefresh
                    ) { conversation, messages, vs, _ ->
                        StoredChat(currentId, conversation, messages, vs)
                    }
                }
                    .catch { _ ->
                        // Classified copy only: a Room / flow failure has no user-readable text.
                        _uiState.value = ChatUiState.Error(
                            message = ChatErrorCopy.COULD_NOT_LOAD_CONVERSATION
                        )
                    }
                    .collect { (observedId, conversation, messages, vs) ->
                        if (observedId != activeConversationId.value) return@collect
                        if (conversation == null) {
                            _uiState.value = ChatUiState.Error("Chat not found")
                            return@collect
                        }

                        val currentState = _uiState.value
                        val sameConversation = (currentState as? ChatUiState.Success)
                            ?.takeIf { it.conversationId == observedId }
                        val streamingStateAtCollect = sameConversation?.streamingState ?: StreamingState.Idle

                        // With the first messages, so the switcher does not pop in under an answer.
                        if (sameConversation == null) answerVersions = loadAnswerVersions(observedId)
                        val filteredMessages = visibleMessages(messages, vs)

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
                            val openVs = vs?.open?.takeIf { it.replyId == message.id }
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
                                siblingInfo = answerVersions[answeredQuestionId(filteredMessages, index)],
                                showModelLabel = message.modelName != null &&
                                        message.modelName != conversation.modelName,
                                isErrored = openVs == null && isErroredReply(
                                    message = message,
                                    isLastAssistantMessage = index == lastAssistantIndex &&
                                        message.role == MessageRole.ASSISTANT,
                                    streamingState = streamingStateAtCollect
                                ),
                                vs = openVs,
                                vsResult = vs?.result?.takeIf { it.replyId == message.id }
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
                        // The same count typing needs: without it the first key press after every
                        // change of the chat counted all its words again on the main thread.
                        historyTokensMemo = messageItems to historyTokens
                        // Shows the answer the user switched to, even far up in a longer chat.
                        val openAboveMessageId = questionToShowAt?.let { askedAt ->
                            filteredMessages
                                .dropWhile { it.role != MessageRole.USER || it.createdAt != askedAt }
                                .drop(1)
                                .find { it.role == MessageRole.USER }?.id
                        }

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
                            val keptEditingId = savedStateHandle.get<String>(KEY_EDITING_ID)
                                ?.takeIf { id -> previous == null && filteredMessages.any { it.id == id } }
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
                                openAboveMessageId = openAboveMessageId,
                                inputText = previous?.inputText
                                    ?: savedStateHandle.get<String>(KEY_INPUT_TEXT).orEmpty(),
                                editingMessageId = keptEditingId,
                                editingText = keptEditingId
                                    ?.let { savedStateHandle.get<String>(KEY_EDITING_TEXT) }.orEmpty(),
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
                        questionToShowAt = null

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
                            // Also after a restart of the app: it asked again and replaced the answer.
                            savedStateHandle[Screen.Chat.ARG_AUTO_SEND] = false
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
        val before = _uiState.value as? ChatUiState.Success
        if (before != null && before.inputText.isEmpty() && text.isNotEmpty() && !before.isStreaming) {
            // Connect while the user writes; the first message used to wait for it after Send.
            viewModelScope.launch {
                getConversationsUseCase.getConversation(activeConversationId.value)
                    ?.let { manageProvidersUseCase.warmUpConnection(it.providerId) }
            }
        }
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

    private fun visibleMessages(stored: List<Message>, vs: ChatVsState?): List<Message> {
        val messages = visibleMessages(stored)
        if (vs == null) return messages
        val shown = messages.filter { it.id != vs.hiddenMessageId }
        val open = vs.open?.takeIf { vs -> shown.none { it.id == vs.replyId } } ?: return shown
        // Holds the place of the reply, under the id the kept answer will have.
        return shown + Message(
            id = open.replyId,
            conversationId = stored.firstOrNull()?.conversationId.orEmpty(),
            role = MessageRole.ASSISTANT,
            content = "",
            isStreaming = open.phase == ChatVsPhase.WAITING,
            createdAt = open.askedAt
        )
    }

    /**
     * The stored messages as the screen shows them. While a reply is being rewritten the old
     * one is still stored directly before it, and a stopped reply is still marked as arriving
     * for a moment.
     */
    private fun visibleMessages(stored: List<Message>): List<Message> {
        val messages = if (stoppedMessageIds.isEmpty()) stored else stored.mapNotNull { message ->
            when {
                !message.isStreaming || message.id !in stoppedMessageIds -> message
                shouldRemoveCancelledPlaceholder(message) -> null
                else -> message.copy(isStreaming = false)
            }
        }
        val arriving = messages.lastOrNull()?.takeIf { it.isStreaming && it.role == MessageRole.ASSISTANT }
        val replacedId = if (arriving == null) null else {
            messages.getOrNull(messages.lastIndex - 1)?.takeIf { it.role == MessageRole.ASSISTANT }?.id
        }
        val regeneratingId = regeneratingMessageId
        if (replacedId == null && regeneratingId == null) return messages
        return messages.filter { it.id != replacedId && it.id != regeneratingId }
    }

    /** Brings the old answer back if the new one never got as far as the database. */
    private fun stopHidingRegeneratedMessage() {
        if (regeneratingMessageId == null) return
        regeneratingMessageId = null
        messagesRefresh.update { it + 1 }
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
        applicationScope.launch(ioDispatcher) {
            try {
                val webSearchConfig = buildCurrentWebSearchConfig()

                chatVs.settle(targetConversationId)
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
                        onAnswerArrived(targetConversationId, state.finalContent)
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
            trackReply(targetConversationId, job)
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
            stopHidingRegeneratedMessage()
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
                        val errored = item.vs == null && isErroredReply(item.message, item.isLastAssistantMessage, stateForUi)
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
        activeReplies[activeConversationId.value]?.cancel()
        // Fusion saves or removes its own reply when it is cancelled.
        val fusionCleansUp = fusionJob?.isActive == true
        fusionJob?.cancel()
        fusionJob = null
        sendMessageUseCase.cancel(activeConversationId.value)
        regenerateResponseUseCase.cancel(activeConversationId.value)

        if (currentState != null) {
            // A vs is not stored as a message, and says itself what Stop leaves of it.
            val streamingMessages = currentState.messages
                .filter { it.vs == null }
                .map { it.message }
                .filter { it.isStreaming }
            stoppedMessageIds = stoppedMessageIds + streamingMessages.map { it.id }

            val updatedMessages = currentState.messages.mapNotNull { item ->
                val message = item.message
                when {
                    !message.isStreaming || item.vs != null -> item
                    shouldRemoveCancelledPlaceholder(message) -> null
                    else -> item.copy(message = message.copy(isStreaming = false))
                }
            }

            // Cancellation can restore an unsaved draft synchronously. Keep that
            // latest composer state instead of copying the pre-cancel snapshot.
            _uiState.update { latest ->
                if (latest is ChatUiState.Success && latest.conversationId == currentState.conversationId) {
                    latest.copy(
                        // The vs may have answered the Stop already.
                        messages = if (latest.messages.any { it.vs != null }) latest.messages else updatedMessages,
                        streamingState = StreamingState.Idle,
                        isFusionRunning = false,
                        fusionResult = null
                    )
                } else latest
            }
            stopHidingRegeneratedMessage()

            if (streamingMessages.isNotEmpty() && !fusionCleansUp) {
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
                    // Deleting the chat on screen showed "Chat not found" on the way out.
                    conversationJob?.cancel()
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
     * The order of every model list, read again when a reply starts or ends. The lists take it when
     * they open, so no row moves in between.
     */
    private fun keepUsedModelsFresh() {
        viewModelScope.launch {
            _uiState.filterIsInstance<ChatUiState.Success>()
                .map { it.conversationId to it.isStreaming }
                .distinctUntilChanged()
                .collectLatest {
                    val used = getRecentModels()
                    updateSuccess { it.copy(usedModels = used) }
                }
        }
    }

    // ========== Vs ==========

    /**
     * Asks two models at once: what is in the composer, or the last question again when that is
     * empty. Both answers appear in the chat, in the place of one reply.
     */
    fun startVs(first: AiModel, second: AiModel) = startVs(listOf(first.id, second.id), useComposer = true)

    /** Asks the two models of a vs that has no answers once more. */
    fun retryVs() {
        viewModelScope.launch {
            startVs(chatVs.modelsOf(activeConversationId.value), useComposer = false)
        }
    }

    private fun startVs(models: List<String>, useComposer: Boolean) {
        val draft = _uiState.value as? ChatUiState.Success ?: return
        if (draft.isStreaming || models.size != 2) return
        val asksDraft = useComposer && draft.canSend
        if (!asksDraft && draft.messages.none { it.message.role == MessageRole.USER }) return

        updateSuccess { latest ->
            if (!asksDraft) latest.copy(streamingState = StreamingState.Starting)
            else latest.withUpdatedContextWindowUsage(inputText = "", pendingAttachments = emptyList())
                .copy(streamingState = StreamingState.Starting, quotedMessage = null)
        }

        val targetConversationId = draft.conversationId
        val questionSaved = AtomicBoolean(!asksDraft)
        applicationScope.launch(ioDispatcher) {
            try {
                val answered = chatVs.run(
                    ChatVsRequest(
                        conversationId = targetConversationId,
                        models = models,
                        question = if (asksDraft) withQuote(draft.inputText.trim(), draft.quotedMessage) else null,
                        attachments = if (asksDraft) draft.pendingAttachments else emptyList(),
                        systemPrompt = currentSystemPrompt,
                        reasoningEffort = currentReasoningEffort,
                        webSearchConfig = buildCurrentWebSearchConfig()
                    ),
                    onQuestionSaved = { questionSaved.set(true) }
                )
                updateStreamingState(StreamingState.Idle, targetConversationId)
                if (answered) onAnswerArrived(targetConversationId, VS_READY_NOTICE)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateStreamingState(StreamingState.Error(error = e), targetConversationId)
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (!questionSaved.get()) restoreUnsentDraft(draft)
            }
            trackReply(targetConversationId, job)
        }
    }

    /** Votes for answer A (0) or B (1), or for neither (null). The chat goes on with the winner. */
    fun voteVs(slot: Int?) {
        val conversationId = activeConversationId.value
        applicationScope.launch(ioDispatcher) {
            try {
                val winner = chatVs.vote(conversationId, slot)
                val state = _uiState.value as? ChatUiState.Success
                if (winner != null && state?.conversationId == conversationId && state.modelName != winner) {
                    val provider = getConversationsUseCase.getConversation(conversationId)?.providerId ?: return@launch
                    changeModel(
                        state.availableModels.find { it.id == winner } ?: AiModel(id = winner, providerId = provider)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _events.emit(ChatEvent.ShowSnackbar(ChatErrorCopy.COULD_NOT_VOTE))
            }
        }
    }

    /** Closes a vs that has no answers. */
    fun closeVs() {
        val conversationId = activeConversationId.value
        applicationScope.launch(ioDispatcher) { chatVs.close(conversationId) }
    }

    fun onVsAnswerShown(slot: Int) = chatVs.onShown(activeConversationId.value, slot)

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

        // The old answer leaves the screen at once; it stays stored until the new one is complete.
        // Only an answer at the end is replaced: with an unanswered question last (after an edit,
        // a redo or an early Stop) the previous answer belongs to another question.
        val replaced = currentState.messages.lastOrNull()?.message?.takeIf { it.role == MessageRole.ASSISTANT }
        regeneratingMessageId = replaced?.id

        updateSuccess { latest -> latest.copy(
            streamingState = StreamingState.Starting,
            messages = if (replaced == null) latest.messages else {
                latest.messages.filter { it.message.id != replaced.id }
            }
        ) }

        // Use applicationScope so streaming survives navigation away / ViewModel destruction.
        val targetConversationId = activeConversationId.value
        val reply = applicationScope.launch(ioDispatcher) {
            try {
                chatVs.settle(targetConversationId)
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
                        onAnswerArrived(targetConversationId, state.finalContent)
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
        trackReply(targetConversationId, reply)
    }

    /**
     * Creates a branch from the conversation at the specified message.
     * The branch includes all messages up to and including the target message.
     *
     * @param messageId The ID of the message to branch from
     */
    fun branchFromMessage(messageId: String) {
        // Fine while a reply arrives: the copy ends before it, and the reply goes on in this chat.
        if (_uiState.value !is ChatUiState.Success) return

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

        // Nothing to copy when the chat starts with the edited message.
        val branchFromId = messages.getOrNull(editingIndex - 1)?.id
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
     * Keeps the "1/2" switchers under the answers up to date while the chat is open. The first
     * set comes with the messages themselves (see [loadConversation]).
     */
    private fun loadSiblings() {
        viewModelScope.launch {
            activeConversationId.collectLatest { currentId ->
                try {
                    val conversation = getConversationsUseCase.getConversation(currentId)
                        ?: return@collectLatest
                    conversationRepository.observeBranches(conversation.parentId ?: conversation.id)
                        // Every save touches the chat; only new and removed versions matter here.
                        .map { branches -> branches.filter { it.branchSourceMessageId != null }.map { it.id } }
                        .distinctUntilChanged()
                        .collect {
                            answerVersions = loadAnswerVersions(currentId)
                            refreshSiblingInfoInState()
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The switcher is an extra; the chat works without it.
                }
            }
        }
    }

    private suspend fun loadAnswerVersions(conversationId: String): Map<String, SiblingInfo> = try {
        val conversation = getConversationsUseCase.getConversation(conversationId)
        val branches = conversation
            ?.let { conversationRepository.getBranches(it.parentId ?: it.id) }.orEmpty()
            .filter { it.branchSourceMessageId != null }
            .sortedBy { it.createdAt }
        if (conversation == null || branches.isEmpty()) emptyMap() else {
            findAnswerVersions(
                conversation = conversation,
                messages = getConversationsUseCase.getMessages(conversationId),
                redoBranches = branches,
                getMessage = { conversationRepository.getMessage(it) },
                getConversation = { getConversationsUseCase.getConversation(it) }
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap()
    }

    /** Puts [answerVersions] on the messages already on screen. */
    private fun refreshSiblingInfoInState() {
        updateSuccess { state ->
            val messages = state.messages.map { it.message }
            state.copy(
                messages = state.messages.mapIndexed { index, item ->
                    val versions = answerVersions[answeredQuestionId(messages, index)]
                    if (item.siblingInfo == versions) item else item.copy(siblingInfo = versions)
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
        val currentState = _uiState.value as? ChatUiState.Success ?: return
        // Stop only reaches the chat on screen, so never leave one while its reply is arriving.
        if (currentState.isStreaming) return
        // Copies keep the time of the original, which finds the same question in the other chat.
        val answerIndex = currentState.messages.indexOfFirst { item ->
            item.siblingInfo?.siblings.orEmpty().any { it.conversationId == targetConversationId }
        }
        questionToShowAt = currentState.messages.take(answerIndex + 1)
            .lastOrNull { it.message.role == MessageRole.USER }?.message?.createdAt
        updateSuccess { it.copy(slideDirection = direction) }
        activeConversationId.value = targetConversationId
        if (isScreenShown) onScreenShown()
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
        viewModelScope.launch(ioDispatcher) {
            // Opened with what was saved before; it always started empty, and Save erased the rest.
            val saved = runCatching { manageBookmarksUseCase.getBookmark(messageId) }.getOrNull()
            updateSuccess { currentState ->
                currentState.copy(
                    showAddBookmarkSheet = true,
                    bookmarkTargetMessageId = messageId,
                    savedBookmark = saved
                )
            }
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
                val saved = manageBookmarksUseCase.getBookmark(messageId)
                if (saved != null) {
                    manageBookmarksUseCase.updateBookmark(
                        saved.copy(category = category, tags = tags, note = note)
                    )
                } else {
                    manageBookmarksUseCase.addBookmark(
                        Bookmark(
                            messageId = messageId,
                            conversationId = activeConversationId.value,
                            category = category,
                            tags = tags,
                            note = note
                        )
                    )
                }
                _uiState.update { state ->
                    if (state is ChatUiState.Success) {
                        state.copy(
                            bookmarkedMessageIds = state.bookmarkedMessageIds + messageId
                        )
                    } else state
                }
                _events.emit(ChatEvent.ShowSnackbar(
                    message = if (saved != null) "Bookmark updated" else "Message bookmarked"
                ))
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

    /** The chat is in front of the user: whatever arrived in it has been seen. */
    fun onScreenShown() {
        isScreenShown = true
        chatOnScreen = activeConversationId.value
        markSeen(activeConversationId.value)
    }

    /** Another screen, or another app, covers the chat. */
    fun onScreenHidden() {
        isScreenShown = false
        val hiddenId = activeConversationId.value
        // The next chat may already be on screen.
        if (chatOnScreen == hiddenId) chatOnScreen = null
        markSeen(hiddenId)
    }

    private fun markSeen(conversationId: String) {
        applicationScope.launch(ioDispatcher) {
            conversationRepository.setConversationUnread(conversationId, false)
        }
    }

    private suspend fun onAnswerArrived(conversationId: String, answer: String) {
        if (chatOnScreen != conversationId) conversationRepository.setConversationUnread(conversationId, true)
        appNotificationManager.notifyChatResponseComplete(conversationId = conversationId, preview = answer)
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
        // NOTE: We intentionally do NOT cancel the reply here — it runs on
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
                chatVs.settle(targetConversationId)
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
