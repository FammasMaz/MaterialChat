package com.materialchat.domain.model

/**
 * Two models answering the same question in a chat, shown where one reply would be.
 *
 * Until the vote it says nothing about who wrote what or how long it took: that would decide the
 * vote. The names come with [ChatVsResult].
 */
data class ChatVs(
    /** The id the kept answer will have as a message of the chat. */
    val replyId: String,
    val phase: ChatVsPhase,
    val askedAt: Long,
    /** Answer A and answer B, once both are complete. */
    val answers: List<String> = emptyList(),
    /** Why neither model answered, when that is known. */
    val error: StreamingState.Error? = null
)

enum class ChatVsPhase {
    /** At least one answer is still being written. */
    WAITING,

    /** Both answers are shown and wait for the vote. */
    READY,

    /** The user pressed Stop. */
    STOPPED,

    /** Neither model answered. */
    FAILED,

    /** The app was closed while the answers were being written. */
    INTERRUPTED
}

/** How a vs ended, shown below the answer that stayed. */
data class ChatVsResult(
    val replyId: String,
    val outcome: ChatVsOutcome,
    /** The models behind answer A and answer B. */
    val models: List<String>,
    /** The side that stayed in the chat: 0 for A, 1 for B. */
    val keptSlot: Int
)

enum class ChatVsOutcome { WON, TIE, NOT_VOTED, ONE_FAILED }

/** What a chat shows of its vs: the open one, or how the last one ended. */
data class ChatVsState(
    val open: ChatVs? = null,
    val result: ChatVsResult? = null,
    /** The answer the vs takes the place of. It stays stored until another one is kept. */
    val hiddenMessageId: String? = null
)
