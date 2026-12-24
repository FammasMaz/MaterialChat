package com.materialchat.domain.usecase

import android.content.Context
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.di.ApplicationScope
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.ChatVs
import com.materialchat.domain.model.ChatVsOutcome
import com.materialchat.domain.model.ChatVsPhase
import com.materialchat.domain.model.ChatVsResult
import com.materialchat.domain.model.ChatVsState
import com.materialchat.domain.model.ContenderResult
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.RecalledMemorySource
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.model.WebSearchConfig
import com.materialchat.domain.repository.ArenaRepository
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.LocalModelRepository
import com.materialchat.domain.repository.PersonaRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.repository.WebSearchRepository
import com.materialchat.notifications.ImageGenerationForegroundService
import com.materialchat.ui.screens.chat.ContextWindowEstimator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What a vs is asked with. */
data class ChatVsRequest(
    val conversationId: String,
    /** The two models, in any order: which one becomes A is left to chance. */
    val models: List<String>,
    /** A new question, or null to ask the last one of the chat again. */
    val question: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val systemPrompt: String,
    val reasoningEffort: ReasoningEffort,
    val webSearchConfig: WebSearchConfig = WebSearchConfig()
)

/**
 * Two models answering the same question inside a chat ("vs").
 *
 * The answers run as an arena battle, so the vote counts for the same leaderboard, but they are
 * asked with everything a normal reply gets: the chat, the persona, memory and attachments. The
 * battle is stored under the id of the chat, with what belongs to the chat as JSON in its prompt.
 * That is how a vs survives leaving the chat and the end of the process. It is removed as soon as
 * one answer has become a normal reply.
 */
