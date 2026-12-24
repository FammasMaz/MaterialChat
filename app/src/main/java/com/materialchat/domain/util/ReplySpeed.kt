package com.materialchat.domain.util

import com.materialchat.domain.model.Message

/**
 * How fast a model answered: the wait for its first token, and how fast it wrote from there.
 *
 * @property tokensPerSecond Null when the reply is too short to measure
 */
data class ReplySpeed(
    val firstTokenMs: Long,
    val tokensPerSecond: Double?
) {
    companion object {
        /**
         * The first piece to arrive already holds a few tokens that took no measured time, and the
         * token count is an estimate. Below about 50 tokens those two decide the result.
         */
        const val MIN_TOKENS = 50

        /** Written in less time than this, or faster than any model writes: it came in one piece. */
        const val MIN_WRITING_MS = 100L
        const val MAX_TOKENS_PER_SECOND = 3_000.0

        private const val SAME_MOMENT_MS = 20L

        /**
         * The speed of one reply, or null when its numbers cannot say one: a stopped or failed
         * reply (no total), an old one (nothing measured), or one that arrived in one piece, where
         * the wait for the first token is really the time for the whole answer.
         *
         * Tokens are divided by the time from the first token to the end. Thinking is on both
         * sides: its tokens are counted, and the first token may be a thinking token. Version
         * 2.25.0 started that clock only after the thinking, which [thinkingMs] gives away.
         */
        fun of(firstTokenMs: Long?, totalMs: Long?, tokens: Int?, thinkingMs: Long? = null): ReplySpeed? {
            if (firstTokenMs == null || totalMs == null || tokens == null) return null
            if (firstTokenMs < 0 || tokens <= 0) return null
            if (thinkingMs != null && firstTokenMs >= thinkingMs - SAME_MOMENT_MS) return null
            val writingMs = totalMs - firstTokenMs
            if (writingMs < MIN_WRITING_MS) return null
            val perSecond = tokens * 1000.0 / writingMs
            if (perSecond > MAX_TOKENS_PER_SECOND) return null
            return ReplySpeed(firstTokenMs, perSecond.takeIf { tokens >= MIN_TOKENS })
        }
    }
}

/** The speed of this reply. A Fusion answer and a generated picture say nothing about one model. */
fun Message.replySpeed(): ReplySpeed? =
    if (fusionMetadata != null || attachments.isNotEmpty()) null
    else ReplySpeed.of(firstTokenLatencyMs, totalDurationMs, generatedTokenCount, thinkingDurationMs)

/** The value that [fraction] of the list lies below, between neighbours where it falls between two. */
fun List<Double>.percentile(fraction: Double): Double? {
    if (isEmpty()) return null
    val sorted = sorted()
    val position = fraction.coerceIn(0.0, 1.0) * (sorted.size - 1)
    val below = position.toInt()
    val above = minOf(below + 1, sorted.lastIndex)
    return sorted[below] + (sorted[above] - sorted[below]) * (position - below)
}

/** What is typical: one very slow or very fast reply does not move it, as it would an average. */
fun List<Double>.median(): Double? = percentile(0.5)
