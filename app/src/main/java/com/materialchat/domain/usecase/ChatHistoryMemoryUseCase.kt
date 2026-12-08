package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.MemoryRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.util.TaskModelAssignmentCodec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ChatGPT/Gemini-style "Reference chat history".
 *
 * 1. [buildPromptSection]: every cloud request carries a digest of recent chats (date, title,
 *    the user's own messages) and the "About you" profile. Built from Room — no model call.
 * 2. [refreshProfileIfDue] / [rebuildProfile]: the profile is distilled by a model in the
 *    background, incrementally from chats active since the last build, with a date on every
 *    line. Users can read and edit it on the Memories screen; edits are kept by later rebuilds.
 */
@Singleton
class ChatHistoryMemoryUseCase @Inject constructor(
    private val conversationRepository: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val chatRepository: ChatRepository,
    private val providerRepository: ProviderRepository,
    private val appPreferences: AppPreferences
) {
    private val rebuildLock = Mutex()

    /**
     * The chat-history section for a request in [conversationId], or null when the feature is
     * off, the provider is on-device (small context), or there is nothing to add. Chats held by
     * on-device providers stay on the device and are never included.
     */
    suspend fun buildPromptSection(
        conversationId: String,
        provider: Provider,
        now: Long = System.currentTimeMillis(),
        userMessage: String = ""
    ): ChatHistorySection? {
        if (provider.type.isOnDevice) return null
        if (!appPreferences.referenceChatHistory.first()) return null
        val profile = appPreferences.userProfileText.first().trim().takeIf { it.isNotEmpty() }
        val digests = shareable(
            conversationRepository.getRecentChatDigests(
                excludeConversationId = conversationId,
                limit = ChatHistoryPrompt.MAX_RECENT_CHATS + DIGEST_HEADROOM
            )
        )
        val recent = ChatHistoryPrompt.numberedBlock(digests)
        val labelled = recent?.chats.orEmpty().toMutableList()
        val older = searchPastChats(conversationId, userMessage)?.let { matches ->
            // A match in a chat already listed keeps that chat's label; others get the next ones.
            val numbered = matches.map { match ->
                val existing = labelled.indexOfFirst { it.conversationId == match.conversationId }
                val label = if (existing >= 0) {
                    existing + 1
                } else {
                    labelled += com.materialchat.domain.model.ChatDigest(
                        conversationId = match.conversationId,
                        title = match.title,
                        updatedAt = match.lastMatchAt,
                        userMessages = emptyList()
                    )
                    labelled.size
                }
                label to match
            }
            PastChatSearch.block(numbered)
        }
        if (profile == null && recent == null && older == null) return null
        return ChatHistorySection(
            profile = profile,
            recentChats = recent?.text,
            now = now,
            chats = labelled,
            pastMatches = older
        )
    }

    /** Full-text search of every past chat for the current message's topic words. */
    private suspend fun searchPastChats(conversationId: String, userMessage: String): List<PastChatSearch.Match>? {
        val terms = PastChatSearch.terms(userMessage)
        if (terms.isEmpty()) return null
        val hits = runCatching {
            conversationRepository.searchPastChats(terms, conversationId, PastChatSearch.SEARCH_LIMIT)
        }.getOrDefault(emptyList())
        if (hits.isEmpty()) return null
        val onDevice = runCatching { providerRepository.getProviders() }.getOrDefault(emptyList())
            .filter { it.type.isOnDevice }
            .mapTo(HashSet()) { it.id }
        val shareableHits = hits.filter { it.providerId == null || it.providerId !in onDevice }
        return PastChatSearch.rank(shareableHits, terms).takeIf { it.isNotEmpty() }
    }

    /**
     * Rebuilds the profile in the background when worthwhile: at least [MIN_CHATS_FOR_PROFILE]
     * chats with new user messages since the last build, and at most one attempt (successful or
     * not) per [MIN_REBUILD_INTERVAL_MS], so a failing provider costs at most a few calls a day.
     */
    suspend fun refreshProfileIfDue(
        defaultProvider: Provider,
        defaultModel: String,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (!appPreferences.referenceChatHistory.first()) return false
        if (now - appPreferences.userProfileLastAttemptAt.first() < MIN_REBUILD_INTERVAL_MS) return false
        val cursor = currentCursor()
        val changed = shareable(
            conversationRepository.getRecentChatDigests(
                excludeConversationId = null,
                limit = MIN_CHATS_FOR_PROFILE + DIGEST_HEADROOM,
                updatedAfter = cursor
            )
        ).count { ChatHistoryPrompt.hasContent(it) }
        if (changed < MIN_CHATS_FOR_PROFILE) return false
        appPreferences.setUserProfileLastAttemptAt(now)
        return rebuildProfile(defaultProvider, defaultModel, now).isSuccess
    }

    /**
     * Rebuilds the profile now. The first build reads the newest [MAX_CHATS_PER_REBUILD] chats;
     * later builds read chats with new user messages since the last build, oldest first, and
     * advance the cursor only past the chats actually read, so a backlog is picked up by the
     * next build instead of being skipped. A user edit or clear made while the model is working
     * wins: the rebuilt text is then discarded.
     */
    suspend fun rebuildProfile(
        defaultProvider: Provider? = null,
        defaultModel: String? = null,
        now: Long = System.currentTimeMillis()
    ): Result<String> {
        if (!rebuildLock.tryLock()) return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.ALREADY_RUNNING))
        try {
            val revision = appPreferences.userProfileRevision.first()
            val existing = appPreferences.userProfileText.first().trim()
            val cursor = currentCursor()
            val firstBuild = cursor == 0L
            val digests = shareable(
                conversationRepository.getRecentChatDigests(
                    excludeConversationId = null,
                    limit = MAX_CHATS_PER_REBUILD,
                    updatedAfter = cursor,
                    oldestFirst = !firstBuild
                )
            )
            if (digests.isEmpty()) return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.NO_NEW_CHATS))
            val fit = ChatHistoryPrompt.fit(digests, REBUILD_CHATS_CHARS, MAX_CHATS_PER_REBUILD)
            val consumed = digests.take(fit.consumed)
            val newCursor = consumed.maxOfOrNull { it.updatedAt } ?: cursor
            if (fit.lines.isEmpty()) {
                // Only check-ins since the last build: move past them without a model call.
                if (consumed.isNotEmpty()) appPreferences.replaceUserProfileFromRebuild(existing, newCursor, revision)
                return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.NO_NEW_CHATS))
            }
            val (provider, model) = resolveModel(defaultProvider, defaultModel, consumed.lastOrNull()?.conversationId)
                ?: return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.NO_CLOUD_MODEL))
            val savedMemories = runCatching { memoryRepository.observeActiveMemories().first() }
                .getOrDefault(emptyList())
                .take(MAX_SAVED_MEMORIES_IN_REBUILD)
                .joinToString("\n") { "- ${it.content}" }
            val chats = (if (firstBuild) fit.lines else fit.lines.asReversed()).joinToString("\n")

            val prompt = buildString {
                append("Today: ${ChatHistoryPrompt.formatDate(now)}\n\n")
                append("Existing profile:\n${existing.ifEmpty { "(none yet)" }}\n\n")
                append("Saved memories (explicit, authoritative):\n${savedMemories.ifEmpty { "(none)" }}\n\n")
                append("Chats since the last update, newest first (date · title: the user's own messages):\n$chats\n\n")
                append("Return the complete updated profile.")
            }
            val result = chatRepository.generateSimpleCompletion(
                provider = provider,
                prompt = prompt,
                model = model,
                systemPrompt = PROFILE_SYSTEM_PROMPT,
                reasoningEffort = ReasoningEffort.NONE
            ).mapCatching { raw ->
                sanitizeProfile(raw) ?: throw ProfileRebuildException(ProfileRebuildException.Reason.EMPTY_RESPONSE)
            }.mapCatching { profile ->
                if (!appPreferences.replaceUserProfileFromRebuild(profile, newCursor, revision)) {
                    throw ProfileRebuildException(ProfileRebuildException.Reason.EDITED_MEANWHILE)
                }
                profile
            }
            return result
        } finally {
            rebuildLock.unlock()
        }
    }

    /** The rebuild cursor: last user-message time already folded in; 0 when there is no profile. */
    private suspend fun currentCursor(): Long =
        if (appPreferences.userProfileText.first().isBlank()) 0L else appPreferences.userProfileBuiltAt.first()

    /** Drops chats that belong to on-device providers: those never leave the device. */
    private suspend fun shareable(digests: List<com.materialchat.domain.model.ChatDigest>): List<com.materialchat.domain.model.ChatDigest> {
        if (digests.isEmpty()) return digests
        val onDevice = runCatching { providerRepository.getProviders() }.getOrDefault(emptyList())
            .filter { it.type.isOnDevice }
            .mapTo(HashSet()) { it.id }
        return if (onDevice.isEmpty()) digests else digests.filter { it.providerId == null || it.providerId !in onDevice }
    }

    private suspend fun resolveModel(
        defaultProvider: Provider?,
        defaultModel: String?,
        latestConversationId: String?
    ): Pair<Provider, String>? {
        val setting = appPreferences.memoryExtractionModel.first()
        if (setting.isNotBlank() && !TaskModelAssignmentCodec.isChatModel(setting)) {
            val (providerId, model) = TaskModelAssignmentCodec.decode(setting)
            val provider = providerId?.let { providerRepository.getProvider(it) } ?: defaultProvider
            if (provider != null && !provider.type.isOnDevice && model.isNotBlank()) return provider to model
        }
        if (defaultProvider != null && !defaultProvider.type.isOnDevice && !defaultModel.isNullOrBlank()) {
            return defaultProvider to defaultModel
        }
        val latest = latestConversationId?.let { conversationRepository.getConversation(it) } ?: return null
        val provider = providerRepository.getProvider(latest.providerId) ?: return null
        if (provider.type.isOnDevice || latest.modelName.isBlank()) return null
        return provider to latest.modelName
    }

    companion object {
        const val MIN_CHATS_FOR_PROFILE = 3
        const val MIN_REBUILD_INTERVAL_MS = 6L * 60 * 60 * 1000
        private const val DIGEST_HEADROOM = 10
        const val MAX_CHATS_PER_REBUILD = 40
        const val REBUILD_CHATS_CHARS = 14_000
        const val MAX_SAVED_MEMORIES_IN_REBUILD = 40

        internal fun sanitizeProfile(raw: String): String? {
            val text = raw.trim()
                .removePrefix("```markdown").removePrefix("```md").removePrefix("```text").removePrefix("```")
                .removeSuffix("```")
                .trim()
            if (text.isEmpty()) return null
            return if (text.length <= ChatHistoryPrompt.PROFILE_CHARS) text
            else text.take(ChatHistoryPrompt.PROFILE_CHARS).substringBeforeLast('\n').trim()
        }

        internal val PROFILE_SYSTEM_PROMPT = """
You maintain a short private profile of the user for their chat assistant, built from their past chats on their own device.

Output plain text only, no preamble. Use these headings, omitting any with nothing under them:
## Preferences
## About them
## Projects and interests
## Notable past topics

Rules:
- One fact per bullet, starting with "- ". End each bullet with the date it was last seen, like (2026-03-14).
- Only include what the user stated or clearly implied. Never guess sensitive traits (health, religion, politics, sexuality, ethnicity, finances) unless the user explicitly asked to remember them.
- Merge the existing profile with the new chats: update facts that changed, drop facts the user contradicted, drop one-off trivia and finished short-lived tasks.
- Bullets without a date were written by the user: keep them unless directly contradicted.
- Saved memories are authoritative: never contradict them.
- Write about the user in third person ("Prefers…", "Works as…"). Keep the whole profile under 350 words.
        """.trimIndent()
    }
}

