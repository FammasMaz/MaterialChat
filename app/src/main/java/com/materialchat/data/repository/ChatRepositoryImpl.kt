package com.materialchat.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.materialchat.data.auth.NativeAuthCredential
import com.materialchat.data.auth.NativeAuthManager
import com.materialchat.data.local.preferences.EncryptedPreferences
import com.materialchat.data.remote.api.ChatApiClient
import com.materialchat.data.remote.api.ModelListApiClient
import com.materialchat.data.remote.api.StreamingEvent
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.LocalModelBackend
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderHttpException
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.LocalModelRepository
import com.materialchat.domain.util.normalizeStreamingTextBoundary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Implementation of [ChatRepository] that handles communication with AI providers.
 *
 * Uses [ChatApiClient] for streaming chat completions and [ModelListApiClient] for
 * fetching available models. API keys are retrieved from [EncryptedPreferences].
 */
@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val chatApiClient: ChatApiClient,
    private val modelListApiClient: ModelListApiClient,
    private val encryptedPreferences: EncryptedPreferences,
    private val nativeAuthManager: NativeAuthManager,
    private val localModelRepository: LocalModelRepository,
    @ApplicationContext private val context: Context
) : ChatRepository {

    override fun sendMessage(
        provider: Provider,
        messages: List<Message>,
        model: String,
        reasoningEffort: ReasoningEffort,
        systemPrompt: String?,
        disableTools: Boolean,
        nativeWebSearch: Boolean,
        ownerId: String?
    ): Flow<StreamingState> {
        if (provider.type.isOnDevice) {
            return localModelRepository.streamChat(
                modelId = model,
                messages = messages,
                systemPrompt = systemPrompt
            ).catch { exception ->
                when (exception) {
                    is kotlinx.coroutines.CancellationException -> emit(StreamingState.Cancelled())
                    else -> emit(StreamingState.Error(error = exception))
                }
            }.flowOn(Dispatchers.IO)
        }

        return flow {
        // Use local state so parallel calls (e.g. arena) don't interfere
        val accumulatedContent = StringBuilder()
        val accumulatedThinking = StringBuilder()

        fun normalizedAccumulation() = normalizeStreamingTextBoundary(
            content = accumulatedContent.toString(),
            thinkingContent = accumulatedThinking.toString().takeIf { it.isNotEmpty() }
        )

        val apiKey = getProviderCredential(provider)

        // Create a placeholder message ID for tracking
        val messageId = java.util.UUID.randomUUID().toString()

        // Emit starting state
        emit(StreamingState.Starting)

        // Collect streaming events from the API client
        chatApiClient.streamChat(
            provider = provider,
            messages = messages,
            model = model,
            apiKey = apiKey,
            systemPrompt = systemPrompt,
            reasoningEffort = reasoningEffort,
            disableTools = disableTools,
            nativeWebSearch = nativeWebSearch,
            ownerId = ownerId
        ).collect { event ->
            when (event) {
                is StreamingEvent.Connected -> {
                    // Already emitted Starting state
                }

                is StreamingEvent.Content -> {
                    accumulatedContent.append(event.content)
                    event.thinking?.let { accumulatedThinking.append(it) }
                    val normalized = normalizedAccumulation()
                    emit(StreamingState.Streaming(
                        content = normalized.content,
                        thinkingContent = normalized.thinkingContent,
                        messageId = messageId
                    ))
                }

                is StreamingEvent.Done -> {
                    val normalized = normalizedAccumulation()
                    emit(StreamingState.Completed(
                        finalContent = normalized.content,
                        finalThinkingContent = normalized.thinkingContent,
                        messageId = messageId
                    ))
                }

                is StreamingEvent.Error -> {
                    val normalized = normalizedAccumulation()
                    android.util.Log.e("ChatRepository", "Stream error: ${event.message}")
                    // An HTTP refusal keeps its status typed on the exception and the state;
                    // a transport failure stays an IOException so consumers recognise
                    // connectivity by type; the message text is the parsed body, unchanged.
                    val status = event.httpStatus
                    val cause = when {
                        status != null -> ProviderHttpException(status, event.message)
                        event.code == StreamingEvent.Companion.ErrorCode.CONNECTION_FAILED ||
                            event.code == StreamingEvent.Companion.ErrorCode.TIMEOUT -> IOException(event.message)
                        else -> Exception(event.message)
                    }
                    emit(StreamingState.Error(
                        error = cause,
                        partialContent = normalized.content.takeIf { it.isNotEmpty() },
                        messageId = messageId,
                        httpStatus = status
                    ))
                }

                is StreamingEvent.KeepAlive -> {
                    // Ignore keep-alive events
                }
            }
        }
    }.catch { exception ->
        when (exception) {
            is CancellationException -> {
                emit(StreamingState.Cancelled())
            }
            else -> {
                emit(StreamingState.Error(
                    error = exception
                ))
            }
        }
    }.flowOn(Dispatchers.IO)
    }

    override suspend fun fetchModels(
        provider: Provider,
        apiKeyOverride: String?
    ): Result<List<AiModel>> {
        // Never let credential retrieval / local model lookups escape as a throw —
        // callers (model picker refresh) treat this as a Result, and an uncaught
        // throw here crashes the app and aborts the per-provider load loop.
        return try {
            if (provider.type.isOnDevice) {
                val backend = when (provider.type) {
                    ProviderType.LITERT_LM_LOCAL -> LocalModelBackend.LITERT_LM
                    ProviderType.AICORE_GEMINI_NANO -> LocalModelBackend.AICORE_GEMINI_NANO
                    else -> LocalModelBackend.LITERT_LM
                }
                Result.success(localModelRepository.fetchAvailableAiModels(provider.id, backend))
            } else {
                val apiKey = if (!apiKeyOverride.isNullOrBlank()) {
                    apiKeyOverride
                } else {
                    getProviderCredential(provider)
                }
                modelListApiClient.fetchModels(provider, apiKey)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun warmUpConnection(provider: Provider) {
        if (!provider.type.isOnDevice) chatApiClient.warmUpConnection(provider.baseUrl)
    }

    override fun cancelStreaming(ownerId: String?) {
        chatApiClient.cancelStreaming(ownerId)
        localModelRepository.cancelActiveGeneration()
    }

    override suspend fun testConnection(provider: Provider): Result<Boolean> {
        if (provider.type.isOnDevice) {
            val backend = when (provider.type) {
                ProviderType.LITERT_LM_LOCAL -> LocalModelBackend.LITERT_LM
                ProviderType.AICORE_GEMINI_NANO -> LocalModelBackend.AICORE_GEMINI_NANO
                else -> LocalModelBackend.LITERT_LM
            }
            val hasUsableModel = localModelRepository
                .fetchAvailableAiModels(provider.id, backend)
                .any { localModelRepository.isModelUsable(it.id) }
            return if (hasUsableModel) {
                Result.success(true)
            } else {
                Result.failure(IllegalStateException("No ${provider.type.displayName} model is downloaded or available yet"))
            }
        }

        val apiKey = getProviderCredential(provider)

        return chatApiClient.testConnection(provider, apiKey)
    }

    override suspend fun generateSimpleCompletion(
        provider: Provider,
        prompt: String,
        model: String,
        systemPrompt: String?,
        reasoningEffort: com.materialchat.domain.model.ReasoningEffort
    ): Result<String> {
        if (provider.type.isOnDevice) {
            return localModelRepository.generateSimpleCompletion(model, prompt, systemPrompt)
        }

        val apiKey = getProviderCredential(provider)

        return chatApiClient.generateSimpleCompletion(provider, prompt, model, apiKey, systemPrompt, reasoningEffort)
    }

    override suspend fun generateImage(
        provider: Provider,
        prompt: String,
        model: String,
        outputFormat: String
    ): Result<Attachment> {
        if (provider.type.isOnDevice) {
            return Result.failure(IllegalStateException("On-device text models do not support image generation"))
        }

        val apiKey = getProviderCredential(provider)

        return chatApiClient.generateImage(provider, prompt, model, apiKey, outputFormat = outputFormat)
            .map { image -> persistGeneratedImage(image.base64Data, image.mimeType) }
    }

    private suspend fun getProviderCredential(provider: Provider): String? {
        if (!provider.requiresApiKey) return null
        if (provider.type.isNativeAuth) {
            return nativeAuthManager.getFreshCredential(provider.id, provider.type)
                ?.let { NativeAuthCredential.encode(it) }
        }
        return encryptedPreferences.getApiKey(provider.id)
    }

    private fun persistGeneratedImage(base64Data: String, mimeType: String): Attachment {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        val extension = when (mimeType.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/webp" -> "webp"
            else -> "png"
        }
        val directory = File(context.filesDir, GENERATED_IMAGES_DIR).apply { mkdirs() }
        val file = File(directory, "generated_${System.currentTimeMillis()}_${UUID.randomUUID()}.$extension")
        file.outputStream().use { it.write(bytes) }
        return Attachment(
            uri = Uri.fromFile(file).toString(),
            mimeType = mimeType,
            base64Data = ""
        )
    }

    private companion object {
        const val GENERATED_IMAGES_DIR = com.materialchat.util.AttachmentFiles.GENERATED_DIR
    }
}
