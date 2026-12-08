package com.materialchat.domain.model

/** One message from a past chat that matched a search, with a short excerpt around the match. */
data class PastChatExcerpt(
    val conversationId: String,
    val title: String,
    val providerId: String?,
    val role: MessageRole,
    val createdAt: Long,
    val excerpt: String
)
