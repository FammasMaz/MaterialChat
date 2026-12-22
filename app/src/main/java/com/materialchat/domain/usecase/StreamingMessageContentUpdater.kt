package com.materialchat.domain.usecase

import com.materialchat.domain.repository.ConversationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val STREAMING_DB_UPDATE_INTERVAL_MS = 64L
private const val LONG_REPLY_CHARS = 4_000
private const val VERY_LONG_REPLY_CHARS = 12_000

/**
 * Coalesces high-frequency provider token events before writing them to Room.
 *
 * Room invalidates the observed message list on every update, which causes the
 * chat screen to recompose. Persisting at roughly display-frame cadence keeps
 * streaming responsive without turning every token into a full UI/database pass.
 *
 * Text that arrives between two saves is saved when the interval ends, even if the
 * provider goes quiet: otherwise a pause left the reply cut off mid-word on screen.
 */
internal class StreamingMessageContentUpdater(
    private val conversationRepository: ConversationRepository,
    private val messageId: String,
    private val minIntervalMs: Long = STREAMING_DB_UPDATE_INTERVAL_MS
) {
    /** Guards everything below: the delayed save runs beside the stream. */
    private val mutex = Mutex()
    private var latestContent = ""
    private var latestThinking: String? = null
    private var hasPending = false
    private var lastPersistedAtMs = 0L
    private var delayedSave: Job? = null

    suspend fun onStreaming(content: String, thinkingContent: String?): Boolean {
        val streamScope = CoroutineScope(currentCoroutineContext())
        return mutex.withLock {
            latestContent = content
            latestThinking = thinkingContent
            hasPending = true

            // Each save rewrites and re-indexes the whole reply, so a long one is saved less often.
            // The screen reveals text at its own steady pace and does not show the difference.
            val interval = when {
                content.length > VERY_LONG_REPLY_CHARS -> minIntervalMs * 3
                content.length > LONG_REPLY_CHARS -> minIntervalMs * 2
                else -> minIntervalMs
            }
            val waitMs = lastPersistedAtMs + interval - System.currentTimeMillis()
            if (lastPersistedAtMs == 0L || waitMs <= 0L) {
                save()
                true
            } else {
                if (delayedSave == null) {
                    delayedSave = streamScope.launch {
                        delay(waitMs)
                        mutex.withLock {
                            delayedSave = null
                            // A failure keeps the text pending; the next save reports it.
                            runCatching { save() }
                        }
                    }
                }
                false
            }
        }
    }

    suspend fun flush() = mutex.withLock { save() }

    suspend fun persistFinal(content: String, thinkingContent: String?) = mutex.withLock {
        latestContent = content
        latestThinking = thinkingContent
        hasPending = true
        save()
    }

    suspend fun persistPartial(content: String) = mutex.withLock {
        latestContent = content
        hasPending = true
        save()
    }

    /** Call with [mutex] held. */
    private suspend fun save() {
        delayedSave?.cancel()
        delayedSave = null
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
        lastPersistedAtMs = System.currentTimeMillis()
        hasPending = false
    }
}
