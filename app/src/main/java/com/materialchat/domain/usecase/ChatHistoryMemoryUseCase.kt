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
     * off, the provider is on-device (small context), or there is nothing to add.
     */
    suspend fun buildPromptSection(
        conversationId: String,
        provider: Provider,
        now: Long = System.currentTimeMillis()
    ): ChatHistorySection? {
        if (provider.type.isOnDevice) return null
        if (!appPreferences.referenceChatHistory.first()) return null
        val profile = appPreferences.userProfileText.first().trim().takeIf { it.isNotEmpty() }
        val digests = conversationRepository.getRecentChatDigests(
            excludeConversationId = conversationId,
            limit = ChatHistoryPrompt.MAX_RECENT_CHATS
        )
        val recent = ChatHistoryPrompt.recentChatsBlock(digests)
        if (profile == null && recent == null) return null
        return ChatHistorySection(profile = profile, recentChats = recent, now = now)
    }

    /**
     * Rebuilds the profile in the background when enough has changed: the first build once
     * [MIN_CHATS_FOR_PROFILE] chats exist, then at most every [MIN_REBUILD_INTERVAL_MS] once at
     * least [MIN_CHATS_FOR_PROFILE] chats were active since the last build.
     */
    suspend fun refreshProfileIfDue(
        defaultProvider: Provider,
        defaultModel: String,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (!appPreferences.referenceChatHistory.first()) return false
        val builtAt = appPreferences.userProfileBuiltAt.first()
        if (builtAt > 0 && now - builtAt < MIN_REBUILD_INTERVAL_MS) return false
        val changed = conversationRepository.getRecentChatDigests(
            excludeConversationId = null,
            limit = MIN_CHATS_FOR_PROFILE,
            updatedAfter = builtAt
        )
        if (changed.size < MIN_CHATS_FOR_PROFILE) return false
        return rebuildProfile(defaultProvider, defaultModel, now).isSuccess
    }

    /**
     * Rebuilds the profile now from chats active since the last build (all recent chats when
     * there is no profile). [defaultProvider]/[defaultModel] are used unless an explicit memory
     * model is assigned; when both are null the most recent chat's model is used.
     */
    suspend fun rebuildProfile(
        defaultProvider: Provider? = null,
        defaultModel: String? = null,
        now: Long = System.currentTimeMillis()
    ): Result<String> {
        if (!rebuildLock.tryLock()) return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.ALREADY_RUNNING))
        try {
            val existing = appPreferences.userProfileText.first().trim()
            val builtAt = if (existing.isEmpty()) 0L else appPreferences.userProfileBuiltAt.first()
            val digests = conversationRepository.getRecentChatDigests(
                excludeConversationId = null,
                limit = MAX_CHATS_PER_REBUILD,
                updatedAfter = builtAt
            )
            val chats = ChatHistoryPrompt.recentChatsBlock(digests, maxChars = REBUILD_CHATS_CHARS)
                ?: return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.NO_NEW_CHATS))
            val (provider, model) = resolveModel(defaultProvider, defaultModel, digests.firstOrNull()?.conversationId)
                ?: return Result.failure(ProfileRebuildException(ProfileRebuildException.Reason.NO_CLOUD_MODEL))
            val savedMemories = runCatching { memoryRepository.observeActiveMemories().first() }
                .getOrDefault(emptyList())
                .take(MAX_SAVED_MEMORIES_IN_REBUILD)
                .joinToString("\n") { "- ${it.content}" }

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
            }
            result.onSuccess { appPreferences.setUserProfile(it, builtAt = now) }
            return result
        } finally {
            rebuildLock.unlock()
        }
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
        const val MIN_REBUILD_INTERVAL_MS = 12L * 60 * 60 * 1000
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
    val now: Long
) {
    fun appendTo(basePrompt: String): String = ChatHistoryPrompt.append(basePrompt, profile, recentChats, now)
}

/** Why a profile rebuild did not happen; mapped to fixed copy by the UI. */
class ProfileRebuildException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { ALREADY_RUNNING, NO_NEW_CHATS, NO_CLOUD_MODEL, EMPTY_RESPONSE }
}
