package com.materialchat.domain.usecase

import android.util.Log
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.LocalModelRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.util.TaskModelAssignmentCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Represents the result of AI title generation containing both emoji and title.
 */
data class TitleGenerationResult(
    val title: String,
    val icon: String?
)

private data class TitleCompletion(
    val text: String,
    val providerId: String?,
    val modelId: String
)

/**
 * Use case for generating AI-powered conversation titles with emoji icons.
 *
 * This use case generates a concise, meaningful title for a conversation
 * using the AI model configured in settings (or falls back to the conversation's model).
 * The title is limited to 6 words maximum and includes a relevant emoji icon.
 */
class GenerateConversationTitleUseCase @Inject constructor(
    private val chatRepository: ChatRepository,
    private val conversationRepository: ConversationRepository,
    private val providerRepository: ProviderRepository,
    private val localModelRepository: LocalModelRepository,
    private val appPreferences: AppPreferences
) {
    companion object {
        private const val TAG = "GenerateTitleUseCase"
        private const val MAX_TITLE_WORDS = 6
        private const val MAX_TITLE_LENGTH = 60
        private const val FALLBACK_MAX_LENGTH = 40

        /** System instruction for the title generation model. */
        private const val TITLE_SYSTEM_PROMPT =
            "You are a title generator. You ONLY output a single emoji followed by a short title. " +
            "Never explain, never apologize, never refuse. No quotes, no punctuation at the end. " +
            "Example output: 💻 Python Code Review"

        /** Phrases that indicate the model responded conversationally instead of generating a title. */
        private val GARBAGE_PATTERNS = listOf(
            "i don't", "i can't", "i notice", "i apologize", "i'm sorry",
            "i am not", "i cannot", "as an ai", "i'm unable",
            "tool result", "tool call", "function call",
            "previous user", "no previous", "don't have",
            "let me", "sure,", "here is", "here's",
            "based on", "the conversation"
        )

        // Regex to match emoji at the start of a string
        internal val EMOJI_PATTERN = Regex(
            "^[\\p{So}\\p{Cs}\\u200D\\uFE0F\\u2600-\\u26FF\\u2700-\\u27BF]+"
        )

        internal fun cleanTitle(title: String): String {
            var cleaned = title
                .trim()
                .removeSurrounding("\"")
                .removeSurrounding("'")
                .replace(Regex("^Title:\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("^[:：\\-–—|]+\\s*"), "")
                .replace(Regex("[.!?]+$"), "")
                .replace("\n", " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            val words = cleaned.split(" ")
            if (words.size > MAX_TITLE_WORDS) {
                cleaned = words.take(MAX_TITLE_WORDS).joinToString(" ")
            }

            if (cleaned.length > MAX_TITLE_LENGTH) {
                cleaned = cleaned.take(MAX_TITLE_LENGTH - 1) + "\u2026"
            }

            return cleaned
        }

        /** The start of the user's first message, for when no model names the chat. */
        internal fun generateFallbackTitle(content: String): String {
            val cleaned = content
                .replace("\n", " ")
                .replace(Regex("[\\r\\t]"), "")
                .trim()

            return if (cleaned.length <= FALLBACK_MAX_LENGTH) {
                cleaned
            } else {
                cleaned.take(FALLBACK_MAX_LENGTH - 1) + "\u2026"
            }
        }
    }

    /**
     * Generates an AI-powered title and emoji for a conversation.
     *
     * @param conversationId The ID of the conversation to update
     * @param userMessage The user's first message in the conversation
     * @param assistantResponse The AI's first response
     * @param replaceExisting True when the user asked for a new title; an automatic title never
     *   replaces one that is already there
     * @return Result containing the generated title or an error
     */
    suspend operator fun invoke(
        conversationId: String,
        userMessage: String,
        assistantResponse: String,
        replaceExisting: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting title generation for conversation: $conversationId")
        try {
            val conversation = conversationRepository.getConversation(conversationId)
                ?: return@withContext Result.failure(
                    IllegalStateException("Conversation not found: $conversationId")
                )

            // Check if a custom model is configured for title generation.
            // Format: either bare "modelId" (use conversation provider)
            // or "providerId|modelId" (use that specific provider).
            val customModelRaw = appPreferences.titleGenerationModel.first()
            val useChatModel = TaskModelAssignmentCodec.isChatModel(customModelRaw)
            val (customProviderId, customModelId) = TaskModelAssignmentCodec.decode(customModelRaw)
            val hasExplicitTitleModel = customModelRaw.isNotBlank() && !useChatModel

            val customProvider = customProviderId?.let { providerRepository.getProvider(it) }
            val shouldUseCustomModel = hasExplicitTitleModel && customModelId.isNotBlank() &&
                (customProviderId.isNullOrBlank() || customProvider != null)
            val conversationProvider = providerRepository.getProvider(conversation.providerId)
            val provider = when {
                shouldUseCustomModel && customProvider != null -> customProvider
                else -> conversationProvider
            }
            if (provider == null) {
                return@withContext nameAfterMessage(
                    conversationId, userMessage, IllegalStateException("Title provider not found")
                )
            }

            val modelToUse = if (shouldUseCustomModel) {
                Log.d(TAG, "Using custom title generation model: $customModelId (provider=${provider.id})")
                customModelId
            } else {
                conversation.modelName
            }

            Log.d(TAG, "Using provider: ${provider.name}, model: $modelToUse")
            val prompt = buildTitlePrompt(userMessage, assistantResponse)
            Log.d(TAG, "Prompt length: ${prompt.length}")

            val localCompletion = if (hasExplicitTitleModel || useChatModel) {
                null
            } else {
                generateWithPreferredLocalModel(prompt).getOrNull()
            }
            val result = localCompletion?.let { Result.success(it) }
                ?: chatRepository.generateSimpleCompletion(
                    provider = provider,
                    prompt = prompt,
                    model = modelToUse,
                    systemPrompt = TITLE_SYSTEM_PROMPT,
                    reasoningEffort = ReasoningEffort.NONE
                ).map { generated ->
                    TitleCompletion(
                        text = generated,
                        providerId = provider.id,
                        modelId = modelToUse
                    )
                }

            result.fold(
                onSuccess = { completion ->
                    val generatedResponse = stripThinkingTags(completion.text)
                    Log.d(TAG, "AI generated response: $generatedResponse")
                    val parsed = parseEmojiAndTitle(generatedResponse)
                    if (parsed.title.isBlank() || isGarbageTitle(generatedResponse)) {
                        Log.w(TAG, "Garbage title detected, using fallback")
                        nameAfterMessage(
                            conversationId, userMessage, IllegalStateException("The model returned no usable title"),
                            completion.providerId, completion.modelId
                        )
                    } else {
                        Log.d(TAG, "Parsed - icon: ${parsed.icon}, title: ${parsed.title}")
                        val saved = if (replaceExisting) {
                            // A name typed while the model was working wins over the generated one.
                            val untouched =
                                conversationRepository.getConversation(conversationId)?.title == conversation.title
                            if (untouched) {
                                conversationRepository.updateConversationTitleAndIcon(
                                    conversationId,
                                    parsed.title,
                                    parsed.icon
                                )
                            }
                            untouched
                        } else {
                            conversationRepository.nameUntitledConversation(conversationId, parsed.title, parsed.icon)
                        }
                        if (saved) {
                            recordTitleSource(conversationId, completion.providerId, completion.modelId)
                            Result.success(parsed.title)
                        } else {
                            Result.failure(IllegalStateException("The chat was named in the meantime"))
                        }
                    }
                },
                onFailure = { error ->
                    Log.e(TAG, "Title generation failed: ${error.message}", error)
                    nameAfterMessage(conversationId, userMessage, error, provider.id, modelToUse)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Exception during title generation: ${e.message}", e)
            try {
                nameAfterMessage(conversationId, userMessage, e)
            } catch (_: Exception) {
                Result.failure(e)
            }
        }
    }

    /**
     * What is left when no title could be generated: an untitled chat is named after its first
     * message, a chat that has a title keeps it and [cause] is reported.
     */
    private suspend fun nameAfterMessage(
        conversationId: String,
        userMessage: String,
        cause: Throwable,
        providerId: String? = null,
        modelId: String? = null
    ): Result<String> {
        val title = generateFallbackTitle(userMessage)
        if (!conversationRepository.nameUntitledConversation(conversationId, title)) return Result.failure(cause)
        if (modelId != null) recordTitleSource(conversationId, providerId, modelId)
        return Result.success(title)
    }

    private suspend fun recordTitleSource(conversationId: String, providerId: String?, modelId: String) {
        conversationRepository.updateConversationTitleGenerationMetadata(
            conversationId = conversationId,
            providerId = providerId,
            modelName = modelId,
            generatedAt = System.currentTimeMillis()
        )
    }

    private suspend fun generateWithPreferredLocalModel(prompt: String): Result<TitleCompletion> {
        if (!appPreferences.preferOnDeviceBackgroundTasks.first()) {
            return Result.failure(IllegalStateException("On-device background tasks are disabled"))
        }
        val localModelId = localModelRepository.preferredTitleModelIdOrNull()
            ?: return Result.failure(IllegalStateException("No on-device title model is available"))
        Log.d(TAG, "Using on-device title model: $localModelId")
        return localModelRepository.generateSimpleCompletion(
            modelId = localModelId,
            prompt = prompt,
            systemPrompt = TITLE_SYSTEM_PROMPT
        ).map { generated ->
            TitleCompletion(
                text = generated,
                providerId = if (localModelId.startsWith("aicore/")) "local-gemini-nano" else "local-litert-lm",
                modelId = localModelId
            )
        }
    }

    private fun stripThinkingTags(raw: String): String {
        return raw
            .replace(Regex("(?is)<think>.*?</think>"), "")
            .replace(Regex("(?is)<think>.*"), "")
            .replace(Regex("(?is)</think>"), "")
            .trim()
    }

    private fun buildTitlePrompt(userMessage: String, assistantResponse: String): String {
        val truncatedUser = sanitizeForTitlePrompt(userMessage.take(500))
        val truncatedAssistant = sanitizeForTitlePrompt(assistantResponse.take(500))

        return "Generate a single emoji and a concise title (max $MAX_TITLE_WORDS words) for this conversation.\n\n" +
            "USER MESSAGE: $truncatedUser\n\n" +
            "ASSISTANT REPLY: $truncatedAssistant"
    }

    /**
     * Strips markdown artifacts, tool references, and other noise from text
     * before including it in the title generation prompt.
     */
    private fun sanitizeForTitlePrompt(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), "[code]") // collapse code blocks
            .replace(Regex("\\[tool_result[\\s\\S]*?]"), "")  // strip tool markers
            .replace(Regex("\\[tool_call[\\s\\S]*?]"), "")
            .replace(Regex("<tool_result>[\\s\\S]*?</tool_result>"), "")
            .replace(Regex("<tool_call>[\\s\\S]*?</tool_call>"), "")
            .replace(Regex("!\\[.*?]\\(.*?\\)"), "")  // strip images
            .replace(Regex("\\[.*?]\\(.*?\\)"), "")   // strip links (keep text would be better but simpler to remove)
            .replace(Regex("#{1,6}\\s+"), "")          // strip heading markers
            .replace(Regex("\\*{1,3}(.*?)\\*{1,3}"), "$1") // strip bold/italic
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "(empty)" }
    }

    /**
     * Detects if the model responded conversationally instead of generating a title.
     */
    private fun isGarbageTitle(response: String): Boolean {
        val lower = response.lowercase().trim()
        // Too long to be a title (real titles are short)
        if (lower.length > 120) return true
        // Contains conversational / refusal phrases
        return GARBAGE_PATTERNS.any { lower.contains(it) }
    }

    /**
     * Parses the AI response to extract emoji and title.
     * Expected format: "🎯 Title Here" or just "Title Here"
     */
    private fun parseEmojiAndTitle(response: String): TitleGenerationResult {
        val trimmed = response
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace(Regex("^```[a-zA-Z0-9_-]*\\s*"), "")
            .replace(Regex("\\s*```$"), "")
            .replace(Regex("^[-*•]\\s*"), "")
            .replace(Regex("^(Response|Output|Title|Emoji):\\s*", RegexOption.IGNORE_CASE), "")
            .trim()

        // Try to find emoji at the start
        val emojiMatch = EMOJI_PATTERN.find(trimmed)

        return if (emojiMatch != null && emojiMatch.range.first == 0) {
            val emoji = emojiMatch.value
            val titlePart = trimmed.substring(emojiMatch.range.last + 1).trim()
            val cleanedTitle = cleanTitle(titlePart)
            TitleGenerationResult(
                title = cleanedTitle,
                icon = emoji
            )
        } else {
            // No emoji found at start, use the whole response as title
            TitleGenerationResult(
                title = cleanTitle(trimmed),
                icon = null
            )
        }
    }
}
