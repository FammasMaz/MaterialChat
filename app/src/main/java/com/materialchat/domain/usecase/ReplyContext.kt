package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Memory
import com.materialchat.domain.model.MemoryMessageMetadata
import com.materialchat.domain.model.MemoryReference
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.RecalledMemory
import com.materialchat.domain.model.RecalledMemorySource
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.model.WebSearchConfig
import com.materialchat.domain.model.toReference
import com.materialchat.domain.repository.PersonaRepository
import com.materialchat.domain.repository.WebSearchRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val MAX_RECALLED_MEMORIES_IN_PROMPT = 5
private const val MAX_RECALLED_SNIPPETS_IN_PROMPT = 2
private const val MAX_SNIPPET_PROMPT_CHARS = 520

/** Everything a chat reply is asked with besides the messages: persona, memory and web search. */
internal data class ReplyContext(
    val systemPrompt: String,
    val webSearch: WebSearchPromptContext,
    val recalledMemories: List<RecalledMemory>,
    /** Whether this chat reads saved memories, and so may also add to them. */
    val usesSavedMemories: Boolean,
    private val chatHistory: ChatHistorySection?
) {
    /** [state] without the hidden "[[history: …]]" line. [onUse] gets what a complete reply cited. */
    fun withoutCitation(state: StreamingState, onUse: (HistoryUse?) -> Unit): StreamingState {
        if (chatHistory == null) return state
        return when (state) {
            is StreamingState.Streaming -> state.copy(content = ChatHistoryCitation.stripForDisplay(state.content))
            is StreamingState.Completed -> {
                val citation = ChatHistoryCitation.parse(state.finalContent)
                val (refs, profileUsed) = chatHistory.referencesFor(citation)
                onUse(HistoryUse(refs, profileUsed).takeIf { refs.isNotEmpty() || profileUsed })
                state.copy(finalContent = citation.content)
            }
            is StreamingState.Error -> state.copy(partialContent = state.partialContent?.let(ChatHistoryCitation::stripForDisplay))
            is StreamingState.Cancelled -> state.copy(partialContent = state.partialContent?.let(ChatHistoryCitation::stripForDisplay))
            else -> state
        }
    }
}

/** What a reply cited from "Reference chat history". */
internal data class HistoryUse(val chats: List<MemoryReference>, val profileUsed: Boolean)

/**
 * Puts together what [conversation] sends along with the question [userContent]. A temporary chat,
 * a chat without memory and a connection check get no memory at all.
 *
 * @param messages The chat so far, ending with the question
 */
internal suspend fun buildReplyContext(
    conversation: Conversation,
    provider: Provider,
    userContent: String,
    messages: List<Message>,
    systemPrompt: String,
    webSearchConfig: WebSearchConfig,
    personaRepository: PersonaRepository,
    webSearchRepository: WebSearchRepository,
    appPreferences: AppPreferences,
    recallMemories: RecallMemoriesUseCase,
    chatHistoryMemory: ChatHistoryMemoryUseCase
): ReplyContext {
    val memoryAllowed = !conversation.isEphemeral && !conversation.memoryDisabled &&
        !ConnectionCheckDetector.isConnectionCheck(userContent)
    val usesSavedMemories = memoryAllowed &&
        runCatching { appPreferences.referenceSavedMemories.first() }.getOrDefault(true)
    val chatHistory = if (!memoryAllowed) {
        null
    } else {
        runCatching { chatHistoryMemory.buildPromptSection(conversation.id, provider, userMessage = userContent) }.getOrNull()
    }
    val recalledMemories = if (!usesSavedMemories) {
        emptyList()
    } else {
        runCatching { recallMemories(userContent = userContent, messages = messages) }.getOrDefault(emptyList())
    }
    val webSearch = resolveWebSearchPromptContext(
        basePrompt = personaPrompt(conversation, systemPrompt, personaRepository),
        messages = messages,
        webSearchConfig = webSearchConfig,
        webSearchRepository = webSearchRepository
    )
    val memoryAwarePrompt = appendRecalledMemories(webSearch.systemPrompt, recalledMemories)
    return ReplyContext(
        systemPrompt = chatHistory?.appendTo(memoryAwarePrompt) ?: memoryAwarePrompt,
        webSearch = webSearch,
        recalledMemories = recalledMemories,
        usesSavedMemories = usesSavedMemories,
        chatHistory = chatHistory
    )
}

/** The persona's own prompt, or the global one. */
private suspend fun personaPrompt(
    conversation: Conversation,
    systemPrompt: String,
    personaRepository: PersonaRepository
): String = conversation.personaId?.let { personaRepository.getPersonaById(it) }?.systemPrompt ?: systemPrompt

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

/** The memory note stored with a reply, or null when memory played no part in it. */
internal fun encodeMemoryMetadata(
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

/** The memory note [metadata] with the memories that were [saved] from the reply. */
internal fun withSavedMemories(metadata: String?, saved: List<Memory>): String? {
    val note = metadata?.let { runCatching { Json.decodeFromString<MemoryMessageMetadata>(it) }.getOrNull() }
        ?: MemoryMessageMetadata()
    val recalled = note.recalled.mapTo(HashSet()) { it.id }
    return note.copy(saved = saved.filter { it.id !in recalled }.map { it.toReference() })
        .takeIf { it.hasAny }?.let { Json.encodeToString(it) }
}
