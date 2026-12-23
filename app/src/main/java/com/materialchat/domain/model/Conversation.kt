package com.materialchat.domain.model

import java.util.UUID

/**
 * Represents a conversation with an AI assistant.
 *
 * @property id Unique identifier for the conversation
 * @property title Display title for the conversation
 * @property icon Optional emoji icon for the conversation (AI-generated)
 * @property providerId The ID of the provider used for this conversation
 * @property modelName The name of the AI model being used
 * @property summary One line about the chat for the chat list: the model's, or the first question until there is one
 * @property hasUnread Whether an answer arrived while the chat was not on screen
 * @property parentId Optional parent conversation ID (null = root, non-null = branch)
 * @property createdAt Timestamp when the conversation was created (epoch milliseconds)
 * @property updatedAt Timestamp when the conversation was last updated (epoch milliseconds)
 */
data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val icon: String? = null,
    val providerId: String,
    val modelName: String,
    val isEphemeral: Boolean = false,
    val isArchived: Boolean = false,
    val archiveTime: Long? = null,
    val parentId: String? = null,
    val branchSourceMessageId: String? = null,
    val personaId: String? = null,
    /** Started with "New chat without memory": saved memories and past chats are never used. */
    val memoryDisabled: Boolean = false,
    /** Kept at the top of the home list. */
    val isPinned: Boolean = false,
    val summary: String? = null,
    val hasUnread: Boolean = false,
    val titleGeneratedByProviderId: String? = null,
    val titleGeneratedByModel: String? = null,
    val titleGeneratedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    /**
     * Whether this conversation is a branch (has a parent).
     */
    val isBranch: Boolean get() = parentId != null

    /** Whether nobody, person or model, has named this conversation yet. */
    val isUntitled: Boolean get() = title == generateDefaultTitle() || title == generateDefaultBranchTitle()

    companion object {
        /**
         * Generates a default title for a new conversation.
         */
        fun generateDefaultTitle(): String = "New Chat"

        /**
         * Generates a default title for a new branch conversation.
         */
        fun generateDefaultBranchTitle(): String = "New Branch"
    }
}
