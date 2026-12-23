package com.materialchat.data.remote.api

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.materialchat.data.auth.NativeAuthCredential
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.remote.dto.OllamaChatRequest
import com.materialchat.data.remote.dto.OllamaChatResponse
import com.materialchat.data.remote.dto.OllamaMessage
import com.materialchat.data.remote.dto.OpenAiChatRequest
import com.materialchat.data.remote.dto.OpenAiChatResponse
import com.materialchat.data.remote.dto.OpenAiContent
import com.materialchat.data.remote.dto.OpenAiContentPart
import com.materialchat.data.remote.dto.OpenAiImageGenerationRequest
import com.materialchat.data.remote.dto.OpenAiImageGenerationResponse
import com.materialchat.data.remote.dto.OpenAiMessage
import com.materialchat.data.remote.dto.ImageUrl
import com.materialchat.data.remote.sse.SseEventParser
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.model.ReasoningEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * API client for streaming chat completions from AI providers.
 *
 * Supports:
 * - OpenAI-compatible APIs (OpenAI, Groq, Together, etc.)
 * - Ollama local LLM server
 *
 * Uses OkHttp for HTTP requests and Kotlin Flow for streaming responses.
 */
class ChatApiClient(
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val appContext: Context? = null,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        coerceInputValues = true
    },
    private val sseEventParser: SseEventParser = SseEventParser.default
) {

    /**
     * Streaming calls grouped by the conversation that owns them. Cancelling a
     * stream cancels only its owner's requests so an arena battle, fusion run,
     * title generation, or assistant reply is never aborted by the chat Stop
     * button. Each flow also cancels its own call in awaitClose; this registry
     * exists for the explicit Stop path.
     */
    private val activeCallsByOwner =
        java.util.concurrent.ConcurrentHashMap<String, MutableSet<Call>>()

    private fun registerCall(ownerId: String?, call: Call) {
        activeCallsByOwner
            .getOrPut(ownerId.orEmpty()) { java.util.concurrent.CopyOnWriteArraySet() }
            .add(call)
    }

    private fun unregisterCall(ownerId: String?, call: Call) {
        val calls = activeCallsByOwner[ownerId.orEmpty()] ?: return
        calls.remove(call)
        if (calls.isEmpty()) activeCallsByOwner.remove(ownerId.orEmpty(), calls)
    }

    /**
     * Streams a chat completion from the given provider.
     *
     * @param provider The AI provider to use
     * @param messages The conversation history
     * @param model The model to use for completion
     * @param apiKey The API key (required for OpenAI-compatible providers)
     * @param systemPrompt Optional system prompt to prepend
     * @param temperature The sampling temperature (0.0-2.0)
     * @return Flow of StreamingEvents
     */
    fun streamChat(
        provider: Provider,
        messages: List<Message>,
        model: String,
        apiKey: String?,
        systemPrompt: String? = null,
        temperature: Double = 0.7,
        reasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
        disableTools: Boolean = false,
        nativeWebSearch: Boolean = false,
        ownerId: String? = null
    ): Flow<StreamingEvent> {
        return when (provider.type) {
            ProviderType.OPENAI_COMPATIBLE -> streamOpenAiChat(
                baseUrl = provider.baseUrl,
                model = model,
                messages = messages,
                apiKey = apiKey ?: "",
                systemPrompt = systemPrompt,
                temperature = temperature,
                reasoningEffort = reasoningEffort,
                disableTools = disableTools,
                nativeWebSearch = nativeWebSearch,
                ownerId = ownerId
            )
            ProviderType.OLLAMA_NATIVE -> streamOllamaChat(
                baseUrl = provider.baseUrl,
                model = model,
                messages = messages,
                systemPrompt = systemPrompt,
                temperature = temperature,
                reasoningEffort = reasoningEffort
            )
            ProviderType.GITHUB_COPILOT_NATIVE -> streamGitHubCopilotChat(
                baseUrl = provider.baseUrl,
                model = model,
                messages = messages,
                credentialJson = apiKey,
                systemPrompt = systemPrompt,
                reasoningEffort = reasoningEffort,
                ownerId = ownerId
            )
            ProviderType.CODEX_NATIVE -> streamCodexChat(
                baseUrl = provider.baseUrl,
                model = model,
                messages = messages,
                credentialJson = apiKey,
                systemPrompt = systemPrompt,
                reasoningEffort = reasoningEffort,
                ownerId = ownerId
            )
            ProviderType.ANTIGRAVITY_NATIVE -> streamAntigravityChat(
                baseUrl = provider.baseUrl,
                model = model,
                messages = messages,
                credentialJson = apiKey,
                systemPrompt = systemPrompt,
                reasoningEffort = reasoningEffort,
                temperature = temperature,
                ownerId = ownerId
            )
            ProviderType.LITERT_LM_LOCAL,
            ProviderType.AICORE_GEMINI_NANO -> flowUnsupportedProvider(provider.type)
        }
    }

    private fun flowUnsupportedProvider(type: ProviderType): Flow<StreamingEvent> = flow {
        emit(StreamingEvent.Error("${type.displayName} is handled by the local model repository"))
    }

    /**
     * Streams a chat completion from an OpenAI-compatible API.
     *
     * Uses Server-Sent Events (SSE) format for streaming.
     *
     * @param baseUrl The API base URL (e.g., "https://api.openai.com")
     * @param model The model ID (e.g., "gpt-4o")
     * @param messages The conversation history
     * @param apiKey The API key for authentication
     * @param systemPrompt Optional system prompt to prepend
     * @param temperature The sampling temperature
     * @return Flow of StreamingEvents
     */
    fun streamOpenAiChat(
        baseUrl: String,
        model: String,
        messages: List<Message>,
        apiKey: String,
        systemPrompt: String? = null,
        temperature: Double = 0.7,
        reasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
        disableTools: Boolean = false,
        nativeWebSearch: Boolean = false,
        ownerId: String? = null
    ): Flow<StreamingEvent> = callbackFlow {
        // Per-flow cancel flag so parallel streams don't interfere
        val cancelled = AtomicBoolean(false)

        // Build the message list with optional system prompt
        val openAiMessages = buildOpenAiMessages(messages, systemPrompt)

        // Create request body
        val request = OpenAiChatRequest(
            model = model,
            messages = openAiMessages,
            stream = true,
            reasoningEffort = openAiReasoningEffortValue(reasoningEffort),
            tools = if (disableTools) emptyList() else null,
            toolChoice = if (disableTools) "none" else null
        )

        val requestJson = encodeOpenAiChatRequest(request)
        val requestBody = requestJson.toRequestBody(JSON_MEDIA_TYPE)

        // Build HTTP request
        val url = buildChatCompletionsUrl(
            baseUrl = baseUrl,
            forcedVersion = if (nativeWebSearch) "v2" else null
        )
        android.util.Log.d("ChatApiClient", "OpenAI streaming URL: $url")
        android.util.Log.d(
            "ChatApiClient",
            "OpenAI request: model=$model messages=${openAiMessages.size} bytes=${requestJson.length} hasImages=${messages.any { it.attachments.isNotEmpty() }}"
        )
        val httpRequest = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(requestBody)
            .build()

        val call = okHttpClient.newCall(httpRequest)
        registerCall(ownerId, call)

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cancelled.get()) {
                    trySend(StreamingEvent.fromException(e))
                }
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    android.util.Log.d("ChatApiClient", "OpenAI response code: ${resp.code}")
                    if (!resp.isSuccessful) {
                        val errorBody = resp.body?.string() ?: "Unknown error"
                        android.util.Log.e("ChatApiClient", "OpenAI error response: $errorBody")
                        val errorMessage = parseErrorMessage(errorBody, resp.code)
                        trySend(StreamingEvent.fromHttpError(resp.code, errorMessage))
                        close()
                        return
                    }

                    // Emit connected event
                    trySend(StreamingEvent.Connected)

                    // Read streaming response
                    val body = resp.body ?: run {
                        trySend(StreamingEvent.Error("Empty response body"))
                        close()
                        return
                    }

                    try {
                        body.source().inputStream().bufferedReader().use { reader ->
                            processOpenAiStream(reader, cancelled) { event ->
                                if (!cancelled.get() && isActive) {
                                    trySend(event)
                                }
                            }
                        }
                    } catch (e: IOException) {
                        if (!cancelled.get()) {
                            trySend(StreamingEvent.fromException(e))
                        }
                    } finally {
                        close()
                    }
                }
            }
        })

        awaitClose {
            cancelled.set(true)
            unregisterCall(ownerId, call)
            call.cancel()
        }
    // trySend from the OkHttp thread never suspends: with callbackFlow's default 64-slot buffer
    // a burst of SSE lines (buffering proxies, fast models, a consumer busy with a Room write)
    // overflowed it and trySend silently DROPPED content chunks and even the terminal Done,
    // so replies came out with missing words or cut off mid-sentence. Unbounded: never drop.
    }.buffer(Channel.UNLIMITED)

    /**
     * Streams a chat completion from an Ollama server.
     *
     * Uses NDJSON (Newline-Delimited JSON) format for streaming.
     *
     * @param baseUrl The Ollama server URL (e.g., "http://localhost:11434")
     * @param model The model name (e.g., "llama3.2")
     * @param messages The conversation history
     * @param systemPrompt Optional system prompt to prepend
     * @param temperature The sampling temperature
     * @return Flow of StreamingEvents
     */
    fun streamOllamaChat(
        baseUrl: String,
        model: String,
        messages: List<Message>,
        systemPrompt: String? = null,
        temperature: Double = 0.7,
        reasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
        ownerId: String? = null
    ): Flow<StreamingEvent> = callbackFlow {
        // Per-flow cancel flag so parallel streams don't interfere
        val cancelled = AtomicBoolean(false)

        // Build the message list with optional system prompt
        val ollamaMessages = buildOllamaMessages(messages, systemPrompt)

        // Create request body with thinking enabled
        val request = OllamaChatRequest(
            model = model,
            messages = ollamaMessages,
            stream = true,
            think = reasoningEffort.enablesThinking,
            options = com.materialchat.data.remote.dto.OllamaOptions(
                temperature = temperature
            )
        )

        val requestBody = json.encodeToString(request)
            .toRequestBody(JSON_MEDIA_TYPE)

        // Build HTTP request
        val url = "${baseUrl.trimEnd('/')}/api/chat"
        val httpRequest = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        val call = okHttpClient.newCall(httpRequest)
        registerCall(ownerId, call)

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cancelled.get()) {
                    trySend(StreamingEvent.fromException(e))
                }
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errorBody = resp.body?.string() ?: "Unknown error"
                        val errorMessage = parseErrorMessage(errorBody, resp.code)
                        trySend(StreamingEvent.fromHttpError(resp.code, errorMessage))
                        close()
                        return
                    }

                    // Emit connected event
                    trySend(StreamingEvent.Connected)

                    // Read streaming response
                    val body = resp.body ?: run {
                        trySend(StreamingEvent.Error("Empty response body"))
                        close()
                        return
                    }

                    try {
                        body.source().inputStream().bufferedReader().use { reader ->
                            processOllamaStream(reader, cancelled) { event ->
                                if (!cancelled.get() && isActive) {
                                    trySend(event)
                                }
                            }
                        }
                    } catch (e: IOException) {
                        if (!cancelled.get()) {
                            trySend(StreamingEvent.fromException(e))
                        }
                    } finally {
                        close()
                    }
                }
            }
        })

        awaitClose {
            cancelled.set(true)
            unregisterCall(ownerId, call)
            call.cancel()
        }
    // trySend from the OkHttp thread never suspends: with callbackFlow's default 64-slot buffer
    // a burst of SSE lines (buffering proxies, fast models, a consumer busy with a Room write)
    // overflowed it and trySend silently DROPPED content chunks and even the terminal Done,
    // so replies came out with missing words or cut off mid-sentence. Unbounded: never drop.
    }.buffer(Channel.UNLIMITED)

    private fun streamGitHubCopilotChat(
        baseUrl: String,
        model: String,
        messages: List<Message>,
        credentialJson: String?,
        systemPrompt: String?,
        reasoningEffort: ReasoningEffort,
        ownerId: String? = null
    ): Flow<StreamingEvent> = callbackFlow {
        val credential = NativeAuthCredential.decodeOrNull(credentialJson)
        val token = credential?.accessToken
        if (token.isNullOrBlank()) {
            trySend(StreamingEvent.Error("GitHub Copilot is not authenticated. Sign in from provider settings."))
            close()
            return@callbackFlow
        }

        val cancelled = AtomicBoolean(false)
        val cleanModel = stripProviderPrefix(model)
        val requestBuilder = Request.Builder()
            .addHeader("x-initiator", "user")
            .addHeader("User-Agent", COPILOT_USER_AGENT)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Openai-Intent", "conversation-edits")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .apply {
                // Copilot rejects image parts unless the vision opt-in header is present.
                if (messages.any { it.attachments.isNotEmpty() }) {
                    addHeader("Copilot-Vision-Request", "true")
                }
            }

        val httpRequest = if (isCopilotResponsesModel(cleanModel)) {
            val payload = buildCodexResponsesPayload(cleanModel, messages, systemPrompt, reasoningEffort)
            requestBuilder
                .url("${baseUrl.trimEnd('/')}/responses")
                .addHeader("OpenAI-Beta", "responses=experimental")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        } else {
            val request = OpenAiChatRequest(
                model = cleanModel,
                messages = buildOpenAiMessages(messages, systemPrompt),
                stream = true,
                reasoningEffort = openAiReasoningEffortValue(reasoningEffort)
            )
            requestBuilder
                .url("${baseUrl.trimEnd('/')}/chat/completions")
                .post(encodeOpenAiChatRequest(request).toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }

        val call = enqueueStreamingCall(httpRequest, cancelled, ownerId) { reader ->
            if (isCopilotResponsesModel(cleanModel)) {
                processCodexResponsesStream(reader, cancelled) { event ->
                    if (!cancelled.get() && isActive) trySend(event)
                }
            } else {
                processOpenAiStream(reader, cancelled) { event ->
                    if (!cancelled.get() && isActive) trySend(event)
                }
            }
        }

        awaitClose {
            cancelled.set(true)
            unregisterCall(ownerId, call)
            call.cancel()
        }
    // trySend from the OkHttp thread never suspends: with callbackFlow's default 64-slot buffer
    // a burst of SSE lines (buffering proxies, fast models, a consumer busy with a Room write)
    // overflowed it and trySend silently DROPPED content chunks and even the terminal Done,
    // so replies came out with missing words or cut off mid-sentence. Unbounded: never drop.
    }.buffer(Channel.UNLIMITED)

    private fun streamCodexChat(
        baseUrl: String,
        model: String,
        messages: List<Message>,
        credentialJson: String?,
        systemPrompt: String?,
        reasoningEffort: ReasoningEffort,
        ownerId: String? = null
    ): Flow<StreamingEvent> = callbackFlow {
        val credential = NativeAuthCredential.decodeOrNull(credentialJson)
        val token = credential?.bearerToken
        if (token.isNullOrBlank()) {
            trySend(StreamingEvent.Error("Codex is not authenticated. Sign in from provider settings."))
            close()
            return@callbackFlow
        }

        val cancelled = AtomicBoolean(false)
        val payload = buildCodexResponsesPayload(model, messages, systemPrompt, reasoningEffort)
        val requestBuilder = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/responses")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .addHeader("OpenAI-Beta", "responses=experimental")
            .addHeader("originator", "pi")
            .addHeader("User-Agent", CODEX_USER_AGENT)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        credential.accountId?.takeIf { it.isNotBlank() }?.let {
            requestBuilder.addHeader("ChatGPT-Account-Id", it)
        }

        val call = enqueueStreamingCall(requestBuilder.build(), cancelled, ownerId) { reader ->
            processCodexResponsesStream(reader, cancelled) { event ->
                if (!cancelled.get() && isActive) trySend(event)
            }
        }

        awaitClose {
            cancelled.set(true)
            unregisterCall(ownerId, call)
            call.cancel()
        }
    // trySend from the OkHttp thread never suspends: with callbackFlow's default 64-slot buffer
    // a burst of SSE lines (buffering proxies, fast models, a consumer busy with a Room write)
    // overflowed it and trySend silently DROPPED content chunks and even the terminal Done,
    // so replies came out with missing words or cut off mid-sentence. Unbounded: never drop.
    }.buffer(Channel.UNLIMITED)

    private fun streamAntigravityChat(
        baseUrl: String,
        model: String,
        messages: List<Message>,
        credentialJson: String?,
        systemPrompt: String?,
        reasoningEffort: ReasoningEffort,
        temperature: Double,
        ownerId: String? = null
    ): Flow<StreamingEvent> = callbackFlow {
        val credential = NativeAuthCredential.decodeOrNull(credentialJson)
        val token = credential?.accessToken
        if (token.isNullOrBlank()) {
            trySend(StreamingEvent.Error("Antigravity is not authenticated. Sign in from provider settings."))
            close()
            return@callbackFlow
        }

        val cancelled = AtomicBoolean(false)
        val payload = buildAntigravityPayload(model, messages, systemPrompt, credential, reasoningEffort, temperature)
        val httpRequest = Request.Builder()
            .url("${baseUrl.trimEnd('/')}:streamGenerateContent?alt=sse")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .addHeader("User-Agent", ANTIGRAVITY_USER_AGENT)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = enqueueStreamingCall(httpRequest, cancelled, ownerId) { reader ->
            processAntigravityStream(reader, cancelled) { event ->
                if (!cancelled.get() && isActive) trySend(event)
            }
        }

        awaitClose {
            cancelled.set(true)
            unregisterCall(ownerId, call)
            call.cancel()
        }
    // trySend from the OkHttp thread never suspends: with callbackFlow's default 64-slot buffer
    // a burst of SSE lines (buffering proxies, fast models, a consumer busy with a Room write)
    // overflowed it and trySend silently DROPPED content chunks and even the terminal Done,
    // so replies came out with missing words or cut off mid-sentence. Unbounded: never drop.
    }.buffer(Channel.UNLIMITED)

    private fun kotlinx.coroutines.channels.ProducerScope<StreamingEvent>.enqueueStreamingCall(
        request: Request,
        cancelled: AtomicBoolean,
        ownerId: String?,
        processBody: (BufferedReader) -> Unit
    ): Call {
        val call = okHttpClient.newCall(request)
        registerCall(ownerId, call)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cancelled.get()) trySend(StreamingEvent.fromException(e))
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errorBody = resp.body?.string().orEmpty()
                        trySend(StreamingEvent.fromHttpError(resp.code, parseErrorMessage(errorBody, resp.code)))
                        close()
                        return
                    }
                    trySend(StreamingEvent.Connected)
                    val body = resp.body
                    if (body == null) {
                        trySend(StreamingEvent.Error("Empty response body"))
                        close()
                        return
                    }
                    try {
                        body.source().inputStream().bufferedReader().use(processBody)
                    } catch (e: IOException) {
                        if (!cancelled.get()) trySend(StreamingEvent.fromException(e))
                    } finally {
                        unregisterCall(ownerId, call)
                        close()
                    }
                }
            }
        })
        return call
    }

    /**
     * Opens the connection to the server of [baseUrl] and keeps it for the next message, which then
     * leaves without waiting for the address lookup and the secure handshake. Sends no key and no
     * text; whatever the server answers, or that it does not, is ignored.
     */
    fun warmUpConnection(baseUrl: String) {
        val url = baseUrl.toHttpUrlOrNull()?.resolve("/") ?: return
        // The same connections, but a redirect to a web page is not followed.
        val client = okHttpClient.newBuilder().followRedirects(false).build()
        client.newCall(Request.Builder().url(url).head().build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) = response.close()
        })
    }

    /**
     * Cancels the active streaming requests belonging to [ownerId].
     *
     * Only that owner's calls are cancelled; unrelated work in flight (arena
     * battles, fusion, title generation, the assistant) keeps running.
     */
    fun cancelStreaming(ownerId: String?) {
        val key = ownerId.orEmpty()
        val calls = activeCallsByOwner.remove(key) ?: return
        calls.forEach { it.cancel() }
        calls.clear()
    }

    /**
     * Generates a simple non-streaming completion from the AI provider.
     * Useful for short tasks like generating conversation titles.
     *
     * @param provider The provider to use
     * @param prompt The prompt to send
     * @param model The model to use
     * @param apiKey The API key (if required)
     * @return Result containing the generated text or an error
     */
    suspend fun generateSimpleCompletion(
        provider: Provider,
        prompt: String,
        model: String,
        apiKey: String?,
        systemPrompt: String? = null,
        reasoningEffort: ReasoningEffort = ReasoningEffort.NONE
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            when (provider.type) {
                ProviderType.OPENAI_COMPATIBLE -> generateOpenAiCompletion(
                    baseUrl = provider.baseUrl,
                    model = model,
                    prompt = prompt,
                    apiKey = apiKey ?: "",
                    systemPrompt = systemPrompt,
                    reasoningEffort = reasoningEffort
                )
                ProviderType.OLLAMA_NATIVE -> generateOllamaCompletion(
                    baseUrl = provider.baseUrl,
                    model = model,
                    prompt = prompt,
                    systemPrompt = systemPrompt,
                    reasoningEffort = reasoningEffort
                )
                ProviderType.CODEX_NATIVE,
                ProviderType.GITHUB_COPILOT_NATIVE,
                ProviderType.ANTIGRAVITY_NATIVE -> generateStreamingBackedCompletion(
                    provider = provider,
                    prompt = prompt,
                    model = model,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    reasoningEffort = reasoningEffort
                )
                ProviderType.LITERT_LM_LOCAL,
                ProviderType.AICORE_GEMINI_NANO -> Result.failure(
                    IOException("${provider.type.displayName} completions are handled by the local model repository")
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Generates an image using an OpenAI-compatible /v1/images/generations endpoint.
     * Returns base64 image data so callers can persist generated images alongside chats.
     */
    suspend fun generateImage(
        provider: Provider,
        prompt: String,
        model: String,
        apiKey: String?,
        size: String = "1024x1024",
        quality: String? = null,
        outputFormat: String = "png",
        ownerId: String? = IMAGE_GENERATION_OWNER
    ): Result<GeneratedImageData> = withContext(Dispatchers.IO) {
        try {
            val imageModel = model.ifBlank { AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL }
            when (provider.type) {
                ProviderType.OPENAI_COMPATIBLE -> generateOpenAiImage(
                    baseUrl = provider.baseUrl,
                    model = imageModel,
                    prompt = prompt,
                    apiKey = apiKey ?: "",
                    size = size,
                    quality = quality,
                    outputFormat = outputFormat,
                    ownerId = ownerId
                )
                ProviderType.OLLAMA_NATIVE -> Result.failure(
                    IOException("Image generation requires a Codex or OpenAI-compatible provider")
                )
                ProviderType.CODEX_NATIVE -> generateCodexNativeImage(
                    baseUrl = provider.baseUrl,
                    prompt = prompt,
                    model = imageModel,
                    credentialJson = apiKey,
                    size = size,
                    qualityOverride = quality,
                    outputFormat = outputFormat,
                    ownerId = ownerId
                )
                ProviderType.GITHUB_COPILOT_NATIVE,
                ProviderType.ANTIGRAVITY_NATIVE,
                ProviderType.LITERT_LM_LOCAL,
                ProviderType.AICORE_GEMINI_NANO -> Result.failure(
                    IOException("Image generation is currently supported for Codex and OpenAI-compatible providers only")
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun generateStreamingBackedCompletion(
        provider: Provider,
        prompt: String,
        model: String,
        apiKey: String?,
        systemPrompt: String?,
        reasoningEffort: ReasoningEffort = ReasoningEffort.NONE
    ): Result<String> {
        val content = StringBuilder()
        var error: StreamingEvent.Error? = null
        val messages = listOf(
            Message(
                conversationId = "simple-completion",
                role = MessageRole.USER,
                content = prompt
            )
        )
        streamChat(
            provider = provider,
            messages = messages,
            model = model,
            apiKey = apiKey,
            systemPrompt = systemPrompt,
            reasoningEffort = reasoningEffort,
            disableTools = true
        ).collect { event ->
            when (event) {
                is StreamingEvent.Content -> content.append(event.content)
                is StreamingEvent.Error -> error = event
                else -> Unit
            }
        }
        error?.let { return Result.failure(IOException(it.message)) }
        return Result.success(content.toString())
    }

    /**
     * Generates a non-streaming completion from an OpenAI-compatible API.
     */
    private fun generateOpenAiCompletion(
        baseUrl: String,
        model: String,
        prompt: String,
        apiKey: String,
        systemPrompt: String? = null,
        reasoningEffort: ReasoningEffort = ReasoningEffort.NONE
    ): Result<String> {
        val messages = buildList {
            if (!systemPrompt.isNullOrBlank()) {
                add(OpenAiMessage(role = "system", content = OpenAiContent.Text(systemPrompt)))
            }
            add(OpenAiMessage(role = "user", content = OpenAiContent.Text(prompt)))
        }
        val request = OpenAiChatRequest(
            model = model,
            messages = messages,
            stream = false,
            reasoningEffort = openAiReasoningEffortValue(reasoningEffort)
        )

        val requestBody = encodeOpenAiChatRequest(request)
            .toRequestBody(JSON_MEDIA_TYPE)

        val url = buildChatCompletionsUrl(baseUrl)
        val httpRequest = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        val response = okHttpClient.newCall(httpRequest).execute()
        return response.use { resp ->
            if (!resp.isSuccessful) {
                val errorBody = resp.body?.string() ?: "Unknown error"
                return@use Result.failure(IOException("API error ${resp.code}: $errorBody"))
            }

            val body = resp.body?.string() ?: return@use Result.failure(IOException("Empty response"))
            try {
                val jsonResponse = json.decodeFromString<OpenAiChatResponse>(body)
                val content = jsonResponse.choices.firstOrNull()?.message?.content
                    ?: return@use Result.failure(IOException("No content in response"))
                Result.success(content.trim())
            } catch (e: Exception) {
                Result.failure(IOException("Failed to parse response: ${e.message}"))
            }
        }
    }

    private fun openAiReasoningEffortValue(reasoningEffort: ReasoningEffort): String? {
        return reasoningEffort.takeUnless { it == ReasoningEffort.NONE }?.apiValue
    }

    private fun encodeOpenAiChatRequest(request: OpenAiChatRequest): String {
        val jsonObject = json.encodeToJsonElement(OpenAiChatRequest.serializer(), request).jsonObject
        return JsonObject(jsonObject.filterValues { it !is JsonNull }).toString()
    }

    /**
     * Generates a base64 image from an OpenAI-compatible image endpoint.
     */
    private fun generateOpenAiImage(
        baseUrl: String,
        model: String,
        prompt: String,
        apiKey: String,
        size: String,
        quality: String?,
        outputFormat: String,
        ownerId: String?
    ): Result<GeneratedImageData> {
        val request = OpenAiImageGenerationRequest(
            model = model,
            prompt = prompt,
            n = 1,
            size = size,
            quality = quality,
            outputFormat = outputFormat.lowercase()
        )

        val imageClient = okHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.MINUTES)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.MINUTES)
            .build()

        var lastError: IOException? = null
        val urls = buildImagesGenerationsUrlsWithFallback(baseUrl)
        // GPT Image always returns base64 and does not accept response_format.
        val payload = json.encodeToJsonElement(OpenAiImageGenerationRequest.serializer(), request).jsonObject
        val requestBody = JsonObject(payload.filterNot { (key, value) ->
            value is JsonNull || (key == "response_format" && model.startsWith("gpt-image-"))
        }).toString().toRequestBody(JSON_MEDIA_TYPE)
        for ((index, url) in urls.withIndex()) {
            val httpRequestBuilder = Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json")
                .post(requestBody)

            if (apiKey.isNotBlank()) {
                httpRequestBuilder.addHeader("Authorization", "Bearer $apiKey")
            }

            val call = imageClient.newCall(httpRequestBuilder.build())
            registerCall(ownerId, call)
            try {
                val response = call.execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errorBody = resp.body?.string() ?: "Unknown error"
                        lastError = IOException("Image API error ${resp.code}: $errorBody")
                        if (resp.code != 404 || index == urls.lastIndex) {
                            return Result.failure(lastError!!)
                        }
                        return@use
                    }

                    val body = resp.body?.string()
                        ?: return Result.failure(IOException("Empty image response"))
                    try {
                        val imageResponse = json.decodeFromString<OpenAiImageGenerationResponse>(body)
                        val image = imageResponse.data.firstOrNull()
                            ?: return Result.failure(IOException("Image response contained no data"))
                        val base64 = image.b64Json
                            ?: return Result.failure(IOException("Image response did not include b64_json"))
                        return Result.success(
                            GeneratedImageData(
                                base64Data = base64,
                                mimeType = outputFormat.toMimeType(),
                                model = imageResponse.model ?: model
                            )
                        )
                    } catch (e: Exception) {
                        return Result.failure(IOException("Failed to parse image response: ${e.message}"))
                    }
                }
            } finally {
                unregisterCall(ownerId, call)
            }
        }

        return Result.failure(lastError ?: IOException("Image API request failed"))
    }

    private fun generateCodexNativeImage(
        baseUrl: String,
        prompt: String,
        model: String,
        credentialJson: String?,
        size: String,
        qualityOverride: String?,
        outputFormat: String,
        ownerId: String?
    ): Result<GeneratedImageData> {
        val credential = NativeAuthCredential.decodeOrNull(credentialJson)
        val token = credential?.bearerToken
            ?: return Result.failure(IOException("Codex is not authenticated. Sign in from provider settings."))
        val options = resolveCodexImageOptions(model, size, qualityOverride, outputFormat)
        val payload = buildCodexImagePayload(prompt, options)

        val imageClient = okHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.MINUTES)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.MINUTES)
            .build()

        val requestBuilder = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/responses")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .addHeader("OpenAI-Beta", "responses=experimental")
            .addHeader("originator", "pi")
            .addHeader("User-Agent", CODEX_USER_AGENT)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        credential.accountId?.takeIf { it.isNotBlank() }?.let {
            requestBuilder.addHeader("ChatGPT-Account-Id", it)
        }

        val call = imageClient.newCall(requestBuilder.build())
        registerCall(ownerId, call)
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    return@use Result.failure(IOException("Codex image API error ${response.code}: $errorBody"))
                }
                val body = response.body ?: return@use Result.failure(IOException("Empty Codex image response"))
                val imageB64 = body.source().inputStream().bufferedReader().use { reader ->
                    collectCodexImageResult(reader)
                }
                if (imageB64.isBlank()) {
                    Result.failure(IOException("Codex image response contained no image_generation result"))
                } else {
                    Result.success(
                        GeneratedImageData(
                            base64Data = imageB64,
                            mimeType = options.outputFormat.toMimeType(),
                            model = options.requestedModel
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            unregisterCall(ownerId, call)
        }
    }

    private fun buildCodexImagePayload(prompt: String, options: CodexImageOptions): JsonObject = buildJsonObject {
        put("model", CODEX_IMAGE_HOST_MODEL)
        put("store", false)
        put("stream", true)
        put("instructions", CODEX_IMAGE_INSTRUCTIONS)
        put("input", buildJsonArray {
            add(buildJsonObject {
                put("type", "message")
                put("role", "user")
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "input_text")
                        put("text", prompt)
                    })
                })
            })
        })
        put("tools", buildJsonArray {
            add(buildJsonObject {
                put("type", "image_generation")
                put("model", options.toolModel)
                put("size", options.size)
                put("quality", options.quality)
                put("output_format", options.outputFormat)
                put("background", "opaque")
                put("partial_images", 1)
            })
        })
        put("tool_choice", buildJsonObject {
            put("type", "allowed_tools")
            put("mode", "required")
            put("tools", buildJsonArray {
                add(buildJsonObject { put("type", "image_generation") })
            })
        })
    }

    private fun collectCodexImageResult(reader: BufferedReader): String {
        var imageB64 = ""
        var currentEvent: String? = null
        reader.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> {
                    val data = line.removePrefix("data:").trim()
                    if (data.isBlank() || data == "[DONE]") return@forEach
                    imageB64 = extractCodexImageFromEvent(data, currentImageB64 = imageB64, eventName = currentEvent)
                }
            }
        }
        return imageB64
    }

    private fun extractCodexImageFromEvent(
        data: String,
        currentImageB64: String,
        eventName: String?
    ): String {
        return runCatching {
            val event = json.parseToJsonElement(data).jsonObject
            when (event.string("type") ?: eventName) {
                "response.image_generation_call.partial_image" -> {
                    event.string("partial_image_b64") ?: currentImageB64
                }
                "response.output_item.done" -> {
                    val item = event["item"]?.jsonObject
                    if (item?.string("type") == "image_generation_call") {
                        item.string("result") ?: currentImageB64
                    } else {
                        currentImageB64
                    }
                }
                "response.completed" -> {
                    val output = event["response"]?.jsonObject?.get("output")?.jsonArray
                    output?.firstNotNullOfOrNull { element ->
                        val item = element.jsonObject
                        item.string("result")?.takeIf { item.string("type") == "image_generation_call" }
                    } ?: currentImageB64
                }
                "error" -> throw IOException(event.string("message") ?: data)
                else -> currentImageB64
            }
        }.getOrElse { currentImageB64 }
    }

    private fun resolveCodexImageOptions(
        model: String,
        size: String,
        qualityOverride: String?,
        outputFormat: String
    ): CodexImageOptions {
        val normalized = model.substringAfterLast('/')
        // Only the legacy Image 2 presets encode quality in the model ID.
        val tier = CODEX_IMAGE_QUALITIES.firstOrNull { normalized.equals("gpt-image-2-$it", ignoreCase = true) }
        val quality = qualityOverride?.lowercase()?.takeIf { it in CODEX_IMAGE_QUALITIES } ?: tier ?: "medium"
        val safeSize = size.takeIf { it in CODEX_IMAGE_SIZES } ?: "1024x1024"
        val safeFormat = outputFormat.lowercase().takeIf { it in CODEX_IMAGE_OUTPUT_FORMATS } ?: "png"
        return CodexImageOptions(
            requestedModel = model,
            toolModel = if (tier != null) "gpt-image-2" else normalized,
            quality = quality,
            size = safeSize,
            outputFormat = safeFormat
        )
    }

    /**
     * Generates a non-streaming completion from an Ollama server.
     * Uses streaming mode internally since some Ollama proxies don't support stream=false.
     */
    private fun generateOllamaCompletion(
        baseUrl: String,
        model: String,
        prompt: String,
        systemPrompt: String? = null,
        reasoningEffort: ReasoningEffort = ReasoningEffort.NONE
    ): Result<String> {
        val messages = buildList {
            if (!systemPrompt.isNullOrBlank()) {
                add(OllamaMessage(role = "system", content = systemPrompt))
            }
            add(OllamaMessage(role = "user", content = prompt))
        }
        // Use streaming mode like the regular chat - some APIs don't support stream=false
        val request = OllamaChatRequest(
            model = model,
            messages = messages,
            stream = true,
            think = reasoningEffort.enablesThinking,
            options = com.materialchat.data.remote.dto.OllamaOptions(temperature = 0.7)
        )

        val jsonBody = json.encodeToString(request)
        android.util.Log.d("ChatApiClient", "Ollama request URL: ${baseUrl.trimEnd('/')}/api/chat")
        android.util.Log.d("ChatApiClient", "Ollama request body: $jsonBody")

        val requestBody = jsonBody.toRequestBody(JSON_MEDIA_TYPE)

        val url = "${baseUrl.trimEnd('/')}/api/chat"
        val httpRequest = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        val response = okHttpClient.newCall(httpRequest).execute()
        return response.use { resp ->
            if (!resp.isSuccessful) {
                val errorBody = resp.body?.string() ?: "Unknown error"
                android.util.Log.e("ChatApiClient", "Ollama error response: $errorBody")
                return@use Result.failure(IOException("API error ${resp.code}: $errorBody"))
            }

            // Collect streaming response chunks
            val reader = resp.body?.source()?.inputStream()?.bufferedReader()
                ?: return@use Result.failure(IOException("Empty response"))

            val contentBuilder = StringBuilder()
            reader.useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    try {
                        val chunk = json.decodeFromString<OllamaChatResponse>(line)
                        chunk.message?.content?.let { contentBuilder.append(it) }
                        if (chunk.done) break
                    } catch (e: Exception) {
                        android.util.Log.w("ChatApiClient", "Failed to parse chunk: $line")
                    }
                }
            }

            val content = contentBuilder.toString().trim()
            android.util.Log.d("ChatApiClient", "Ollama collected response: $content")

            if (content.isEmpty()) {
                Result.failure(IOException("No content in response"))
            } else {
                Result.success(content)
            }
        }
    }

    /**
     * Tests connectivity to a provider by making a simple request.
     *
     * @param provider The provider to test
     * @param apiKey The API key (if required)
     * @return Result containing success or error
     */
    suspend fun testConnection(
        provider: Provider,
        apiKey: String?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            if (provider.type == ProviderType.CODEX_NATIVE || provider.type == ProviderType.ANTIGRAVITY_NATIVE) {
                val credential = NativeAuthCredential.decodeOrNull(apiKey)
                return@withContext if (!credential?.bearerToken.isNullOrBlank()) {
                    Result.success(true)
                } else {
                    Result.failure(IOException("${provider.type.displayName} is not authenticated"))
                }
            }

            val urls = when (provider.type) {
                ProviderType.OPENAI_COMPATIBLE -> buildModelsUrlsWithFallback(provider.baseUrl)
                ProviderType.OLLAMA_NATIVE -> listOf("${provider.baseUrl.trimEnd('/')}/api/tags")
                ProviderType.GITHUB_COPILOT_NATIVE -> listOf("${provider.baseUrl.trimEnd('/')}/models")
                ProviderType.CODEX_NATIVE,
                ProviderType.ANTIGRAVITY_NATIVE,
                ProviderType.LITERT_LM_LOCAL,
                ProviderType.AICORE_GEMINI_NANO -> emptyList()
            }

            var lastError: Exception? = null
            for (url in urls) {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .get()

                when (provider.type) {
                    ProviderType.OPENAI_COMPATIBLE -> if (!apiKey.isNullOrBlank()) {
                        requestBuilder.addHeader("Authorization", "Bearer $apiKey")
                    }
                    ProviderType.GITHUB_COPILOT_NATIVE -> {
                        val token = NativeAuthCredential.decodeOrNull(apiKey)?.accessToken
                        if (!token.isNullOrBlank()) {
                            requestBuilder.addHeader("Authorization", "Bearer $token")
                        }
                        requestBuilder.addHeader("User-Agent", COPILOT_USER_AGENT)
                    }
                    else -> Unit
                }

                val response = okHttpClient.newCall(requestBuilder.build()).execute()
                response.use { resp ->
                    if (resp.isSuccessful) {
                        return@withContext Result.success(true)
                    }
                    lastError = IOException("Connection test failed: ${resp.code}")
                    // If 404, try the next fallback URL
                    if (resp.code != 404) {
                        return@withContext Result.failure(lastError!!)
                    }
                }
            }
            Result.failure(lastError ?: IOException("Connection test failed"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Processes an OpenAI SSE stream line by line.
     */
    private fun processOpenAiStream(
        reader: BufferedReader,
        cancelled: AtomicBoolean,
        onEvent: (StreamingEvent) -> Unit
    ) {
        var hasContent = false
        var lastModel: String? = null

        reader.lineSequence().forEach { line ->
            if (cancelled.get()) return

            val event = sseEventParser.parseOpenAiEvent(line)

            when (event) {
                is StreamingEvent.Done -> {
                    onEvent(event)
                    return
                }
                is StreamingEvent.Error -> {
                    // One malformed line in the middle of a healthy reply (a proxy's stray
                    // non-JSON data line, an odd vendor event) used to abort the stream and cut
                    // the reply off there. Once content is flowing, skip unparseable lines;
                    // real error envelopes still end the stream.
                    if (hasContent && event.code == StreamingEvent.Companion.ErrorCode.PARSE_ERROR) {
                        android.util.Log.w("ChatApiClient", "Skipping unparseable stream line")
                        return@forEach
                    }
                    android.util.Log.e("ChatApiClient", "Stream error: ${event.message}")
                    onEvent(event)
                    return
                }
                is StreamingEvent.Content -> {
                    hasContent = true
                    onEvent(event)
                }
                is StreamingEvent.Connected,
                is StreamingEvent.KeepAlive -> {
                    // Ignore keep-alive events during streaming
                }
                null -> {
                    // Unknown line format, skip
                }
            }
        }

        // If stream ended naturally without explicit Done (some APIs combine content+finish in one chunk)
        // emit Done to properly finalize the message
        if (hasContent && !cancelled.get()) {
            onEvent(StreamingEvent.Done(model = lastModel))
        }
    }

    /**
     * Processes an Ollama NDJSON stream line by line.
     */
    private fun processOllamaStream(
        reader: BufferedReader,
        cancelled: AtomicBoolean,
        onEvent: (StreamingEvent) -> Unit
    ) {
        reader.lineSequence().forEach { line ->
            if (cancelled.get()) return

            val event = sseEventParser.parseOllamaEvent(line)

            when (event) {
                is StreamingEvent.Done -> {
                    onEvent(event)
                    return
                }
                is StreamingEvent.Error -> {
                    onEvent(event)
                    return
                }
                is StreamingEvent.Content -> {
                    onEvent(event)
                }
                is StreamingEvent.Connected,
                is StreamingEvent.KeepAlive -> {
                    // Ignore keep-alive events during streaming
                }
                null -> {
                    // Unknown line format, skip
                }
            }
        }
    }

    /**
     * Converts domain Messages to OpenAI format with optional system prompt.
     * Handles multimodal messages with image attachments.
     */
    private fun buildOpenAiMessages(
        messages: List<Message>,
        systemPrompt: String?
    ): List<OpenAiMessage> {
        val result = mutableListOf<OpenAiMessage>()

        if (!systemPrompt.isNullOrBlank()) {
            result.add(OpenAiMessage(
                role = "system",
                content = OpenAiContent.Text(systemPrompt)
            ))
        }

        messages.forEach { message ->
            if (message.role == MessageRole.ASSISTANT && message.attachments.isNotEmpty()) {
                addGeneratedImageReferenceForOpenAi(result, message)
                return@forEach
            }

            val imageParts = if (message.role == MessageRole.USER) {
                buildOpenAiImageParts(message.attachments)
            } else {
                emptyList()
            }
            val content = if (imageParts.isNotEmpty()) {
                val parts = mutableListOf<OpenAiContentPart>()
                parts.add(OpenAiContentPart.TextPart(
                    text = message.content.ifBlank { "Please consider the attached image." }
                ))
                parts.addAll(imageParts)
                OpenAiContent.Parts(parts)
            } else {
                OpenAiContent.Text(message.content)
            }

            result.add(OpenAiMessage(
                role = message.role.toApiRole(),
                content = content
            ))
        }

        return result
    }

    private fun addGeneratedImageReferenceForOpenAi(
        result: MutableList<OpenAiMessage>,
        message: Message
    ) {
        result.add(OpenAiMessage(
            role = "assistant",
            content = OpenAiContent.Text(message.content.ifBlank { "Generated image." })
        ))

        val imageParts = buildOpenAiImageParts(message.attachments)
        if (imageParts.isEmpty()) return

        val parts = mutableListOf<OpenAiContentPart>()
        parts.add(OpenAiContentPart.TextPart(
            text = "Reference image generated by the assistant earlier in this conversation. Use it as visual context for the user's next request."
        ))
        parts.addAll(imageParts)
        result.add(OpenAiMessage(
            role = "user",
            content = OpenAiContent.Parts(parts)
        ))
    }

    private fun buildOpenAiImageParts(attachments: List<Attachment>): List<OpenAiContentPart> {
        return attachments.mapNotNull { attachment ->
            val base64 = attachment.resolveBase64Data()
            if (base64.isNullOrBlank()) {
                android.util.Log.w("ChatApiClient", "Skipping image attachment with unavailable bytes: ${attachment.uri}")
                null
            } else {
                val dataUrl = "data:${attachment.mimeType};base64,$base64"
                OpenAiContentPart.ImageUrlPart(imageUrl = ImageUrl(url = dataUrl))
            }
        }
    }

    /**
     * Converts domain Messages to Ollama format with optional system prompt.
     * Handles multimodal messages with image attachments.
     */
    private fun buildOllamaMessages(
        messages: List<Message>,
        systemPrompt: String?
    ): List<OllamaMessage> {
        val result = mutableListOf<OllamaMessage>()

        if (!systemPrompt.isNullOrBlank()) {
            result.add(OllamaMessage(role = "system", content = systemPrompt))
        }

        messages.forEach { message ->
            if (message.role == MessageRole.ASSISTANT && message.attachments.isNotEmpty()) {
                result.add(OllamaMessage(
                    role = "assistant",
                    content = message.content.ifBlank { "Generated image." }
                ))
                val generatedImages = buildOllamaImages(message.attachments)
                if (generatedImages.isNotEmpty()) {
                    result.add(OllamaMessage(
                        role = "user",
                        content = "Reference image generated by the assistant earlier in this conversation. Use it as visual context for the user's next request.",
                        images = generatedImages
                    ))
                }
                return@forEach
            }

            val images = if (message.role == MessageRole.USER) {
                buildOllamaImages(message.attachments).takeIf { it.isNotEmpty() }
            } else {
                null
            }

            result.add(OllamaMessage(
                role = message.role.toApiRole(),
                content = if (message.content.isBlank() && images != null) {
                    "Please consider the attached image."
                } else {
                    message.content
                },
                images = images
            ))
        }

        return result
    }

    private fun buildOllamaImages(attachments: List<Attachment>): List<String> {
        return attachments.mapNotNull { attachment ->
            attachment.resolveBase64Data().also { base64 ->
                if (base64.isNullOrBlank()) {
                    android.util.Log.w("ChatApiClient", "Skipping image attachment with unavailable bytes: ${attachment.uri}")
                }
            }?.takeIf { it.isNotBlank() }
        }
    }

    private fun Attachment.resolveBase64Data(): String? {
        if (base64Data.isNotBlank()) return base64Data
        val bytes = readAttachmentBytes(uri) ?: return null
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun readAttachmentBytes(uriString: String): ByteArray? {
        if (uriString.isBlank()) return null
        return runCatching {
            val parsed = Uri.parse(uriString)
            when (parsed.scheme?.lowercase()) {
                "file" -> parsed.path?.let { path ->
                    File(path).takeIf { it.exists() }?.readBytes()
                }
                "content" -> appContext?.contentResolver
                    ?.openInputStream(parsed)
                    ?.use { it.readBytes() }
                null, "" -> File(uriString).takeIf { it.exists() }?.readBytes()
                else -> null
            }
        }.onFailure { error ->
            android.util.Log.w("ChatApiClient", "Failed to read attachment bytes from $uriString", error)
        }.getOrNull()
    }

    private fun buildCodexResponsesPayload(
        model: String,
        messages: List<Message>,
        systemPrompt: String?,
        reasoningEffort: ReasoningEffort
    ): JsonObject = buildJsonObject {
        put("model", stripProviderPrefix(model))
        put("stream", true)
        put("store", false)
        put("instructions", systemPrompt.orEmpty())
        put("text", buildJsonObject { put("verbosity", "low") })
        if (reasoningEffort != ReasoningEffort.NONE) {
            put("reasoning", buildJsonObject {
                put("effort", reasoningEffort.apiValue)
                put("summary", "auto")
            })
        }
        put("include", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("reasoning.encrypted_content")) })
        put("tool_choice", "auto")
        put("parallel_tool_calls", true)
        put("input", buildJsonArray {
            messages.filter { it.role != MessageRole.SYSTEM }.forEach { message ->
                val role = when (message.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.SYSTEM -> "user"
                }
                val textType = if (role == "assistant") "output_text" else "input_text"
                add(buildJsonObject {
                    put("type", "message")
                    put("role", role)
                    put("content", buildJsonArray {
                        if (message.content.isNotBlank()) {
                            add(buildJsonObject {
                                put("type", textType)
                                put("text", message.content)
                            })
                        }
                        if (role == "user") {
                            message.attachments.forEach { attachment ->
                                attachment.resolveBase64Data()?.takeIf { it.isNotBlank() }?.let { base64 ->
                                    add(buildJsonObject {
                                        put("type", "input_image")
                                        put("image_url", "data:${attachment.mimeType};base64,$base64")
                                    })
                                }
                            }
                        }
                    })
                })
            }
        })
    }

    private fun buildAntigravityPayload(
        model: String,
        messages: List<Message>,
        systemPrompt: String?,
        credential: NativeAuthCredential,
        reasoningEffort: ReasoningEffort,
        temperature: Double
    ): JsonObject {
        val geminiRequest = buildJsonObject {
            if (!systemPrompt.isNullOrBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", systemPrompt) })
                    })
                })
            }
            put("contents", buildJsonArray {
                messages.filter { it.role != MessageRole.SYSTEM }.forEach { message ->
                    add(buildJsonObject {
                        put("role", if (message.role == MessageRole.ASSISTANT) "model" else "user")
                        put("parts", buildJsonArray {
                            if (message.content.isNotBlank()) {
                                add(buildJsonObject { put("text", message.content) })
                            }
                            if (message.role == MessageRole.USER) {
                                message.attachments.forEach { attachment ->
                                    attachment.resolveBase64Data()?.takeIf { it.isNotBlank() }?.let { base64 ->
                                        add(buildJsonObject {
                                            put("inlineData", buildJsonObject {
                                                put("mimeType", attachment.mimeType)
                                                put("data", base64)
                                            })
                                        })
                                    }
                                }
                            }
                        })
                    })
                }
            })
            put("generationConfig", buildJsonObject {
                put("temperature", temperature)
                put("thinkingConfig", buildJsonObject {
                    when (reasoningEffort) {
                        ReasoningEffort.NONE -> put("thinkingBudget", 0)
                        ReasoningEffort.LOW -> put("thinkingBudget", 1024)
                        ReasoningEffort.MEDIUM -> put("thinkingBudget", 8192)
                        ReasoningEffort.HIGH -> put("thinkingBudget", 24576)
                        ReasoningEffort.XHIGH -> put("thinkingBudget", 32768)
                        ReasoningEffort.MAX -> put("thinkingBudget", 32768)
                    }
                })
            })
        }

        return buildJsonObject {
            put("project", credential.projectId?.takeIf { it.isNotBlank() } ?: ANTIGRAVITY_FALLBACK_PROJECT_ID)
            put("requestType", "agent")
            put("userAgent", "antigravity")
            put("requestId", UUID.randomUUID().toString())
            put("model", normalizeAntigravityModel(model, reasoningEffort))
            put("request", geminiRequest)
        }
    }

    private fun processCodexResponsesStream(
        reader: BufferedReader,
        cancelled: AtomicBoolean,
        onEvent: (StreamingEvent) -> Unit
    ) {
        var currentEvent: String? = null
        // Reasoning reconciliation state. Some Codex/GPT-5.x streams only expose
        // the full raw thinking on the terminal reasoning item instead of
        // streaming it as deltas — without tracking what was already emitted we
        // would show only the headline-style summaries.
        val state = CodexReasoningState()
        reader.lineSequence().forEach { rawLine ->
            if (cancelled.get()) return
            val line = rawLine.trim()
            when {
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> {
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") {
                        onEvent(StreamingEvent.Done())
                        return
                    }
                    parseCodexData(data, currentEvent, state)?.let(onEvent)
                }
            }
        }
        if (!cancelled.get()) onEvent(StreamingEvent.Done())
    }

    /** Accumulators for reasoning text already emitted to the UI. */
    private class CodexReasoningState {
        var rawText = ""
        val emittedSummaryParts = mutableListOf<String>()
        val pendingSummaryFragments = mutableMapOf<String, String>()
    }

    private fun parseCodexData(
        data: String,
        eventName: String?,
        state: CodexReasoningState
    ): StreamingEvent? {
        return runCatching {
            val obj = json.parseToJsonElement(data).jsonObject
            val type = obj.string("type") ?: eventName
            when (type) {
                "response.output_text.delta" -> obj.string("delta")?.takeIf { it.isNotEmpty() }
                    ?.let { StreamingEvent.Content(content = it) }
                "response.content_part.delta" -> obj["part"]?.jsonObject
                    ?.takeIf { it.string("type") == "output_text" }
                    ?.string("text")?.takeIf { it.isNotEmpty() }
                    ?.let { StreamingEvent.Content(content = it) }
                // Summary parts are buffered until their done event so section
                // boundaries survive and empty sentinel parts are dropped.
                "response.reasoning_summary_text.delta" -> {
                    val key = reasoningPartKey(obj)
                    val delta = obj.string("delta").orEmpty()
                    if (delta.isNotEmpty() || key != null) {
                        if (key != null) {
                            state.pendingSummaryFragments[key] =
                                (state.pendingSummaryFragments[key].orEmpty()) + delta
                        } else {
                            state.pendingSummaryFragments[""] =
                                (state.pendingSummaryFragments[""].orEmpty()) + delta
                        }
                    }
                    null
                }
                "response.reasoning_summary_text.done" -> {
                    val key = reasoningPartKey(obj) ?: ""
                    val buffered = state.pendingSummaryFragments.remove(key).orEmpty()
                    val finalText = mergePrefixFragment(buffered, obj.string("text") ?: buffered)
                    emitCodexSummaryPart(state, finalText)
                }
                "response.reasoning_text.delta" -> obj.string("delta")?.takeIf { it.isNotEmpty() }
                    ?.let {
                        state.rawText += it
                        StreamingEvent.Content(content = "", thinking = it)
                    }
                "response.output_item.done" -> reconcileCodexReasoningItem(
                    obj["item"]?.jsonObject, state
                )
                "response.completed" -> {
                    val reconciled = obj["response"]?.jsonObject?.get("output")?.jsonArray
                        .orEmpty()
                        .mapNotNull { element ->
                            runCatching { element.jsonObject }.getOrNull()
                                ?.takeIf { it.string("type") == "reasoning" }
                        }
                        .mapNotNull { item ->
                            (reconcileCodexReasoningItem(item, state) as? StreamingEvent.Content)
                                ?.thinking
                        }
                        .joinToString("")
                    if (reconciled.isNotEmpty()) {
                        StreamingEvent.Content(content = "", thinking = reconciled)
                    } else {
                        null
                    }
                }
                "error" -> StreamingEvent.Error(obj.string("message") ?: data)
                else -> null
            }
        }.getOrNull()
    }

    private fun reasoningPartKey(obj: JsonObject): String? {
        val outputIndex = obj["output_index"]?.jsonPrimitive?.contentOrNull
        val summaryIndex = obj["summary_index"]?.jsonPrimitive?.contentOrNull
        if (outputIndex == null && summaryIndex == null) return null
        return "$outputIndex:$summaryIndex"
    }

    /** Emits one completed summary part, dropping empty placeholder parts. */
    private fun emitCodexSummaryPart(state: CodexReasoningState, partText: String): StreamingEvent? {
        val rendered = renderSummaryPart(partText) ?: return null
        state.emittedSummaryParts.add(rendered)
        val separator = if (state.emittedSummaryParts.size > 1) "\n\n" else ""
        return StreamingEvent.Content(content = "", thinking = separator + rendered)
    }

    /** Strips whitespace and empty `<!-- -->` sentinels from a summary part. */
    private fun renderSummaryPart(partText: String): String? {
        val trimmed = partText.trim()
        if (trimmed.isEmpty() || EMPTY_SUMMARY_PART_REGEX.matches(trimmed)) return null
        return trimmed
    }

    /**
     * Emits any reasoning text present in a completed reasoning item that the
     * delta events did not already stream. Prefers raw `content` parts over
     * headline-style `summary` parts so the full thinking is preserved.
     */
    private fun reconcileCodexReasoningItem(
        item: JsonObject?,
        state: CodexReasoningState
    ): StreamingEvent? {
        if (item?.string("type") != "reasoning") return null

        val contentParts = item["content"]?.jsonArray?.mapNotNull { partElement ->
            runCatching { partElement.jsonObject }.getOrNull()?.string("text")
        }.orEmpty().filter { it.isNotBlank() }
        if (contentParts.isNotEmpty()) {
            val fullText = contentParts.joinToString("\n\n")
            val missing = missingSuffix(state.rawText, fullText) ?: return null
            // Separate raw thinking from any streamed summaries for readability.
            val needsSeparator = state.rawText.isEmpty() && state.emittedSummaryParts.isNotEmpty()
            state.rawText = if (missing == fullText) fullText else state.rawText + missing
            val delta = if (needsSeparator) "\n\n" + missing else missing
            return StreamingEvent.Content(content = "", thinking = delta)
        }

        val summaryParts = item["summary"]?.jsonArray?.mapNotNull { partElement ->
            runCatching { partElement.jsonObject }.getOrNull()?.string("text")
        }.orEmpty().filter { it.isNotBlank() }
        var emitted: String? = null
        for (part in summaryParts) {
            val rendered = renderSummaryPart(part) ?: continue
            if (state.emittedSummaryParts.any { it == rendered || it.startsWith(rendered) || rendered.startsWith(it) }) {
                continue
            }
            state.emittedSummaryParts.add(rendered)
            val separator = if (state.emittedSummaryParts.size > 1) "\n\n" else ""
            emitted = (emitted.orEmpty()) + separator + rendered
        }
        return emitted?.takeIf { it.isNotEmpty() }
            ?.let { StreamingEvent.Content(content = "", thinking = it) }
    }

    /** Returns [fragment] when it extends [existing], otherwise the merged text. */
    private fun mergePrefixFragment(existing: String, fragment: String): String {
        if (fragment.isEmpty()) return existing
        if (existing.isEmpty()) return fragment
        if (fragment == existing) return existing
        if (fragment.startsWith(existing)) return fragment
        if (existing.startsWith(fragment)) return existing
        return existing + fragment
    }

    /**
     * Returns the portion of [complete] that extends beyond [emitted] when one
     * is a prefix of the other; null when nothing new would be added. Falls back
     * to appending with a separator when the texts diverge so no thinking is lost.
     */
    private fun missingSuffix(emitted: String, complete: String): String? {
        if (complete.isEmpty()) return null
        if (emitted.isEmpty()) return complete
        if (complete == emitted) return null
        if (complete.startsWith(emitted)) return complete.substring(emitted.length)
        if (emitted.startsWith(complete)) return null
        return "\n\n" + complete
    }

    private fun processAntigravityStream(
        reader: BufferedReader,
        cancelled: AtomicBoolean,
        onEvent: (StreamingEvent) -> Unit
    ) {
        reader.lineSequence().forEach { rawLine ->
            if (cancelled.get()) return
            val line = rawLine.trim()
            if (!line.startsWith("data:")) return@forEach
            val data = line.removePrefix("data:").trim()
            if (data == "[DONE]") {
                onEvent(StreamingEvent.Done())
                return
            }
            parseAntigravityData(data)?.let(onEvent)
        }
        if (!cancelled.get()) onEvent(StreamingEvent.Done())
    }

    private fun parseAntigravityData(data: String): StreamingEvent? {
        return runCatching {
            val root = json.parseToJsonElement(data)
            val chunk = findObjectWithKey(root, "candidates") ?: root.jsonObject
            val candidates = chunk["candidates"]?.jsonArray ?: return@runCatching null
            val candidate = candidates.firstOrNull()?.jsonObject ?: return@runCatching null
            val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return@runCatching null
            val content = StringBuilder()
            val thinking = StringBuilder()
            parts.forEach { partElement ->
                val part = partElement.jsonObject
                val text = part.string("text").orEmpty()
                // Whitespace-only parts are real text (spaces, paragraph breaks); only skip empty.
                if (text.isEmpty()) return@forEach
                val isThought = part["thought"]?.jsonPrimitive?.contentOrNull == "true"
                if (isThought) thinking.append(text) else content.append(text)
            }
            if (content.isNotEmpty() || thinking.isNotEmpty()) {
                StreamingEvent.Content(
                    content = content.toString(),
                    thinking = thinking.toString().takeIf { it.isNotEmpty() }
                )
            } else {
                null
            }
        }.getOrNull()
    }

    private fun findObjectWithKey(element: JsonElement, key: String): JsonObject? {
        if (element is JsonObject) {
            if (element.containsKey(key)) return element
            element.values.forEach { nested -> findObjectWithKey(nested, key)?.let { return it } }
        } else if (element is JsonArray) {
            element.forEach { nested -> findObjectWithKey(nested, key)?.let { return it } }
        }
        return null
    }

    private fun stripProviderPrefix(model: String): String {
        return model.substringAfter('/', model).trim()
    }

    private fun isCopilotResponsesModel(model: String): Boolean {
        val clean = stripProviderPrefix(model).lowercase()
        if (clean.startsWith("o3") || clean.startsWith("o4")) return true
        val gptVersion = Regex("^gpt-(\\d+)").find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return gptVersion != null && gptVersion >= 5 && !clean.startsWith("gpt-5-mini")
    }

    private fun normalizeAntigravityModel(model: String, reasoningEffort: ReasoningEffort): String {
        val clean = stripProviderPrefix(model)
        return when (clean) {
            "gemini-3-pro-preview" -> if (reasoningEffort == ReasoningEffort.LOW) "gemini-3-pro-low" else "gemini-3-pro-high"
            "gemini-3.1-pro" -> if (reasoningEffort == ReasoningEffort.LOW) "gemini-3.1-pro-low" else "gemini-3.1-pro-high"
            "gemini-2.5-flash" -> if (reasoningEffort == ReasoningEffort.LOW) clean else "gemini-2.5-flash-thinking"
            "claude-opus-4.5" -> "claude-opus-4-5-thinking"
            "claude-opus-4.6" -> "claude-opus-4-6-thinking"
            "claude-sonnet-4.5" -> if (reasoningEffort == ReasoningEffort.LOW) "claude-sonnet-4-5" else "claude-sonnet-4-5-thinking"
            "claude-sonnet-4.6" -> if (reasoningEffort == ReasoningEffort.LOW) "claude-sonnet-4-6" else "claude-sonnet-4-6-thinking"
            else -> clean
        }
    }

    private fun JsonObject.string(key: String): String? {
        return this[key]?.jsonPrimitive?.contentOrNull
    }

    /**
     * Parses an error message from API response body.
     */
    private fun parseErrorMessage(errorBody: String, statusCode: Int): String {
        return try {
            // Try to parse as JSON error
            val errorResponse = json.decodeFromString<ErrorWrapper>(errorBody)

            // First, try to extract nested error from metadata.raw (OpenRouter style)
            val nestedMessage = errorResponse.error?.metadata?.raw?.let { rawJson ->
                try {
                    val nestedError = json.decodeFromString<ErrorWrapper>(rawJson)
                    nestedError.error?.message
                } catch (e: Exception) {
                    null
                }
            }

            // Use nested message if available, otherwise use top-level message
            nestedMessage
                ?: errorResponse.error?.message?.takeIf { it != "Provider returned error" }
                ?: errorResponse.error?.message
                ?: errorResponse.message
                ?: "HTTP $statusCode: $errorBody"
        } catch (e: Exception) {
            "HTTP $statusCode: $errorBody"
        }
    }

    /**
     * Extension function to convert MessageRole to API role string.
     */
    private fun MessageRole.toApiRole(): String = when (this) {
        MessageRole.USER -> "user"
        MessageRole.ASSISTANT -> "assistant"
        MessageRole.SYSTEM -> "system"
    }

    companion object {
        /** Owner key for generated-image requests, never cancelled by chat Stop. */
        const val IMAGE_GENERATION_OWNER = "image-generation"

        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        /**
         * Default timeout for streaming requests.
         */
        private const val STREAMING_TIMEOUT_SECONDS = 300L

        /**
         * Regex matching a version path segment like /v1, /v2, /v3, etc.
         */
        private val VERSION_SUFFIX_REGEX = Regex("/v\\d+$")

        /**
         * Builds the models endpoint URL, handling various base URL formats.
         * Respects existing version prefixes (v1, v2, …) instead of forcing /v1.
         *
         * Examples:
         * - "https://api.openai.com" -> "https://api.openai.com/v1/models"
         * - "https://api.openai.com/v1" -> "https://api.openai.com/v1/models"
         * - "https://openrouter.ai/api/v1" -> "https://openrouter.ai/api/v1/models"
         * - "https://api.example.com/v2" -> "https://api.example.com/v2/models"
         */
        fun buildModelsUrl(baseUrl: String): String {
            val trimmed = baseUrl.trimEnd('/')
            return if (VERSION_SUFFIX_REGEX.containsMatchIn(trimmed)) {
                "$trimmed/models"
            } else {
                "$trimmed/v1/models"
            }
        }

        /**
         * Returns a list of models endpoint URLs to try, with fallbacks.
         * If the base URL has a non-v1 version (e.g. /v2), the primary URL
         * uses that version and /v1/models is added as a fallback, since many
         * servers only serve the models list on /v1.
         */
        fun buildModelsUrlsWithFallback(baseUrl: String): List<String> {
            val trimmed = baseUrl.trimEnd('/')
            val match = VERSION_SUFFIX_REGEX.find(trimmed)
            val primary = buildModelsUrl(trimmed)
            return if (match != null && match.value != "/v1") {
                val fallback = "${normalizeBaseUrl(trimmed)}/v1/models"
                listOf(primary, fallback)
            } else {
                listOf(primary)
            }
        }

        /**
         * Normalizes a base URL for chat completions endpoint.
         * Removes any version suffix (/v1, /v2, …) so the caller can append
         * the correct versioned path via [buildChatCompletionsUrl].
         *
         * Examples:
         * - "https://api.openai.com/v1" -> "https://api.openai.com"
         * - "https://openrouter.ai/api/v1" -> "https://openrouter.ai/api"
         * - "https://api.example.com/v2" -> "https://api.example.com"
         * - "https://api.example.com" -> "https://api.example.com"
         */
        fun normalizeBaseUrl(url: String): String {
            return url.trimEnd('/')
                .replace(VERSION_SUFFIX_REGEX, "")
                .trimEnd('/')
        }

        /**
         * Builds the full chat/completions URL, respecting the version in the
         * original base URL. Falls back to /v1 when no version is present.
         *
         * Examples:
         * - "https://api.openai.com"        -> "https://api.openai.com/v1/chat/completions"
         * - "https://api.openai.com/v1"     -> "https://api.openai.com/v1/chat/completions"
         * - "https://api.example.com/v2"    -> "https://api.example.com/v2/chat/completions"
         */
        fun buildChatCompletionsUrl(baseUrl: String, forcedVersion: String? = null): String {
            val trimmed = baseUrl.trimEnd('/')
            val match = VERSION_SUFFIX_REGEX.find(trimmed)
            val version = forcedVersion ?: match?.value?.removePrefix("/") ?: "v1"
            return "${normalizeBaseUrl(trimmed)}/$version/chat/completions"
        }

        /**
         * Builds the full image generation URL, respecting any version suffix.
         *
         * Examples:
         * - "https://api.openai.com"    -> "https://api.openai.com/v1/images/generations"
         * - "https://api.example.com/v1" -> "https://api.example.com/v1/images/generations"
         */
        fun buildImagesGenerationsUrl(baseUrl: String): String {
            val trimmed = baseUrl.trimEnd('/')
            val match = VERSION_SUFFIX_REGEX.find(trimmed)
            val version = match?.value?.removePrefix("/") ?: "v1"
            return "${normalizeBaseUrl(trimmed)}/$version/images/generations"
        }

        /**
         * Builds image-generation URLs with a v1 fallback for providers where
         * chat uses /v2 but image generation remains exposed under /v1.
         */
        fun buildImagesGenerationsUrlsWithFallback(baseUrl: String): List<String> {
            val trimmed = baseUrl.trimEnd('/')
            val match = VERSION_SUFFIX_REGEX.find(trimmed)
            val primary = buildImagesGenerationsUrl(trimmed)
            return if (match != null && match.value != "/v1") {
                val fallback = "${normalizeBaseUrl(trimmed)}/v1/images/generations"
                listOf(primary, fallback).distinct()
            } else {
                listOf(primary)
            }
        }

        private const val COPILOT_USER_AGENT = "opencode/1.1.36"
        private const val CODEX_USER_AGENT = "pi (android)"
        private const val CODEX_IMAGE_HOST_MODEL = "gpt-5.4"
        private const val CODEX_IMAGE_INSTRUCTIONS =
            "You are an assistant that must fulfill image generation requests by using the image_generation tool when provided."
        private val CODEX_IMAGE_QUALITIES = setOf("low", "medium", "high")
        private val CODEX_IMAGE_SIZES = setOf("1024x1024", "1024x1536", "1536x1024")
        private val CODEX_IMAGE_OUTPUT_FORMATS = setOf("png", "jpeg", "webp")
        private const val ANTIGRAVITY_USER_AGENT = "antigravity/1.23.2 darwin/arm64"
        private const val ANTIGRAVITY_FALLBACK_PROJECT_ID = "rising-fact-p41fc"

        /** Matches Codex summary parts that only contain an empty-part sentinel. */
        private val EMPTY_SUMMARY_PART_REGEX = Regex("\\s*(?:\\*\\*[^*\\r\\n]+\\*\\*\\s*)?<!--\\s*-->\\s*")

        /**
         * Creates a default OkHttpClient configured for streaming.
         */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(STREAMING_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

/**
 * Internal wrapper for parsing error responses.
 */
@kotlinx.serialization.Serializable
private data class ErrorWrapper(
    val error: ErrorDetail? = null,
    val message: String? = null
)

@kotlinx.serialization.Serializable
private data class ErrorDetail(
    val message: String? = null,
    val type: String? = null,
    val code: kotlinx.serialization.json.JsonElement? = null,
    val metadata: ErrorMetadata? = null
)

@kotlinx.serialization.Serializable
private data class ErrorMetadata(
    val raw: String? = null,
    @kotlinx.serialization.SerialName("provider_name")
    val providerName: String? = null
)

private fun String.toMimeType(): String = when (lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    else -> "image/png"
}

/**
 * Parsed image data returned by an OpenAI-compatible image endpoint.
 */
data class GeneratedImageData(
    val base64Data: String,
    val mimeType: String,
    val model: String
)

private data class CodexImageOptions(
    val requestedModel: String,
    val toolModel: String,
    val quality: String,
    val size: String,
    val outputFormat: String
)
