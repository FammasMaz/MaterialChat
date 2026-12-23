package com.materialchat.domain.repository

import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for chat operations including sending messages
 * and receiving streaming responses from AI providers.
 */
interface ChatRepository {

    /**
     * Sends a message to the AI provider and streams the response.
     *
     * @param provider The AI provider to send the message to
     * @param messages The conversation history including the new message
     * @param model The model to use for generation
     * @param reasoningEffort The reasoning effort setting for compatible models
     * @param systemPrompt Optional system prompt to include
     * @return A Flow of StreamingState representing the response progress
     */
    fun sendMessage(
        provider: Provider,
        messages: List<Message>,
        model: String,
        reasoningEffort: ReasoningEffort,
        systemPrompt: String? = null,
        disableTools: Boolean = false,
        nativeWebSearch: Boolean = false,
        ownerId: String? = null
    ): Flow<StreamingState>

    /**
     * Fetches the list of available models from a provider.
     *
     * @param provider The AI provider to fetch models from
     * @param apiKeyOverride Optional API key to use instead of stored key
     * @return A list of available AI models
     */
    suspend fun fetchModels(
        provider: Provider,
        apiKeyOverride: String? = null
    ): Result<List<AiModel>>

    /**
     * Connects to [provider] ahead of the next message, so that sending does not wait for it.
     * Does nothing for a model on the phone.
     */
    fun warmUpConnection(provider: Provider)

    /**
     * Cancels ongoing streaming requests owned by [ownerId]. Work owned by a
     * different conversation or feature is left running.
     */
    fun cancelStreaming(ownerId: String?)

    /**
     * Generates a simple non-streaming completion from the AI provider.
     * Useful for short tasks like generating conversation titles.
     *
     * @param provider The AI provider to use
     * @param prompt The prompt to send
     * @param model The model to use for generation
     * @param reasoningEffort Reasoning effort hint (defaults to NONE for short tasks like titles)
     * @return The generated text, or an error
     */
    suspend fun generateSimpleCompletion(
        provider: Provider,
        prompt: String,
        model: String,
        systemPrompt: String? = null,
        reasoningEffort: ReasoningEffort = ReasoningEffort.NONE
    ): Result<String>

    /**
     * Generates a single image using the provider's OpenAI-compatible image endpoint.
     *
     * @param provider The provider to use
     * @param prompt The image prompt to send
     * @param model The configured default image generation model
     * @return An attachment pointing to the persisted image file, or an error
     */
    suspend fun generateImage(
        provider: Provider,
        prompt: String,
        model: String,
        outputFormat: String = "png"
    ): Result<Attachment>

    /**
     * Tests the connection to a provider.
     *
     * @param provider The AI provider to test
     * @return True if the connection is successful, false otherwise
     */
    suspend fun testConnection(provider: Provider): Result<Boolean>
}
