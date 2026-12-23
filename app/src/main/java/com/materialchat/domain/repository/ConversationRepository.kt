package com.materialchat.domain.repository

import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.GeneratedImage
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.SearchQuery
import com.materialchat.domain.model.SearchResult
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for conversation and message persistence operations.
 */
interface ConversationRepository {

    // ========== Conversation Operations ==========

    /**
     * Observes all conversations sorted by most recently updated.
     *
     * @return A Flow emitting the list of conversations whenever it changes
     */
    fun observeConversations(): Flow<List<Conversation>>

    /**
     * Gets a single conversation by its ID.
     *
     * @param conversationId The ID of the conversation to retrieve
     * @return The conversation, or null if not found
     */
    suspend fun getConversation(conversationId: String): Conversation?

    /**
     * Observes a single conversation by its ID.
     * Emits updates whenever the conversation changes (e.g., title update).
     *
     * @param conversationId The ID of the conversation to observe
     * @return A Flow emitting the conversation whenever it changes, or null if not found
     */
    fun observeConversation(conversationId: String): Flow<Conversation?>

    /**
     * Creates a new conversation.
     *
     * @param conversation The conversation to create
     * @return The ID of the created conversation
     */
    suspend fun createConversation(conversation: Conversation): String

    /**
     * Updates an existing conversation.
     *
     * @param conversation The conversation with updated fields
     */
    suspend fun updateConversation(conversation: Conversation)

    /**
     * Deletes a conversation and all its messages.
     *
     * @param conversationId The ID of the conversation to delete
     */
    suspend fun deleteConversation(conversationId: String)

    /**
     * Deletes all ephemeral conversations.
     */
    suspend fun deleteEphemeralConversations()

    /**
     * Observes archived conversations sorted by archive time.
     */
    fun observeArchivedConversations(): Flow<List<Conversation>>

    /**
     * Archives the conversation thread containing [conversationId].
     *
     * @param archiveTime When it was archived, to undo a restore; null for now
     */
    suspend fun archiveConversation(conversationId: String, archiveTime: Long? = null)

    /**
     * Restores an archived conversation thread containing [conversationId].
     */
    suspend fun unarchiveConversation(conversationId: String)

    /**
     * Pins [conversationId] to the top of the home list, or unpins it.
     */
    suspend fun setConversationPinned(conversationId: String, pinned: Boolean)

    /**
     * Gives a conversation the title the user typed, and forgets which model named it before.
     *
     * @param conversationId The ID of the conversation
     * @param title The new title
     */
    suspend fun updateConversationTitle(conversationId: String, title: String)

    /**
     * Updates the title and icon of a conversation.
     *
     * @param conversationId The ID of the conversation
     * @param title The new title
     * @param icon The new icon (emoji)
     */
    suspend fun updateConversationTitleAndIcon(conversationId: String, title: String, icon: String?)

    /**
     * Gives a chat its automatic title, but only while it still has the default one: a name the
     * user typed in the meantime always wins.
     *
     * @return True when the title was set
     */
    suspend fun nameUntitledConversation(conversationId: String, title: String, icon: String? = null): Boolean

    /**
     * Records the provider/model that generated the current title.
     */
    suspend fun updateConversationTitleGenerationMetadata(
        conversationId: String,
        providerId: String?,
        modelName: String?,
        generatedAt: Long?
    )

    /**
     * Updates the model used in a conversation.
     *
     * @param conversationId The ID of the conversation
     * @param modelName The new model name
     */
    suspend fun updateConversationModel(conversationId: String, modelName: String)

    /**
     * Updates both provider and model used in a conversation.
     */
    suspend fun updateConversationProviderAndModel(conversationId: String, providerId: String, modelName: String)

    // ========== Message Operations ==========

    /**
     * Observes all messages in a conversation sorted by creation time.
     *
     * @param conversationId The ID of the conversation
     * @return A Flow emitting the list of messages whenever it changes
     */
    fun observeMessages(conversationId: String): Flow<List<Message>>