@Singleton
class ChatVsManager @Inject constructor(
    private val conversationRepository: ConversationRepository,
    private val providerRepository: ProviderRepository,
    private val personaRepository: PersonaRepository,
    private val webSearchRepository: WebSearchRepository,
    private val chatRepository: ChatRepository,
    private val localModelRepository: LocalModelRepository,
    private val arenaRepository: ArenaRepository,
    private val appPreferences: AppPreferences,
    private val runBattle: RunArenaBattleUseCase,
    private val voteBattle: VoteArenaBattleUseCase,
    private val redoWithModel: RedoWithModelUseCase,
    private val recallMemories: RecallMemoriesUseCase,
    private val extractMemories: ExtractMemoriesUseCase,
    private val chatHistoryMemory: ChatHistoryMemoryUseCase,
    private val generateTitle: GenerateConversationTitleUseCase,
    private val autoArchiveConnectionChecks: AutoArchiveConnectionChecksUseCase,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @ApplicationContext private val context: Context
) {
    private val states = MutableStateFlow<Map<String, ChatVsState>>(emptyMap())

    /** One change at a time: a second tap on a vote must find the first one done. */
    private val changes = Mutex()

    /** The side on screen, per chat: the answer that stays when the user goes on without a vote. */
    private val shownSlots = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** The models last asked, per chat, for "Try again". */
    private val askedModels = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    fun observe(conversationId: String): Flow<ChatVsState?> = flow {
        try {
            restore(conversationId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The chat opens without its vs rather than not at all.
        }
        emitAll(states.map { it[conversationId] }.distinctUntilChanged())
    }

    /** The user looks at answer A (0) or B (1). */
    fun onShown(conversationId: String, slot: Int) = shownSlots.update { it + (conversationId to slot) }

    /**
     * Asks both models and waits for the two answers, which appear together.
     *
     * @param onQuestionSaved Called once the new question is stored, even if cancelled meanwhile
     * @return Whether there is anything new to read in the chat
     */
    suspend fun run(request: ChatVsRequest, onQuestionSaved: () -> Unit = {}): Boolean {
        val conversationId = request.conversationId
        require(request.models.size == 2) { "A vs needs two models" }
        val conversation = conversationRepository.getConversation(conversationId)
            ?: throw IllegalStateException("Conversation not found: $conversationId")
        val provider = providerRepository.getProvider(conversation.providerId)
            ?: throw IllegalStateException("Provider not found: ${conversation.providerId}")
        if (provider.type.isOnDevice) checkOnDevice(request)

        if (request.question != null) {
            settle(conversationId)
            val question = Message(
                conversationId = conversationId,
                role = MessageRole.USER,
                content = request.question,
                attachments = request.attachments
            )
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                conversationRepository.addMessage(question)
                onQuestionSaved()
            }
            if (conversation.isArchived && !conversation.isEphemeral) {
                applicationScope.launch {
                    runCatching { autoArchiveConnectionChecks.onUserMessageSaved(conversationId) }
                }
            }
        }

        val stored = conversationRepository.getMessages(conversationId)
        val replaced = stored.lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT }
        val messages = if (replaced == null) stored else stored.dropLast(1)
        val question = messages.lastOrNull()?.takeIf { it.role == MessageRole.USER }
            ?: throw IllegalStateException("No question to ask again")

        // Chance decides who is A, for every vs again.
        val models = request.models.shuffled()
        val record = VsRecord(replyId = UUID.randomUUID().toString(), replacedId = replaced?.id, askedAt = System.currentTimeMillis())
        shownSlots.update { it - conversationId }
        askedModels.update { it + (conversationId to models) }
        show(conversationId, record.asState(ChatVsPhase.WAITING))
        try {
            // One that was asked before about the same question gives way.
            arenaRepository.deleteBattle(battleId(conversationId))
            ImageGenerationForegroundService.startChat(context, request.models.joinToString(" and "), conversationId)
            val sides = ask(request, conversation, provider, question, messages, models, record)
            return withContext(NonCancellable) { finish(conversation, question, models, record, sides) }
        } catch (e: Throwable) {
            withContext(NonCancellable) { abandon(conversationId, record, e) }
            if (e is CancellationException) throw e
            return false
        } finally {
            withContext(NonCancellable) {
                runCatching { ImageGenerationForegroundService.stop(context, conversationId) }
            }
        }
    }

    private suspend fun checkOnDevice(request: ChatVsRequest) {
        if (request.attachments.isNotEmpty()) {
            throw IllegalStateException(
                "On-device models support text only. Remove image attachments or switch to a cloud provider."
            )
        }
        if (request.models.any { !localModelRepository.isModelUsable(it) }) {
            throw IllegalStateException(
                "This on-device model is not ready. Open Settings → On-device models to download it first."
            )
        }
    }

    private suspend fun ask(
        request: ChatVsRequest,
        conversation: Conversation,
        provider: Provider,
        question: Message,
        messages: List<Message>,
        models: List<String>,
        record: VsRecord
    ): List<Side> {
        val replyContext = buildReplyContext(
            conversation = conversation,
            provider = provider,
            userContent = question.content,
            messages = messages,
            systemPrompt = request.systemPrompt,
            webSearchConfig = request.webSearchConfig,
            personaRepository = personaRepository,
            webSearchRepository = webSearchRepository,
            appPreferences = appPreferences,
            recallMemories = recallMemories,
            chatHistoryMemory = chatHistoryMemory
        )
        val namesChat = appPreferences.namesChatInReply(conversation, provider)
        val systemPrompt = replyContext.systemPrompt
            .let { if (namesChat) ChatLabelLine.appendTo(it, conversation.isBranch) else it }
        val webSearch = replyContext.webSearch
        val sides = models.map { Side() }
        // A phone has no room for two models at once.
        val oneAtATime = Mutex().takeIf { provider.type.isOnDevice }

        fun answer(slot: Int, model: String): Flow<StreamingState> = flow {
            val side = sides[slot]
            val startedAt = System.currentTimeMillis()
            var thinkingEndedAt: Long? = null
            chatRepository.sendMessage(
                provider = provider,
                messages = messages,
                model = model,
                reasoningEffort = request.reasoningEffort,
                systemPrompt = systemPrompt,
                disableTools = webSearch.metadata != null,
                nativeWebSearch = webSearch.nativeWebSearchEnabled,
                ownerId = "${battleId(conversation.id)}-$slot"
            ).collect { raw ->
                var historyUse: HistoryUse? = null
                val cited = replyContext.withoutCitation(raw) { historyUse = it }
                val state = if (namesChat) cited.withoutChatLabel { side.label = it } else cited
                val now = System.currentTimeMillis()
                when (state) {
                    is StreamingState.Streaming -> {
                        val thinks = !state.thinkingContent.isNullOrEmpty()
                        if (side.firstTokenMs == null && (thinks || state.content.isNotEmpty())) side.firstTokenMs = now - startedAt
                        if (thinkingEndedAt == null && thinks && state.content.isNotEmpty()) thinkingEndedAt = now
                        emit(state)
                    }
                    is StreamingState.Completed -> {
                        val native = if (!webSearch.nativeWebSearchEnabled) null else {
                            extractNativeWebSearchSources(content = state.finalContent, query = question.content)
                        }
                        val content = native?.content ?: state.finalContent
                        if (content.isBlank()) {
                            val empty = StreamingState.Error(IllegalStateException("The provider returned an empty response"))
                            side.error = empty
                            emit(empty)
                        } else {
                            side.meta = SideMeta(
                                thinkingMs = if (state.finalThinkingContent.isNullOrEmpty()) null else (thinkingEndedAt ?: now) - startedAt,
                                totalMs = now - startedAt,
                                firstTokenMs = side.firstTokenMs,
                                tokens = (ContextWindowEstimator.estimateTokens(content) +
                                    ContextWindowEstimator.estimateTokens(state.finalThinkingContent.orEmpty())).takeIf { it > 0 },
                                webSearch = (native?.metadata ?: webSearch.metadata)?.let { Json.encodeToString(it) },
                                memory = encodeMemoryMetadata(replyContext.recalledMemories, emptyList(), historyUse)
                            )
                            emit(state.copy(finalContent = content))
                        }
                    }
                    is StreamingState.Error -> {
                        side.error = state
                        emit(state)
                    }
                    else -> emit(state)
                }
            }
        }

        record.usesSavedMemories = replyContext.usesSavedMemories
        record.knownMemories = replyContext.recalledMemories
            .filter { it.source == RecalledMemorySource.EXTRACTED_MEMORY }
            .map { it.memory.content }
        runBattle(
            prompt = record.encode(),
            contenders = models.map { ArenaContenderSpec(providerId = provider.id, modelName = it) },
            battleId = battleId(conversation.id)
        ) { slot, model, _ ->
            if (oneAtATime == null) answer(slot, model) else flow { oneAtATime.withLock { emitAll(answer(slot, model)) } }
        }.collect { progress ->
            // Nothing is shown before both are done; an exception only reaches the states.
            if (progress.allFinished) progress.states.forEachIndexed { slot, state ->
                if (state is StreamingState.Error && sides[slot].error == null) sides[slot].error = state
            }
        }
        return sides
    }

    /** Both models are done. */
    private suspend fun finish(
        conversation: Conversation,
        question: Message,
        models: List<String>,
        record: VsRecord,
        sides: List<Side>
    ): Boolean {
        val battleId = battleId(conversation.id)
        val current = conversationRepository.getConversation(conversation.id)
        if (current == null) {
            // The chat was deleted in the meantime.
            arenaRepository.deleteBattle(battleId)
            states.update { it - conversation.id }
            return false
        }
        record.finishedAt = System.currentTimeMillis()
        record.sides = sides.map { it.meta }
        val answered = sides.indices.filter { sides[it].meta != null }
        if (answered.isEmpty()) {
            save(conversation.id, record, ChatVsPhase.FAILED)
            show(conversation.id, record.asState(ChatVsPhase.FAILED, error = sides.firstNotNullOfOrNull { it.error }))
            return false
        }
        val contenders = arenaRepository.getContenders(battleId)
        if (answered.size == 2) {
            save(conversation.id, record, ChatVsPhase.READY)
            show(conversation.id, record.asState(ChatVsPhase.READY, contenders.map { it.response }))
        } else changes.withLock {
            keep(conversation.id, record, contenders, answered.single(), ChatVsOutcome.ONE_FAILED)
        }
        nameChat(current, answered.firstNotNullOfOrNull { sides[it].label }, question.content, contenders[answered.first()].response)
        return true
    }

    /**
     * A name from one of the two hidden title lines. Which model wrote it is not stored: the chat
     * list shows that, and the vote may still be open.
     */
    private suspend fun nameChat(conversation: Conversation, label: ChatLabel?, question: String, answer: String) {
        if (!conversation.isUntitled) return
        when {
            label != null -> {
                label.summary?.let { conversationRepository.setConversationSummary(conversation.id, it) }
                conversationRepository.nameUntitledConversation(conversation.id, label.title, label.icon)
            }
            appPreferences.aiGeneratedTitlesEnabled.first() ->
                applicationScope.launch { generateTitle(conversation.id, question, answer) }
            else -> conversationRepository.nameUntitledConversation(
                conversation.id,
                GenerateConversationTitleUseCase.generateFallbackTitle(question)
            )
        }
    }

    /** Stopped by the user, or broken off by an error before the models could answer. */
    private suspend fun abandon(conversationId: String, record: VsRecord, cause: Throwable) {
        val stopped = cause is CancellationException
        if (stopped && record.replacedId != null) {
            // The answer that was there before comes back.
            close(conversationId)
            return
        }
        val phase = if (stopped) ChatVsPhase.STOPPED else ChatVsPhase.FAILED
        runCatching { save(conversationId, record, phase) }
        show(conversationId, record.asState(phase, error = if (stopped) null else StreamingState.Error(cause)))
    }

    /**
     * Counts the vote and keeps the winner, or on a tie the answer of the chat's own model.
     *
     * @param slot The better answer, or null for a tie
     * @return The model that won, or null when there was no winner or nothing to vote on
     */
    suspend fun vote(conversationId: String, slot: Int?): String? = withContext(NonCancellable) {
        changes.withLock {
            val battle = arenaRepository.getBattle(battleId(conversationId)) ?: return@withLock null
            val record = VsRecord.decode(battle.prompt)?.takeIf { it.phase == ChatVsPhase.READY } ?: return@withLock null
            val contenders = arenaRepository.getContenders(battle.id)
            // A vote that was counted but not finished, because the app was closed, stands.
            if (battle.winner == null) {
                voteBattle(battle.id, slot?.let { ArenaVerdict.Win(it) } ?: ArenaVerdict.Tie)
            }
            if (slot != null) {
                keep(conversationId, record, contenders, slot, ChatVsOutcome.WON)
                contenders[slot].modelName
            } else {
                val own = conversationRepository.getConversation(conversationId)?.modelName
                val kept = contenders.indexOfFirst { it.modelName == own }.coerceAtLeast(0)
                keep(conversationId, record, contenders, kept, ChatVsOutcome.TIE)
                null
            }
        }
    }

    /**
     * The chat goes on: an open vs ends here. Two answers without a vote leave the one on screen,
     * and nothing is counted.
     */
    suspend fun settle(conversationId: String): Unit = withContext(NonCancellable) {
        changes.withLock<Unit> {
            val state = states.value[conversationId] ?: return@withLock
            val open = state.open
            when {
                open == null -> states.update { it - conversationId }
                open.phase == ChatVsPhase.WAITING -> Unit
                open.phase != ChatVsPhase.READY -> close(conversationId)
                else -> {
                    val battle = arenaRepository.getBattle(battleId(conversationId))
                    val record = battle?.let { VsRecord.decode(it.prompt) }
                    if (battle == null || record == null) close(conversationId) else {
                        keep(
                            conversationId, record, arenaRepository.getContenders(battle.id),
                            shownSlots.value[conversationId] ?: 0, ChatVsOutcome.NOT_VOTED
                        )
                    }
                }
            }
        }
    }

    /** Closes a vs without answers. An answer it stood in for is shown again. */
    suspend fun close(conversationId: String) {
        arenaRepository.deleteBattle(battleId(conversationId))
        states.update { it - conversationId }
    }

    /** The models of a vs without answers, to ask them again. */
    suspend fun modelsOf(conversationId: String): List<String> =
        askedModels.value[conversationId] ?: arenaRepository.getContenders(battleId(conversationId)).map { it.modelName }

    /** Makes one answer a normal reply of the chat, and the other ones versions of it. */
    private suspend fun keep(
        conversationId: String,
        record: VsRecord,
        contenders: List<ContenderResult>,
        slot: Int,
        outcome: ChatVsOutcome
    ) {
        fun message(of: Int, id: String, chat: String): Message {
            val side = contenders[of]
            val meta = record.sides[of]
            return Message(
                id = id,
                conversationId = chat,
                role = MessageRole.ASSISTANT,
                content = side.response,
                thinkingContent = side.thinkingContent,
                thinkingDurationMs = meta?.thinkingMs,
                totalDurationMs = meta?.totalMs,
                firstTokenLatencyMs = meta?.firstTokenMs,
                generatedTokenCount = meta?.tokens,
                modelName = side.modelName,
                webSearchMetadata = meta?.webSearch,
                memoryMetadata = meta?.memory,
                createdAt = record.finishedAt
            )
        }
        conversationRepository.addMessage(message(slot, record.replyId, conversationId))
        states.update {
            it + (conversationId to ChatVsState(
                result = ChatVsResult(record.replyId, outcome, contenders.map { side -> side.modelName }, slot),
                hiddenMessageId = record.replacedId
            ))
        }
        arenaRepository.deleteBattle(battleId(conversationId))
        shownSlots.update { it - conversationId }

        val replaced = record.replacedId?.let { conversationRepository.getMessage(it) }
        val others = buildList<(String) -> Message> {
            val loser = 1 - slot
            if (record.sides[loser] != null) add { chat: String -> message(loser, UUID.randomUUID().toString(), chat) }
            replaced?.let { old -> add { chat: String -> old.copy(id = UUID.randomUUID().toString(), conversationId = chat) } }
        }
        // The reply is safe by now. Without its other versions the chat still works.
        runCatching {
            others.forEach { copy ->
                val branch = redoWithModel(conversationId, record.replyId, contenders[slot].modelName)
                val other = copy(branch)
                conversationRepository.addMessage(other)
                other.modelName?.let { conversationRepository.updateConversationModel(branch, it) }
                conversationRepository.getConversation(conversationId)?.let { chat ->
                    if (!chat.isUntitled) conversationRepository.updateConversationTitleAndIcon(branch, chat.title, chat.icon)
                }
            }
            replaced?.let { conversationRepository.deleteMessage(it.id) }
        }
        remember(conversationId, record, contenders[slot])
    }

    /** What a normal reply does for memory once it is complete. */
    private suspend fun remember(conversationId: String, record: VsRecord, kept: ContenderResult) {
        val conversation = conversationRepository.getConversation(conversationId) ?: return
        val provider = providerRepository.getProvider(conversation.providerId) ?: return
        val messages = conversationRepository.getMessages(conversationId).filter { it.id != record.replyId }
        val question = messages.lastOrNull { it.role == MessageRole.USER } ?: return
        if (record.usesSavedMemories) applicationScope.launch {
            runCatching {
                extractMemories(
                    provider = provider,
                    model = kept.modelName,
                    conversationId = conversationId,
                    sourceMessageId = question.id,
                    assistantMessageId = record.replyId,
                    userContent = question.content,
                    assistantResponse = kept.response,
                    recentMessages = messages,
                    knownMemories = record.knownMemories
                )
            }.onSuccess { saved ->
                if (saved.isNotEmpty()) conversationRepository.updateMessageMemoryMetadata(
                    record.replyId,
                    withSavedMemories(conversationRepository.getMessage(record.replyId)?.memoryMetadata, saved)
                )
            }
        }
        if (!conversation.isEphemeral && !provider.type.isOnDevice && !ConnectionCheckDetector.isConnectionCheck(question.content)) {
            applicationScope.launch {
                runCatching { chatHistoryMemory.refreshProfileIfDue(provider, conversation.modelName) }
            }
        }
    }

    /** Reads back a vs that was open when the app was closed. */
    private suspend fun restore(conversationId: String) = changes.withLock {
        if (conversationId in states.value) return@withLock
        val battle = arenaRepository.getBattle(battleId(conversationId)) ?: return@withLock
        val record = VsRecord.decode(battle.prompt)
        // Closed right after the answer was kept: only the clean-up is left.
        if (record == null || conversationRepository.getMessage(record.replyId) != null) {
            arenaRepository.deleteBattle(battle.id)
            return@withLock
        }
        val phase = if (record.phase == ChatVsPhase.WAITING) ChatVsPhase.INTERRUPTED else record.phase
        val answers = if (phase == ChatVsPhase.READY) arenaRepository.getContenders(battle.id).map { it.response } else emptyList()
        states.update { if (conversationId in it) it else it + (conversationId to record.asState(phase, answers)) }
    }

    private suspend fun save(conversationId: String, record: VsRecord, phase: ChatVsPhase) {
        record.phase = phase
        arenaRepository.getBattle(battleId(conversationId))?.let { battle ->
            arenaRepository.updateBattle(battle.copy(prompt = record.encode()))
        }
    }

    private fun show(conversationId: String, state: ChatVsState) = states.update { it + (conversationId to state) }

    /** What came of one model, while it runs. */
    private class Side {
        var label: ChatLabel? = null
        var error: StreamingState.Error? = null
        var firstTokenMs: Long? = null

        /** Set once the answer is complete. */
        var meta: SideMeta? = null
    }

    companion object {
        /** One vs per chat, found again by the id of the chat. */
        internal fun battleId(conversationId: String) = "chat-$conversationId"
    }
}

/** What a normal reply stores besides its text. */
@Serializable
internal data class SideMeta(
    val thinkingMs: Long? = null,
    val totalMs: Long? = null,
    val firstTokenMs: Long? = null,
    val tokens: Int? = null,
    val webSearch: String? = null,
    val memory: String? = null
)

/** What a stored battle has to know about the chat it belongs to. */
@Serializable
internal data class VsRecord(
    val replyId: String,
    val replacedId: String? = null,
    val askedAt: Long,
    var finishedAt: Long = askedAt,
    var phase: ChatVsPhase = ChatVsPhase.WAITING,
    /** Per side, or null for a model that did not answer. */
    var sides: List<SideMeta?> = emptyList(),
    var usesSavedMemories: Boolean = false,
    var knownMemories: List<String> = emptyList()
) {
    fun asState(phase: ChatVsPhase, answers: List<String> = emptyList(), error: StreamingState.Error? = null) = ChatVsState(
        open = ChatVs(replyId = replyId, phase = phase, askedAt = askedAt, answers = answers, error = error),
        hiddenMessageId = replacedId
    )

    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun decode(text: String): VsRecord? = runCatching { json.decodeFromString<VsRecord>(text) }.getOrNull()
    }
}