/** The chat-history context for one request. */
data class ChatHistorySection(
    val profile: String?,
    val recentChats: String?,
    val now: Long,
    /** The chats behind labels c1, c2…: `chats[n - 1]` is cN. */
    val chats: List<com.materialchat.domain.model.ChatDigest> = emptyList(),
    /** Excerpts from older chats that match the current message (full-text search). */
    val pastMatches: String? = null
) {
    fun appendTo(basePrompt: String): String = ChatHistoryPrompt.append(basePrompt, profile, recentChats, now, pastMatches)

    /** Pill references for what a reply cited; unknown labels are ignored. */
    fun referencesFor(citation: ChatHistoryCitation.Parsed): Pair<List<com.materialchat.domain.model.MemoryReference>, Boolean> {
        val refs = citation.chatNumbers.mapNotNull { chats.getOrNull(it - 1) }.map { chat ->
            com.materialchat.domain.model.MemoryReference(
                id = chat.conversationId,
                label = "${chat.title.ifBlank { "Untitled" }} · ${ChatHistoryPrompt.formatDate(chat.updatedAt)}"
            )
        }
        return refs to (citation.profileUsed && profile != null)
    }
}

/** Why a profile rebuild did not happen; mapped to fixed copy by the UI. */
class ProfileRebuildException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { ALREADY_RUNNING, NO_NEW_CHATS, NO_CLOUD_MODEL, EMPTY_RESPONSE, EDITED_MEANWHILE }
}