    /**
     * Gets all messages in a conversation.
     *
     * @param conversationId The ID of the conversation
     * @return The list of messages
     */
    suspend fun getMessages(conversationId: String): List<Message>

    /** How many messages a conversation has, without loading them. */
    suspend fun getMessageCount(conversationId: String): Int

    /**
     * Observes conversation IDs that currently contain streaming messages.
     * Used by the home screen to surface in-progress chats.
     */
    fun observeStreamingConversationIds(): Flow<Set<String>>

    /**
     * Observes generated images saved from assistant image-generation messages.
     */
    fun observeGeneratedImages(): Flow<List<GeneratedImage>>

    /**
     * Adds a new message to a conversation.
     *
     * @param message The message to add
     * @return The ID of the created message
     */
    suspend fun addMessage(message: Message): String

    /**
     * Updates an existing message.
     *
     * @param message The message with updated fields
     */
    suspend fun updateMessage(message: Message)

    /**
     * Updates the content of a message (used during streaming).
     *
     * @param messageId The ID of the message
     * @param content The new content
     */
    suspend fun updateMessageContent(messageId: String, content: String)

    /**
     * Updates both content and thinking content of a message (used during streaming).
     *
     * @param messageId The ID of the message
     * @param content The new content
     * @param thinkingContent The new thinking content (can be null)
     */
    suspend fun updateMessageContentWithThinking(messageId: String, content: String, thinkingContent: String?)

    /**
     * Sets the streaming state of a message.
     *
     * @param messageId The ID of the message
     * @param isStreaming Whether the message is currently streaming
     */
    suspend fun setMessageStreaming(messageId: String, isStreaming: Boolean)

    /**
     * Clears every streaming flag left behind by an interrupted process.
     *
     * Only safe at process start, before any stream can be running.
     */
    suspend fun clearInterruptedStreamingFlags()

    /**
     * Updates the thinking and total duration for a message.
     *
     * @param messageId The ID of the message
     * @param thinkingDurationMs The thinking duration in milliseconds
     * @param totalDurationMs The total response duration in milliseconds
     */
    suspend fun updateMessageDurations(messageId: String, thinkingDurationMs: Long?, totalDurationMs: Long?)

    /**
     * Persists streaming generation metrics for an assistant message.
     */
    suspend fun updateGenerationMetrics(messageId: String, firstTokenLatencyMs: Long?, generatedTokenCount: Int?)

    /**
     * Deletes a message.
     *
     * @param messageId The ID of the message to delete
     */
    suspend fun deleteMessage(messageId: String)

    /**
     * Deletes the last message in a conversation (used for regeneration).
     *
     * @param conversationId The ID of the conversation
     */
    suspend fun deleteLastMessage(conversationId: String)

    // ========== Export Operations ==========

    /**
     * Exports a conversation to JSON format.
     *
     * @param conversationId The ID of the conversation to export
     * @return The JSON string representation of the conversation
     */
    suspend fun exportToJson(conversationId: String): String

    /**
     * Exports a conversation to Markdown format.
     *
     * @param conversationId The ID of the conversation to export
     * @return The Markdown string representation of the conversation
     */
    suspend fun exportToMarkdown(conversationId: String): String

    // ========== Search Operations ==========

    /**
     * Searches conversations by title and/or message content.
     *
     * Results are organized title-first: conversations are the primary results,
     * with matching messages shown as context under each conversation.
     * System messages are excluded from search results.
     *
     * @param query The search query parameters
     * @return List of search results ordered by relevance (title matches first)
     */
    suspend fun searchConversations(query: SearchQuery): List<SearchResult>

    // ========== Branch Operations ==========

    /**
     * Observes all root conversations (conversations without a parent).
     *
     * @return A Flow emitting the list of root conversations whenever it changes
     */
    fun observeRootConversations(): Flow<List<Conversation>>

