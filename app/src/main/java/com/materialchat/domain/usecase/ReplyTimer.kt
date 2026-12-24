package com.materialchat.domain.usecase

import com.materialchat.domain.model.StreamingState
import com.materialchat.ui.screens.chat.ContextWindowEstimator

/**
 * Times one reply as the provider sends it. It must see the states before the app hides any of the
 * text (the chat's name, cited chats, a list of sources): writing that text took time too, and
 * counting the time but not the tokens made short replies look slow.
 *
 * The first token is the first one of any kind, and thinking counts on both sides: its tokens are
 * in [tokenCount] and its time lies after [firstTokenMs]. The count is an estimate from the text.
 */
internal class ReplyTimer(private val now: () -> Long = System::currentTimeMillis) {
    val startedAtMs: Long = now()

    var firstTokenAtMs: Long? = null
        private set

    /** Null until the reply is complete. A stopped or failed reply never gets one. */
    var totalMs: Long? = null
        private set

    var tokenCount: Int? = null
        private set

    val firstTokenMs: Long? get() = firstTokenAtMs?.let { it - startedAtMs }

    fun onState(state: StreamingState) {
        when (state) {
            is StreamingState.Streaming ->
                if (firstTokenAtMs == null && (state.content.isNotEmpty() || !state.thinkingContent.isNullOrEmpty())) {
                    firstTokenAtMs = now()
                }
            // Some providers end twice; the first end is the real one.
            is StreamingState.Completed -> if (totalMs == null) {
                totalMs = now() - startedAtMs
                tokenCount = (
                    ContextWindowEstimator.estimateTokens(state.finalContent) +
                        ContextWindowEstimator.estimateTokens(state.finalThinkingContent.orEmpty())
                    ).takeIf { it > 0 }
            }
            else -> Unit
        }
    }
}
