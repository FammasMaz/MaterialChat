package com.materialchat.domain.model

/**
 * A compact view of one past conversation for "Reference chat history": its title, when it was
 * last active, and the user's own messages (assistant replies are deliberately omitted, as in
 * ChatGPT's recent-conversation block).
 */
data class ChatDigest(
    val conversationId: String,
    val title: String,
    val updatedAt: Long,
    val userMessages: List<String>
)