    /**
     * Observes all branches for a specific parent conversation.
     *
     * @param parentId The ID of the parent conversation
     * @return A Flow emitting the list of branches whenever it changes
     */
    fun observeBranches(parentId: String): Flow<List<Conversation>>

    /**
     * Gets all branches for a specific parent conversation.
     *
     * @param parentId The ID of the parent conversation
     * @return The list of branch conversations
     */
    suspend fun getBranches(parentId: String): List<Conversation>

    /**
     * Gets the branch count for a specific parent conversation.
     *
     * @param parentId The ID of the parent conversation
     * @return The number of branches
     */
    suspend fun getBranchCount(parentId: String): Int

    /**
     * IDs of active (not archived, not ephemeral) root conversations without branches that have
     * an assistant reply, 1..[maxUserMessages] user messages, and no user message longer than
     * [maxUserMessageChars]. A cheap SQL pre-filter for connection-check detection.
     */
    suspend fun getConnectionCheckCandidateIds(maxUserMessages: Int, maxUserMessageChars: Int): List<String> =
        emptyList()

    /**
     * Digests (title, last user activity, user messages only) of up to [limit] main-list
     * conversations other than [excludeConversationId] whose last user message is after
     * [updatedAfter]; newest first unless [oldestFirst]. Temporary, archived and branch
     * conversations are excluded.
     */
    /**
     * Messages from any past chat (not temporary, not a branch, not [excludeConversationId])
     * containing any of [words] (prefix match), newest first, up to [limit].
     */
    /** How many past chats "Reference chat history" can search. */
    fun observeSearchableChatCount(): kotlinx.coroutines.flow.Flow<Int> = kotlinx.coroutines.flow.flowOf(0)

    suspend fun searchPastChats(
        words: List<String>,
        excludeConversationId: String?,
        limit: Int
    ): List<com.materialchat.domain.model.PastChatExcerpt> = emptyList()

    suspend fun getRecentChatDigests(
        excludeConversationId: String?,
        limit: Int,
        updatedAfter: Long = 0L,
        oldestFirst: Boolean = false
    ): List<com.materialchat.domain.model.ChatDigest> = emptyList()

    // ========== Sibling Branch Operations ==========

    /**
     * Observes sibling branches sharing the same parent and branch source message.
     * Used for redo-with-model sibling navigation.
     *
     * @param parentId The parent conversation ID
     * @param branchSourceMessageId The source message ID that siblings share
     * @return A Flow emitting the list of sibling conversations
     */
    fun observeSiblingBranches(parentId: String, branchSourceMessageId: String): Flow<List<Conversation>>

    /**
     * Gets sibling branches sharing the same parent and branch source message (one-shot).
     *
     * @param parentId The parent conversation ID
     * @param branchSourceMessageId The source message ID that siblings share
     * @return The list of sibling conversations
     */
    suspend fun getSiblingBranches(parentId: String, branchSourceMessageId: String): List<Conversation>

    /**
     * Updates the model name for a specific message.
     *
     * @param messageId The ID of the message
     * @param modelName The model name to set
     */
    suspend fun updateMessageModelName(messageId: String, modelName: String)

    /**
     * Updates the fusion metadata for a specific message.
     *
     * @param messageId The ID of the message
     * @param fusionMetadata The serialized fusion metadata JSON string
     */
    suspend fun updateMessageFusionMetadata(messageId: String, fusionMetadata: String?)

    /**
     * Updates the web search metadata for a specific message.
     *
     * @param messageId The ID of the message
     * @param metadata The serialized web search metadata JSON string
     */
    suspend fun updateMessageWebSearchMetadata(messageId: String, metadata: String?)

    /**
     * Updates passive memory metadata for a specific message.
     *
     * @param messageId The ID of the message
     * @param metadata The serialized memory metadata JSON string
     */
    suspend fun updateMessageMemoryMetadata(messageId: String, metadata: String?)
}
