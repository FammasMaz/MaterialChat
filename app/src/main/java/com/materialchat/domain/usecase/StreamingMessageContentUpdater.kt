package com.materialchat.domain.usecase

import com.materialchat.domain.repository.ConversationRepository

private const val STREAMING_DB_UPDATE_INTERVAL_MS = 64L
private const val LONG_REPLY_CHARS = 4_000
private const val VERY_LONG_REPLY_CHARS = 12_000

/**
 * Coalesces high-frequency provider token events before writing them to Room.
 *
 * Room invalidates the observed message list on every update, which causes the
 * chat screen to recompose. Persisting at roughly display-frame cadence keeps
 * streaming responsive without turning every token into a full UI/database pass.
 */
internal class StreamingMessageContentUpdater(
    private val conversationRepository: ConversationRepository,
    private val messageId: String,
    private val minIntervalMs: Long = STREAMING_DB_UPDATE_INTERVAL_MS
) {
    private var latestContent = ""
    private var latestThinking: String? = null
    private var hasPending = false
    private var lastPersistedAtMs = 0L

    suspend fun onStreaming(content: String, thinkingContent: String?): Boolean {
        latestContent = content
        latestThinking = thinkingContent
        hasPending = true

        val now = System.currentTimeMillis()
        // Each save rewrites and re-indexes the whole reply, so a long one is saved less often.
        // The screen reveals text at its own steady pace and does not show the difference.
        val interval = when {
            content.length > VERY_LONG_REPLY_CHARS -> minIntervalMs * 3
            content.length > LONG_REPLY_CHARS -> minIntervalMs * 2
            else -> minIntervalMs
        }
        if (lastPersistedAtMs == 0L || now - lastPersistedAtMs >= interval) {
            flush(now)
            return true
        }
        return false
    }

    suspend fun flush(now: Long = System.currentTimeMillis()) {
        if (!hasPending) return
        if (latestThinking != null) {
            conversationRepository.updateMessageContentWithThinking(
                messageId,
                latestContent,
                latestThinking
            )
        } else {
            conversationRepository.updateMessageContent(messageId, latestContent)
        }
        lastPersistedAtMs = now
        hasPending = false
    }

    suspend fun persistFinal(content: String, thinkingContent: String?) {
        latestContent = content
        latestThinking = thinkingContent
        hasPending = true
        flush()
    }

    suspend fun persistPartial(content: String) {
        latestContent = content
        hasPending = true
        flush()
    }
}
