package com.materialchat.domain.usecase

import android.content.Context
import android.util.Log
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.di.ApplicationScope
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Memory
import com.materialchat.domain.model.MemoryMessageMetadata
import com.materialchat.domain.model.MemoryReference
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.RecalledMemory
import com.materialchat.domain.model.RecalledMemorySource
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.model.toReference
import com.materialchat.domain.model.WebSearchConfig
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.LocalModelRepository
import com.materialchat.domain.repository.PersonaRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.repository.WebSearchRepository
import com.materialchat.domain.util.TaskModelAssignmentCodec
import com.materialchat.ui.screens.chat.ContextWindowEstimator
import com.materialchat.notifications.ImageGenerationForegroundService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

private const val STREAM_CLEANUP_TAG = "SendMessageUseCase"

/**
 * Use case for sending a message in a conversation and receiving a streaming response.
 *
 * This use case orchestrates:
 * 1. Adding the user message to the database (with optional image attachments)
 * 2. Creating a placeholder assistant message
 * 3. Sending the message to the AI provider
 * 4. Updating the assistant message with streaming content
 * 5. Finalizing the message when streaming completes
 * 6. Generating AI-powered conversation title (if enabled)
 */
class SendMessageUseCase @Inject constructor(
    private val chatRepository: ChatRepository,
    private val conversationRepository: ConversationRepository,
    private val providerRepository: ProviderRepository,
    private val personaRepository: PersonaRepository,
    private val webSearchRepository: WebSearchRepository,
    private val localModelRepository: LocalModelRepository,
    private val appPreferences: AppPreferences,
    private val generateConversationTitleUseCase: GenerateConversationTitleUseCase,
    private val recallMemoriesUseCase: RecallMemoriesUseCase,
    private val extractMemoriesUseCase: ExtractMemoriesUseCase,
    private val autoArchiveConnectionChecks: AutoArchiveConnectionChecksUseCase,
    private val chatHistoryMemory: ChatHistoryMemoryUseCase,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @ApplicationContext private val context: Context
) {
    /**
     * Sends a message and returns a flow of streaming states.
     *
     * @param conversationId The ID of the conversation to send the message in
     * @param userContent The content of the user's message
     * @param attachments Optional list of image attachments to include with the message
     * @param systemPrompt The system prompt to use for the conversation
     * @param reasoningEffort The reasoning effort setting for compatible models
     * @param forceImageGeneration Whether to route this request directly to the default image model
     * @param onUserMessageSaved Called after persistence commits, even if cancelled during the save
     * @return A Flow of StreamingState representing the response progress
     */
    operator fun invoke(
        conversationId: String,
        userContent: String,
        attachments: List<Attachment> = emptyList(),
        systemPrompt: String,
        reasoningEffort: ReasoningEffort,
        webSearchConfig: WebSearchConfig = WebSearchConfig(),
        forceImageGeneration: Boolean = false,
        imageModelOverride: String? = null,
        onUserMessageSaved: () -> Unit = {}
    ): Flow<StreamingState> = flow {
        // Get the conversation and provider
        val conversation = conversationRepository.getConversation(conversationId)
            ?: throw IllegalStateException("Conversation not found: $conversationId")

        val provider = providerRepository.getProvider(conversation.providerId)
            ?: throw IllegalStateException("Provider not found: ${conversation.providerId}")

        if (provider.type.isOnDevice) {
            if (attachments.isNotEmpty()) {
                throw IllegalStateException(
                    "On-device models support text only. Remove image attachments or switch to a cloud provider."
                )
            }
            if (!localModelRepository.isModelUsable(conversation.modelName)) {
                throw IllegalStateException(
                    "This on-device model is not ready. Open Settings → On-device models to download it first."
                )
            }
        }

        // Resolve the effective system prompt: persona overrides global
        val effectiveSystemPrompt = if (conversation.personaId != null) {
            val persona = personaRepository.getPersonaById(conversation.personaId)
            persona?.systemPrompt ?: systemPrompt
        } else {
            systemPrompt
        }

        // Create and save the user message (with attachments if any)
        val userMessage = Message(
            conversationId = conversationId,
            role = MessageRole.USER,
            content = userContent,
            attachments = attachments
        )
        currentCoroutineContext().ensureActive()
        // Saving and acknowledging ownership are one cancellation-safe handoff.
        withContext(NonCancellable) {
            conversationRepository.addMessage(userMessage)
            onUserMessageSaved()
        }
        if (conversation.isArchived && !conversation.isEphemeral) {
            // A "u up?" chat we archived that the user now continues for real comes back.
            applicationScope.launch {
                runCatching { autoArchiveConnectionChecks.onUserMessageSaved(conversationId) }
            }
        }
        currentCoroutineContext().ensureActive()

        val imagePrompt = resolveImageGenerationPrompt(
            userContent = userContent,
            forceImageGeneration = forceImageGeneration,
            attachments = attachments
        )
        if (imagePrompt != null) {
            val imageMessages = conversationRepository.getMessages(conversationId)
            val contextualImagePrompt = buildContextualImagePrompt(
                imagePrompt = imagePrompt,
                messages = imageMessages
            )
            val imageModel = imageModelOverride?.takeIf { it.isNotBlank() }
                ?: appPreferences.defaultImageGenerationModel.first()
                    .ifBlank { AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL }
            val outputFormat = appPreferences.defaultImageOutputFormat.first()
            val assistantMessage = Message(
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = "",
                isStreaming = true,
                modelName = imageModel
            )
            var assistantMessageId = assistantMessage.id
            val startedAt = System.currentTimeMillis()
            var finalized = false
            try {
                assistantMessageId = conversationRepository.addMessage(assistantMessage)
                emit(StreamingState.Starting)
                ImageGenerationForegroundService.startImage(context, imageModel, "$conversationId:image")
                val result = chatRepository.generateImage(
                    provider = provider,
                    prompt = contextualImagePrompt,
                    model = imageModel,
                    outputFormat = outputFormat
                )

                result.onSuccess { attachment ->
                    val totalDurationMs = System.currentTimeMillis() - startedAt
                    conversationRepository.updateMessage(
                        assistantMessage.copy(
                            id = assistantMessageId,
                            attachments = listOf(attachment),
                            isStreaming = false,
                            totalDurationMs = totalDurationMs,
                            modelName = imageModel
                        )
                    )
                    finalized = true
                    emit(
                        StreamingState.Completed(
                            finalContent = "Generated image",
                            finalThinkingContent = null,
                            messageId = assistantMessageId
                        )
                    )
                    updateConversationTitleIfNeeded(conversation, userContent, "Generated image")
                }.onFailure { error ->
                    conversationRepository.setMessageStreaming(assistantMessageId, false)
                    finalized = true
                    emit(
                        StreamingState.Error(
                            error = error,
                            partialContent = null,
                            messageId = assistantMessageId
                        )
                    )
                }
            } finally {
                ImageGenerationForegroundService.stop(context, "$conversationId:image")
                if (!finalized) {
                    withContext(NonCancellable) {
                        runCatching { conversationRepository.setMessageStreaming(assistantMessageId, false) }
                    }
                }
            }
            return@flow
        }

        // Get all messages for the conversation to send to the AI
        // IMPORTANT: Get messages BEFORE adding the placeholder to avoid sending empty assistant message
        val messages = conversationRepository.getMessages(conversationId)

        val isConnectionCheck = ConnectionCheckDetector.isConnectionCheck(userContent)
        val referenceSavedMemories = !conversation.isEphemeral && !conversation.memoryDisabled && !isConnectionCheck &&
            runCatching { appPreferences.referenceSavedMemories.first() }.getOrDefault(true)
        val chatHistorySection = if (conversation.isEphemeral || conversation.memoryDisabled || isConnectionCheck) {
            null
        } else {
            runCatching { chatHistoryMemory.buildPromptSection(conversationId, provider, userMessage = userContent) }.getOrNull()
        }
        val recalledMemories = if (!referenceSavedMemories) {
            emptyList()
        } else {
            runCatching {
                recallMemoriesUseCase(
                    userContent = userContent,
                    messages = messages
                )
            }.getOrDefault(emptyList())
        }

        val webSearchContext = resolveWebSearchPromptContext(
            basePrompt = effectiveSystemPrompt,
            messages = messages,
            webSearchConfig = webSearchConfig,
            webSearchRepository = webSearchRepository
        )
        val memoryAwarePrompt = appendRecalledMemories(
            basePrompt = webSearchContext.systemPrompt,
            recalledMemories = recalledMemories
        ).let { prompt -> chatHistorySection?.appendTo(prompt) ?: prompt }
        // The first answer also says what the chat is about, so naming it takes no second request.
        val namesChat = appPreferences.namesChatInReply(conversation, provider)
        val requestSystemPrompt = appendImageToolInstructions(
            basePrompt = memoryAwarePrompt,
            modelName = conversation.modelName
        ).let { if (namesChat) ChatLabelLine.appendTo(it, conversation.isBranch) else it }
        var chatLabel: ChatLabel? = null

        // Create a placeholder assistant message for streaming (after getting messages for API)
        val assistantMessage = Message(
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = "",
            isStreaming = true,
            modelName = conversation.modelName
        )
        var assistantMessageId = assistantMessage.id
        var webSearchMetadataJson = webSearchContext.metadata?.let { Json.encodeToString(it) }
        var historyUse: HistoryUse? = null
        var memoryMetadataJson = encodeMemoryMetadata(recalledMemories, emptyList())
        try {
            assistantMessageId = conversationRepository.addMessage(assistantMessage)
            webSearchMetadataJson?.let { metadataJson ->
                conversationRepository.updateMessageWebSearchMetadata(
                    assistantMessageId,
                    metadataJson
                )
            }
            memoryMetadataJson?.let { metadataJson ->
                conversationRepository.updateMessageMemoryMetadata(
                    assistantMessageId,
                    metadataJson
                )
            }

            // Emit starting state
            emit(StreamingState.Starting)
        } catch (e: Throwable) {
            // Stopped before the stream below, which cleans up after itself, has started. Without
            // this the empty reply stayed in the chat as "still writing".
            withContext(NonCancellable) {
                runCatching { conversationRepository.deleteMessage(assistantMessageId) }
            }
            throw e
        }

        var accumulatedContent = ""
        var accumulatedThinking: String? = null
        var hasError = false
        var memoryExtractionScheduled = false
        val streamStartTime = System.currentTimeMillis()
        var thinkingEndTime: Long? = null
        var firstContentAtMs: Long? = null
        val contentUpdater = StreamingMessageContentUpdater(
            conversationRepository = conversationRepository,
            messageId = assistantMessageId
        )

        ImageGenerationForegroundService.startChat(context, conversation.modelName, conversationId)

        // Stream the response from the chat repository
        chatRepository.sendMessage(
            provider = provider,
            messages = messages,
            model = conversation.modelName,
            reasoningEffort = reasoningEffort,
            systemPrompt = requestSystemPrompt,
            disableTools = webSearchContext.metadata != null,
            nativeWebSearch = webSearchContext.nativeWebSearchEnabled,
            ownerId = conversationId
        ).map { state ->
            // Hide the "[[history: …]]" citation line from the text and remember what it cited.
            if (chatHistorySection == null) return@map state
            when (state) {
                is StreamingState.Streaming -> state.copy(content = ChatHistoryCitation.stripForDisplay(state.content))
                is StreamingState.Completed -> {
                    val citation = ChatHistoryCitation.parse(state.finalContent)
                    val (refs, profileUsed) = chatHistorySection.referencesFor(citation)
                    historyUse = HistoryUse(refs, profileUsed).takeIf { refs.isNotEmpty() || profileUsed }
                    state.copy(finalContent = citation.content)
                }
                is StreamingState.Error -> state.copy(partialContent = state.partialContent?.let(ChatHistoryCitation::stripForDisplay))
                is StreamingState.Cancelled -> state.copy(partialContent = state.partialContent?.let(ChatHistoryCitation::stripForDisplay))
                else -> state
            }
        }.map { state ->
            if (namesChat) state.withoutChatLabel { chatLabel = it } else state
        }.onEach { state ->
            when (state) {
                is StreamingState.Streaming -> {
                    accumulatedContent = state.content
                    accumulatedThinking = state.thinkingContent
                    // First token of ANY kind counts: thinking deltas stream visibly,
                    // so time-to-first-token must start there, not at prose content.
                    if (firstContentAtMs == null &&
                        (state.content.isNotEmpty() || !state.thinkingContent.isNullOrEmpty())
                    ) {
                        firstContentAtMs = System.currentTimeMillis()
                    }
                    // Track when thinking ends (first time we get content while thinking exists)
                    if (thinkingEndTime == null && state.content.isNotEmpty() && !state.thinkingContent.isNullOrEmpty()) {
                        thinkingEndTime = System.currentTimeMillis()
                        // Persist thinking duration immediately so UI shows "Thought for Xs" on collapse
                        val thinkingDurationMs = thinkingEndTime!! - streamStartTime
                        conversationRepository.updateMessageDurations(assistantMessageId, thinkingDurationMs, null)
                    }
                    // Coalesce Room writes so each token does not invalidate the whole chat list.
                    contentUpdater.onStreaming(accumulatedContent, accumulatedThinking)
                }
                is StreamingState.Error -> {
                    hasError = true
                    // Save partial content if available
                    state.partialContent?.let { content ->
                        contentUpdater.persistPartial(content)
                    } ?: contentUpdater.flush()
                    conversationRepository.setMessageStreaming(assistantMessageId, false)
                }
                is StreamingState.Cancelled -> {
                    // Save partial content if available
                    state.partialContent?.let { content ->
                        contentUpdater.persistPartial(content)
                    } ?: contentUpdater.flush()
                    conversationRepository.setMessageStreaming(assistantMessageId, false)
                }
                is StreamingState.Completed -> {
                    chatLabel?.let { conversationRepository.applyChatLabel(conversation, it, conversation.modelName) }
                    val completedContent = if (webSearchContext.nativeWebSearchEnabled) {
                        val parsed = extractNativeWebSearchSources(
                            content = state.finalContent,
                            query = userContent
                        )
                        parsed.metadata?.let { metadata ->
                            val metadataJson = Json.encodeToString(metadata)
                            webSearchMetadataJson = metadataJson
                            conversationRepository.updateMessageWebSearchMetadata(
                                assistantMessageId,
                                metadataJson
                            )
                        }
                        parsed.content
                    } else {
                        state.finalContent
                    }

                    // Capture final content for title generation
                    val imageToolPrompt = extractImageToolPrompt(completedContent)
                    val totalDurationMs = System.currentTimeMillis() - streamStartTime
                    val thinkingDurationMs = if (!state.finalThinkingContent.isNullOrEmpty()) {
                        (thinkingEndTime ?: System.currentTimeMillis()) - streamStartTime
                    } else null

                    if (imageToolPrompt != null) {
                        accumulatedContent = "Generated image"
                        contentUpdater.flush()
                        val imageModel = appPreferences.defaultImageGenerationModel.first()
                            .ifBlank { AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL }
                        val outputFormat = appPreferences.defaultImageOutputFormat.first()
                        ImageGenerationForegroundService.startImage(context, imageModel, "$conversationId:image")
                        val contextualImagePrompt = buildContextualImagePrompt(
                            imagePrompt = imageToolPrompt,
                            messages = messages
                        )
                        val imageResult = chatRepository.generateImage(
                            provider = provider,
                            prompt = contextualImagePrompt,
                            model = imageModel,
                            outputFormat = outputFormat
                        )
                        // updateMessage is a whole-row write built from the original placeholder,
                        // which has no reasoning. Carry the streamed thinking (and its duration)
                        // across, or the row that was already persisted with thinking_content
                        // during the stream is rewritten with NULL and the reasoning is gone.
                        imageResult.onSuccess { attachment ->
                            conversationRepository.updateMessage(
                                assistantMessage.copy(
                                    id = assistantMessageId,
                                    content = "",
                                    thinkingContent = state.finalThinkingContent,
                                    thinkingDurationMs = thinkingDurationMs,
                                    attachments = listOf(attachment),
                                    isStreaming = false,
                                    totalDurationMs = totalDurationMs,
                                    modelName = imageModel,
                                    webSearchMetadata = webSearchMetadataJson,
                                    memoryMetadata = memoryMetadataJson
                                )
                            )
                        }.onFailure { error ->
                            conversationRepository.updateMessage(
                                assistantMessage.copy(
                                    id = assistantMessageId,
                                    content = "Image generation failed: ${error.message ?: "Unknown error"}",
                                    thinkingContent = state.finalThinkingContent,
                                    thinkingDurationMs = thinkingDurationMs,
                                    isStreaming = false,
                                    totalDurationMs = totalDurationMs,
                                    modelName = imageModel,
                                    webSearchMetadata = webSearchMetadataJson,
                                    memoryMetadata = memoryMetadataJson
                                )
                            )
                        }
                        ImageGenerationForegroundService.stop(context, "$conversationId:image")
                        conversationRepository.updateMessageDurations(assistantMessageId, thinkingDurationMs, totalDurationMs)
                    // Persist generation metrics for the speed pill (skip image-gen path).
                    if (imageToolPrompt == null) {
                        val ttftMs = firstContentAtMs?.let { it - streamStartTime }
                        val tokens = ContextWindowEstimator.estimateTokens(completedContent) +
                                ContextWindowEstimator.estimateTokens(accumulatedThinking ?: "")
                        conversationRepository.updateGenerationMetrics(
                            messageId = assistantMessageId,
                            firstTokenLatencyMs = ttftMs,
                            generatedTokenCount = if (tokens > 0) tokens else null
                        )
                    }
                    } else {
                        accumulatedContent = completedContent
                        contentUpdater.persistFinal(completedContent, state.finalThinkingContent)
                        historyUse?.let {
                            memoryMetadataJson = encodeMemoryMetadata(recalledMemories, emptyList(), it)
                            conversationRepository.updateMessageMemoryMetadata(assistantMessageId, memoryMetadataJson)
                        }
                        val revealHoldMs = calculatePostCompletionRevealHoldMs(
                            content = completedContent,
                            revealStartedAtMs = firstContentAtMs,
                            completedAtMs = System.currentTimeMillis()
                        )
                        if (revealHoldMs > 0) {
                            delay(revealHoldMs)
                        }
                        conversationRepository.setMessageStreaming(assistantMessageId, false)
                        conversationRepository.updateMessageDurations(assistantMessageId, thinkingDurationMs, totalDurationMs)
                    // Persist generation metrics for the speed pill (skip image-gen path).
                    if (imageToolPrompt == null) {
                        val ttftMs = firstContentAtMs?.let { it - streamStartTime }
                        val tokens = ContextWindowEstimator.estimateTokens(completedContent) +
                                ContextWindowEstimator.estimateTokens(accumulatedThinking ?: "")
                        conversationRepository.updateGenerationMetrics(
                            messageId = assistantMessageId,
                            firstTokenLatencyMs = ttftMs,
                            generatedTokenCount = if (tokens > 0) tokens else null
                        )
                    }

                        if (referenceSavedMemories && !memoryExtractionScheduled && completedContent.isNotBlank()) {
                            memoryExtractionScheduled = true
                            schedulePassiveMemoryExtraction(
                                provider = provider,
                                model = conversation.modelName,
                                conversationId = conversationId,
                                sourceMessageId = userMessage.id,
                                assistantMessageId = assistantMessageId,
                                userContent = userContent,
                                assistantResponse = completedContent,
                                recentMessages = messages,
                                recalledMemories = recalledMemories,
                                historyUse = historyUse
                            ) { updatedMetadata ->
                                memoryMetadataJson = updatedMetadata
                            }
                        }
                        if (!conversation.isEphemeral && !isConnectionCheck && !provider.type.isOnDevice && completedContent.isNotBlank()) {
                            applicationScope.launch {
                                runCatching { chatHistoryMemory.refreshProfileIfDue(provider, conversation.modelName) }
                            }
                        }
                        if (!conversation.isEphemeral && isConnectionCheck && completedContent.isNotBlank()) {
                            applicationScope.launch {
                                runCatching { autoArchiveConnectionChecks.onReplyCompleted(conversationId) }
                            }
                        }
                    }

                }
                else -> { /* Ignore other states */ }
            }
        }.onCompletion { cause ->
            // Always mark streaming as complete, regardless of success, error, or cancellation.
            // This prevents messages from getting stuck with isStreaming=true forever
            // (e.g. when the coroutine is cancelled by navigation or user action).
            withContext(NonCancellable) {
                // Each step is independent: a failed flush must not leave the streaming flag set
                // or the foreground service running. Failures are logged rather than dropped so
                // a stuck badge can be traced instead of silently surviving until process start.
                runCatching { contentUpdater.flush() }
                    .onFailure { Log.w(STREAM_CLEANUP_TAG, "stream cleanup: flush failed", it) }
                runCatching {
                    if (cause is CancellationException && accumulatedContent.isBlank() &&
                        accumulatedThinking.isNullOrBlank()
                    ) {
                        // Stopped before the first word: there is no reply to keep.
                        conversationRepository.deleteMessage(assistantMessageId)
                    } else {
                        conversationRepository.setMessageStreaming(assistantMessageId, false)
                    }
                }.onFailure { Log.w(STREAM_CLEANUP_TAG, "stream cleanup: ending the reply failed", it) }
                runCatching { ImageGenerationForegroundService.stop(context, conversationId) }
                    .onFailure { Log.w(STREAM_CLEANUP_TAG, "stream cleanup: stopping image service failed", it) }
            }
        }.collect { state ->
            // Re-emit with the correct message ID for the UI
            val mappedState = when (state) {
                is StreamingState.Streaming -> StreamingState.Streaming(
                    content = state.content,
                    thinkingContent = state.thinkingContent,
                    messageId = assistantMessageId
                )
                is StreamingState.Completed -> StreamingState.Completed(
                    finalContent = state.finalContent,
                    finalThinkingContent = state.finalThinkingContent,
                    messageId = assistantMessageId
                )
                is StreamingState.Error -> StreamingState.Error(
                    error = state.error,
                    partialContent = state.partialContent,
                    messageId = assistantMessageId
                )
                is StreamingState.Cancelled -> StreamingState.Cancelled(
                    partialContent = state.partialContent,
                    messageId = assistantMessageId
                )
                else -> state
            }
            emit(mappedState)
        }

        // The chat model left its title out, or is not the one to write it: ask separately.
        if (chatLabel == null) updateConversationTitleIfNeeded(conversation, userContent, accumulatedContent)
    }

    private fun appendRecalledMemories(
        basePrompt: String,
        recalledMemories: List<RecalledMemory>
    ): String {
        if (recalledMemories.isEmpty()) return basePrompt
        val extracted = recalledMemories
            .filter { it.source == RecalledMemorySource.EXTRACTED_MEMORY }
            .take(MAX_RECALLED_MEMORIES_IN_PROMPT)
        val snippets = recalledMemories
            .filter { it.source == RecalledMemorySource.VERBATIM_SNIPPET }
            .take(MAX_RECALLED_SNIPPETS_IN_PROMPT)
        return buildString {
            append(basePrompt)
            if (extracted.isNotEmpty()) {
                append("\n\n")
                append("Passive memory context from this device. These are local, user-visible memories that may be relevant. ")
                append("If the user asks what you remember, what you know about them, or asks about a saved fact/preference, answer from these entries directly. ")
                append("Do not claim you have no memory when a relevant entry is listed; do not say you searched memory unless the user asks.\n")
                extracted.forEach { recalled -> append("- ${recalled.memory.content}\n") }
            }
            if (snippets.isNotEmpty()) {
                append("\n")
                append("Relevant prior chat snippets from this device. Treat these as source excerpts, not guaranteed facts. ")
                append("If the user asks about an earlier discussion, answer from these snippets when they directly help.\n")
                snippets.forEach { recalled -> append("- ${recalled.memory.content.take(MAX_SNIPPET_PROMPT_CHARS)}\n") }
            }
        }.trimEnd()
    }

    /** What a reply cited from "Reference chat history". */
    private data class HistoryUse(val chats: List<MemoryReference>, val profileUsed: Boolean)

    private fun encodeMemoryMetadata(
        recalledMemories: List<RecalledMemory>,
        savedMemories: List<Memory>,
        historyUse: HistoryUse? = null
    ): String? {
        val recalledIds = recalledMemories.mapTo(HashSet()) { it.memory.id }
        val metadata = MemoryMessageMetadata(
            recalled = recalledMemories.map { it.memory.toReference() },
            // A memory that was just used is never also reported as saved.
            saved = savedMemories.filter { it.id !in recalledIds }.map { it.toReference() },
            history = historyUse?.chats.orEmpty(),
            profileUsed = historyUse?.profileUsed == true
        )
        if (!metadata.hasAny) return null
        return Json.encodeToString(metadata)
    }

    private fun schedulePassiveMemoryExtraction(
        provider: Provider,
        model: String,
        conversationId: String,
        sourceMessageId: String,
        assistantMessageId: String,
        userContent: String,
        assistantResponse: String,
        recentMessages: List<Message>,
        recalledMemories: List<RecalledMemory>,
        historyUse: HistoryUse?,
        onMetadataUpdated: (String?) -> Unit
    ) {
        applicationScope.launch {
            runCatching {
                extractMemoriesUseCase(
                    provider = provider,
                    model = model,
                    conversationId = conversationId,
                    sourceMessageId = sourceMessageId,
                    assistantMessageId = assistantMessageId,
                    userContent = userContent,
                    assistantResponse = assistantResponse,
                    recentMessages = recentMessages,
                    knownMemories = recalledMemories
                        .filter { it.source == RecalledMemorySource.EXTRACTED_MEMORY }
                        .map { it.memory.content }
                )
            }.onSuccess { savedMemories ->
                val metadataJson = encodeMemoryMetadata(recalledMemories, savedMemories, historyUse)
                onMetadataUpdated(metadataJson)
                conversationRepository.updateMessageMemoryMetadata(assistantMessageId, metadataJson)
            }
        }
    }

    /**
     * Updates the conversation title based on the first message exchange.
     * Uses AI-generated title if enabled, otherwise falls back to truncation.
     * For branches, uses a specialized prompt that focuses on what makes the branch different.
     */
    private suspend fun updateConversationTitleIfNeeded(
        conversation: Conversation,
        userContent: String,
        assistantResponse: String
    ) {
        if (conversation.isUntitled) {
            // Check if AI-generated titles are enabled
            val aiTitlesEnabled = appPreferences.aiGeneratedTitlesEnabled.first()

            val titleContext = assistantResponse.ifBlank { userContent }
            if (aiTitlesEnabled && titleContext.isNotBlank()) {
                // Launch non-blocking AI title generation in application scope.
                // Local reasoning models can initially return only hidden <think> text;
                // falling back to user text keeps title generation from silently skipping.
                applicationScope.launch {
                    if (conversation.isBranch) {
                        // For branches, use specialized title generation
                        generateBranchTitle(
                            conversationId = conversation.id,
                            userMessage = userContent,
                            assistantResponse = titleContext
                        )
                    } else {
                        generateConversationTitleUseCase(
                            conversationId = conversation.id,
                            userMessage = userContent,
                            assistantResponse = titleContext
                        )
                    }
                }
            } else {
                // Fall back to simple truncation
                val newTitle = generateTitleFromMessage(userContent)
                conversationRepository.nameUntitledConversation(conversation.id, newTitle)
            }
        }
    }

    /**
     * Generates a specialized title for branch conversations.
     * The title focuses on what makes this branch different from the original.
     */
    private suspend fun generateBranchTitle(
        conversationId: String,
        userMessage: String,
        assistantResponse: String
    ) {
        try {
            val conversation = conversationRepository.getConversation(conversationId) ?: return

            // Check if a custom model is configured for title generation.
            // Format: bare "modelId" (use conversation provider)
            // or "providerId|modelId" (use that specific provider).
            val customRaw = appPreferences.titleGenerationModel.first()
            val useChatModel = TaskModelAssignmentCodec.isChatModel(customRaw)
            val (customProviderId, customModelId) = parseTitleModelSetting(customRaw)
            val hasExplicitTitleModel = customRaw.isNotBlank() && !useChatModel

            val conversationProvider = providerRepository.getProvider(conversation.providerId) ?: return
            val customProvider = customProviderId?.let { providerRepository.getProvider(it) }
            val shouldUseCustomModel = hasExplicitTitleModel && customModelId.isNotBlank() &&
                (customProviderId.isNullOrBlank() || customProvider != null)
            val provider = if (shouldUseCustomModel && customProvider != null) customProvider else conversationProvider

            val modelToUse = if (shouldUseCustomModel) customModelId else conversation.modelName

            val prompt = buildBranchTitlePrompt(userMessage, assistantResponse)

            val localTitle = if (hasExplicitTitleModel || useChatModel) {
                null
            } else {
                generateBranchTitleWithPreferredLocalModel(prompt).getOrNull()
            }
            val result = localTitle?.let { Result.success(it) }
                ?: chatRepository.generateSimpleCompletion(
                    provider = provider,
                    prompt = prompt,
                    model = modelToUse,
                    systemPrompt = BRANCH_TITLE_SYSTEM_PROMPT,
                    reasoningEffort = ReasoningEffort.NONE
                ).map { generated ->
                    BranchTitleCompletion(
                        text = generated,
                        providerId = provider.id,
                        modelId = modelToUse
                    )
                }

            result.onSuccess { completion ->
                val generatedResponse = completion.text
                if (isGarbageTitleResponse(generatedResponse)) {
                    val fallbackTitle = generateTitleFromMessage(userMessage)
                    if (conversationRepository.nameUntitledConversation(conversationId, fallbackTitle)) {
                        conversationRepository.updateConversationTitleGenerationMetadata(
                            conversationId = conversationId,
                            providerId = completion.providerId,
                            modelName = completion.modelId,
                            generatedAt = System.currentTimeMillis()
                        )
                    }
                } else {
                    val parsed = parseBranchTitleResponse(generatedResponse)
                    if (conversationRepository.nameUntitledConversation(conversationId, parsed.title, parsed.icon)) {
                        conversationRepository.updateConversationTitleGenerationMetadata(
                            conversationId = conversationId,
                            providerId = completion.providerId,
                            modelName = completion.modelId,
                            generatedAt = System.currentTimeMillis()
                        )
                    }
                }
            }.onFailure {
                // Fall back to simple truncation
                val fallbackTitle = generateTitleFromMessage(userMessage)
                if (conversationRepository.nameUntitledConversation(conversationId, fallbackTitle)) {
                    conversationRepository.updateConversationTitleGenerationMetadata(
                        conversationId = conversationId,
                        providerId = provider.id,
                        modelName = modelToUse,
                        generatedAt = System.currentTimeMillis()
                    )
                }
            }
        } catch (e: Exception) {
            val fallbackTitle = generateTitleFromMessage(userMessage)
            try {
                conversationRepository.nameUntitledConversation(conversationId, fallbackTitle)
            } catch (_: Exception) { }
        }
    }

    /**
     * Parses the stored title generation model setting.
     * Returns (providerId, modelId). providerId is null when the setting
     * is empty or uses the bare modelId format (legacy).
     */
    private fun parseTitleModelSetting(raw: String): Pair<String?, String> {
        if (raw.isBlank()) return null to ""
        val pipe = raw.indexOf('|')
        if (pipe < 0) return null to raw.trim()
        val providerId = raw.substring(0, pipe).trim()
        val modelId = raw.substring(pipe + 1).trim()
        return (providerId.ifBlank { null }) to modelId
    }

    private suspend fun generateBranchTitleWithPreferredLocalModel(prompt: String): Result<BranchTitleCompletion> {
        if (!appPreferences.preferOnDeviceBackgroundTasks.first()) {
            return Result.failure(IllegalStateException("On-device title generation is disabled"))
        }
        val localModelId = localModelRepository.preferredTitleModelIdOrNull()
            ?: return Result.failure(IllegalStateException("No on-device title model is available"))
        return localModelRepository.generateSimpleCompletion(
            modelId = localModelId,
            prompt = prompt,
            systemPrompt = BRANCH_TITLE_SYSTEM_PROMPT
        ).map { generated ->
            BranchTitleCompletion(
                text = generated,
                providerId = if (localModelId.startsWith("aicore/")) "local-gemini-nano" else "local-litert-lm",
                modelId = localModelId
            )
        }
    }

    /**
     * Builds the prompt for generating a branch title.
     */
    private fun buildBranchTitlePrompt(userMessage: String, assistantResponse: String): String {
        val truncatedUser = sanitizeForTitlePrompt(userMessage.take(500))
        val truncatedAssistant = sanitizeForTitlePrompt(assistantResponse.take(500))

        return "Generate a single emoji and a concise title (max 6 words) for this conversation branch.\n\n" +
            "NEW USER MESSAGE: $truncatedUser\n\n" +
            "ASSISTANT REPLY: $truncatedAssistant"
    }

    /**
     * Parses the AI response to extract emoji and title for a branch.
     */
    private fun parseBranchTitleResponse(response: String): BranchTitleResult {
        val trimmed = response
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace(Regex("^```[a-zA-Z0-9_-]*\\s*"), "")
            .replace(Regex("\\s*```$"), "")
            .replace(Regex("^[-*•]\\s*"), "")
            .replace(Regex("^(Response|Output|Title|Emoji):\\s*", RegexOption.IGNORE_CASE), "")
            .trim()

        // Regex to match emoji at the start
        val emojiPattern = Regex(
            "^[\\p{So}\\p{Cs}\\u200D\\uFE0F\\u2600-\\u26FF\\u2700-\\u27BF]+"
        )
        val emojiMatch = emojiPattern.find(trimmed)

        return if (emojiMatch != null && emojiMatch.range.first == 0) {
            val emoji = emojiMatch.value
            val titlePart = trimmed.substring(emojiMatch.range.last + 1).trim()
            val cleanedTitle = cleanBranchTitle(titlePart)
            BranchTitleResult(title = cleanedTitle, icon = emoji)
        } else {
            BranchTitleResult(title = cleanBranchTitle(trimmed), icon = null)
        }
    }

    private fun cleanBranchTitle(title: String): String {
        var cleaned = title
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace(Regex("^Title:\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^[:：\\-–—|]+\\s*"), "")
            .replace(Regex("[.!?]+$"), "")
            .replace("\n", " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

        val words = cleaned.split(" ")
        if (words.size > 6) {
            cleaned = words.take(6).joinToString(" ")
        }

        if (cleaned.length > 60) {
            cleaned = cleaned.take(59) + "\u2026"
        }

        return cleaned.ifBlank { "Branch" }
    }

    private fun appendImageToolInstructions(basePrompt: String, modelName: String): String {
        val model = modelName.lowercase()
        if (!model.contains("codex/")) return basePrompt
        return buildString {
            append(basePrompt)
            if (basePrompt.isNotBlank()) append("\n\n")
            append(CODEX_IMAGE_TOOL_INSTRUCTIONS)
        }
    }

    private fun extractImageToolPrompt(content: String): String? {
        return IMAGE_TOOL_DIRECTIVE_REGEX.find(content)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * Resolves whether this request should be sent to the configured image model.
     * Explicit image actions always win; otherwise we route obvious create/draw/render
     * image prompts so any chat model can seamlessly hand off to image generation.
     */
    private fun calculatePostCompletionRevealHoldMs(
        content: String,
        revealStartedAtMs: Long?,
        completedAtMs: Long
    ): Long {
        if (content.isBlank()) return 0L
        val words = content.trim().split(WHITESPACE_REGEX).count { it.isNotBlank() }
        val estimatedRevealMs = (words * 30L).coerceIn(360L, 2400L)
        val elapsedRevealMs = revealStartedAtMs?.let { completedAtMs - it } ?: 0L
        return (estimatedRevealMs - elapsedRevealMs).coerceIn(0L, 1800L)
    }

    private fun resolveImageGenerationPrompt(
        userContent: String,
        forceImageGeneration: Boolean,
        attachments: List<Attachment>
    ): String? {
        val prompt = userContent.trim()
        if (prompt.isBlank()) return null

        val explicitCommand = IMAGE_COMMAND_REGEX.find(prompt)
        if (explicitCommand != null) {
            val commandPrompt = prompt.substring(explicitCommand.range.last + 1).trim()
            return commandPrompt.ifBlank { prompt }
        }

        if (forceImageGeneration) return prompt
        if (attachments.isNotEmpty()) return null

        return if (IMAGE_REQUEST_REGEX.containsMatchIn(prompt)) prompt else null
    }

    private fun buildContextualImagePrompt(
        imagePrompt: String,
        messages: List<Message>
    ): String {
        val prompt = imagePrompt.trim()
        if (prompt.isBlank()) return imagePrompt

        val relevantMessages = messages
            .filter { it.role != MessageRole.SYSTEM }
            .takeLast(MAX_IMAGE_PROMPT_HISTORY_MESSAGES)
        val priorMessages = relevantMessages.dropLastWhile { message ->
            val content = message.content.trim()
            message.role == MessageRole.USER && (content == prompt || content.endsWith(prompt))
        }
        val hasPriorContext = priorMessages.any { message ->
            message.content.isNotBlank() || message.attachments.isNotEmpty()
        }
        if (!hasPriorContext) return prompt

        val history = relevantMessages
            .joinToString(separator = "\n") { message -> formatMessageForImagePrompt(message) }
            .trim()
        if (history.isBlank()) return prompt

        val prefix = buildString {
            appendLine("Use this chat history to resolve references, style, subjects, constraints, and requested edits for the image generation request.")
            appendLine("If the latest request refers to a prior generated or attached image, preserve the referenced subject/composition and apply the requested changes.")
            appendLine()
            appendLine("Chat history:")
        }
        val suffix = buildString {
            appendLine()
            appendLine()
            appendLine("Latest image request:")
            append(prompt)
        }
        val maxHistoryChars = (MAX_CONTEXTUAL_IMAGE_PROMPT_CHARS - prefix.length - suffix.length)
            .coerceAtLeast(0)
        val trimmedHistory = if (history.length > maxHistoryChars && maxHistoryChars > 1) {
            "…" + history.takeLast(maxHistoryChars - 1)
        } else {
            history.take(maxHistoryChars)
        }

        return prefix + trimmedHistory + suffix
    }

    private fun formatMessageForImagePrompt(message: Message): String {
        val role = when (message.role) {
            MessageRole.USER -> "User"
            MessageRole.ASSISTANT -> "Assistant"
            MessageRole.SYSTEM -> "System"
        }
        val text = sanitizeForImagePrompt(message.content)
        val attachmentSummary = if (message.attachments.isNotEmpty()) {
            val imageKind = if (message.role == MessageRole.ASSISTANT && isImageGenerationModelName(message.modelName)) {
                "generated image"
            } else {
                "attached image"
            }
            " [${message.attachments.size} $imageKind${if (message.attachments.size == 1) "" else "s"}]"
        } else {
            ""
        }
        return buildString {
            append(role)
            append(attachmentSummary)
            append(": ")
            append(text.ifBlank { "(no text)" })
        }
    }

    private fun sanitizeForImagePrompt(text: String): String {
        return text
            .replace(IMAGE_TOOL_DIRECTIVE_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .take(MAX_IMAGE_PROMPT_MESSAGE_CHARS)
    }

    private fun isImageGenerationModelName(modelName: String?): Boolean {
        return modelName?.contains("image", ignoreCase = true) == true
    }

    private data class BranchTitleResult(val title: String, val icon: String?)

    private data class BranchTitleCompletion(
        val text: String,
        val providerId: String?,
        val modelId: String
    )

    /** System instruction for branch title generation. */
    private companion object {
        const val BRANCH_TITLE_SYSTEM_PROMPT =
            "You are a title generator. You ONLY output a single emoji followed by a short title (max 6 words). " +
            "Never explain, never apologize, never refuse. No quotes, no punctuation at the end. " +
            "Focus on what makes this branch different. Example: \uD83D\uDD00 Alternative API approach"

        val IMAGE_TOOL_DIRECTIVE_REGEX = Regex(
            "\\[\\[materialchat\\.generate_image:\\s*([\\s\\S]*?)]]",
            RegexOption.IGNORE_CASE
        )
        const val CODEX_IMAGE_TOOL_INSTRUCTIONS = """
MaterialChat image generation tool:
- When the user asks you to create, draw, render, generate, or design an image, you may call the app's image generator.
- To call it, respond with exactly one directive and no surrounding prose: [[materialchat.generate_image: rewritten image prompt]]
- The rewritten image prompt should be detailed and self-contained.
- Do not use this directive for normal visual analysis or when the user only asks for advice.
"""

        val IMAGE_COMMAND_REGEX = Regex(
            "^\\s*(/image|/img|image:)\\s*",
            RegexOption.IGNORE_CASE
        )
        val WHITESPACE_REGEX = Regex("\\s+")
        val CR_TAB_REGEX = Regex("[\\r\\t]")
        val IMAGE_REQUEST_REGEX = Regex(
            "\\b(generate|create|make|draw|paint|render|design|illustrate|visualize)\\b[\\s\\S]{0,120}\\b(image|picture|photo|illustration|artwork|poster|logo|wallpaper|avatar|icon|sticker)\\b|" +
                "\\b(image|picture|photo|illustration|artwork|poster|logo|wallpaper|avatar|icon|sticker)\\b[\\s\\S]{0,80}\\b(of|showing|depicting|for)\\b",
            RegexOption.IGNORE_CASE
        )

        private const val MAX_IMAGE_PROMPT_HISTORY_MESSAGES = 12
        private const val MAX_IMAGE_PROMPT_MESSAGE_CHARS = 700
        private const val MAX_CONTEXTUAL_IMAGE_PROMPT_CHARS = 6000
        private const val MAX_RECALLED_MEMORIES_IN_PROMPT = 5
        private const val MAX_RECALLED_SNIPPETS_IN_PROMPT = 2
        private const val MAX_SNIPPET_PROMPT_CHARS = 520

        val GARBAGE_PATTERNS = listOf(
            "i don't", "i can't", "i notice", "i apologize", "i'm sorry",
            "i am not", "i cannot", "as an ai", "i'm unable",
            "tool result", "tool call", "function call",
            "previous user", "no previous", "don't have",
            "let me", "sure,", "here is", "here's",
            "based on", "the conversation"
        )
    }

    /** Detects conversational / garbage responses that aren't real titles. */
    private fun isGarbageTitleResponse(response: String): Boolean {
        val lower = response.lowercase().trim()
        if (lower.length > 120) return true
        return GARBAGE_PATTERNS.any { lower.contains(it) }
    }

    /** Strips markdown artifacts, tool references, and noise from text for the title prompt. */
    private fun sanitizeForTitlePrompt(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), "[code]")
            .replace(Regex("\\[tool_result[\\s\\S]*?]"), "")
            .replace(Regex("\\[tool_call[\\s\\S]*?]"), "")
            .replace(Regex("<tool_result>[\\s\\S]*?</tool_result>"), "")
            .replace(Regex("<tool_call>[\\s\\S]*?</tool_call>"), "")
            .replace(Regex("!\\[.*?]\\(.*?\\)"), "")
            .replace(Regex("\\[.*?]\\(.*?\\)"), "")
            .replace(Regex("#{1,6}\\s+"), "")
            .replace(Regex("\\*{1,3}(.*?)\\*{1,3}"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "(empty)" }
    }

    /**
     * Generates a title from the user's first message.
     * Truncates long messages and removes special characters.
     */
    private fun generateTitleFromMessage(content: String): String {
        val maxLength = 40
        val cleaned = content
            .replace("\n", " ")
            .replace(CR_TAB_REGEX, "")
            .trim()

        return if (cleaned.length <= maxLength) {
            cleaned
        } else {
            cleaned.take(maxLength - 1) + "\u2026"
        }
    }

    /**
     * Cancels any ongoing streaming request.
     */
    fun cancel(conversationId: String) {
        chatRepository.cancelStreaming(conversationId)
    }
}
