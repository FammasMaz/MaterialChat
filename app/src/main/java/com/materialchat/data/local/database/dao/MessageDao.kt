package com.materialchat.data.local.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.materialchat.data.local.database.entity.DailyMessageCount
import com.materialchat.data.local.database.entity.GeneratedImageMessageEntity
import com.materialchat.data.local.database.entity.MessageEntity
import com.materialchat.data.local.database.entity.ModelAvgDuration
import com.materialchat.data.local.database.entity.ModelUsageCount
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for message operations.
 *
 * Provides CRUD operations for messages stored in the database.
 * Messages are automatically cascade deleted when their parent conversation is deleted.
 */
@Dao
interface MessageDao {

    /**
     * Messages from past chats matching an FTS4 [match] expression, newest first, with a short
     * excerpt around the matched words. Temporary chats, branches and [excludeId] are skipped.
     */
    @Query("""
        SELECT m.conversation_id AS conversationId, c.title AS title, c.provider_id AS providerId,
            m.role AS role, m.created_at AS createdAt,
            snippet(messages_fts, '', '', '…', -1, 40) AS excerpt
        FROM messages_fts
        JOIN messages m ON m.rowid = messages_fts.rowid
        JOIN conversations c ON c.id = m.conversation_id
        WHERE messages_fts MATCH :match
        AND c.is_ephemeral = 0
        AND c.parent_id IS NULL
        AND c.id != :excludeId
        ORDER BY m.created_at DESC
        LIMIT :limit
    """)
    suspend fun searchPastMessages(match: String, excludeId: String, limit: Int): List<PastMessageHit>

    /**
     * User-message text for [conversationIds], oldest first, for chat-history digests.
     * Only the columns the digest needs, each message cut to [maxChars] in SQL so large pastes
     * and assistant replies are never loaded.
     */
    @Query("""
        SELECT conversation_id AS conversationId, SUBSTR(content, 1, :maxChars) AS content, created_at AS createdAt FROM messages
        WHERE role = 'USER' AND conversation_id IN (:conversationIds) AND TRIM(content) != ''
        ORDER BY created_at ASC
    """)
    suspend fun getUserMessageTexts(conversationIds: List<String>, maxChars: Int = 400): List<UserMessageText>

    /**
     * Insert a new message. Replaces on conflict.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    /** A failed timestamp update must not leave a partially saved message behind. */
    @Transaction
    suspend fun insertWithConversationTimestamp(message: MessageEntity, updatedAt: Long) {
        insert(message)
        updateConversationTimestamp(message.conversationId, updatedAt)
    }

    @Query("UPDATE conversations SET updated_at = :updatedAt WHERE id = :conversationId")
    suspend fun updateConversationTimestamp(conversationId: String, updatedAt: Long)

    /**
     * Insert multiple messages. Replaces on conflict.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<MessageEntity>)

    /**
     * Update an existing message.
     */
    @Update
    suspend fun update(message: MessageEntity)

    /**
     * Delete a message.
     */
    @Delete
    suspend fun delete(message: MessageEntity)

    /**
     * Delete a message by ID.
     */
    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteById(messageId: String)

    /**
     * Get all messages for a conversation as a Flow, ordered by created_at (oldest first).
     */
    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId ORDER BY created_at ASC")
    fun getMessagesForConversation(conversationId: String): Flow<List<MessageEntity>>

    /**
     * Get all messages for a conversation as a one-shot list.
     */
    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId ORDER BY created_at ASC")
    suspend fun getMessagesForConversationOnce(conversationId: String): List<MessageEntity>

    /**
     * Get all messages for selected conversations for encrypted backup.
     */
    @Query("""
        SELECT * FROM messages
        WHERE conversation_id IN (:conversationIds)
        ORDER BY created_at ASC
    """)
    suspend fun getMessagesForConversations(conversationIds: List<String>): List<MessageEntity>

    /** Only attachment metadata is read when checking whether a deleted image is still shared. */
    @Query("SELECT image_attachments FROM messages WHERE image_attachments IS NOT NULL")
    suspend fun getAttachmentMetadata(): List<String>

    /**
     * Get a message by ID.
     */
    @Query("SELECT * FROM messages WHERE id = :messageId")
    suspend fun getMessageById(messageId: String): MessageEntity?

    /**
     * Get the last message in a conversation.
     */
    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId ORDER BY created_at DESC LIMIT 1")
    suspend fun getLastMessage(conversationId: String): MessageEntity?

    /**
     * Get the last assistant message in a conversation.
     */
    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId AND role = 'ASSISTANT' ORDER BY created_at DESC LIMIT 1")
    suspend fun getLastAssistantMessage(conversationId: String): MessageEntity?

    /**
     * Update message content (used during streaming).
     */
    @Query("UPDATE messages SET content = :content WHERE id = :messageId")
    suspend fun updateContent(messageId: String, content: String)

    /**
     * Update message content and thinking content (used during streaming with thinking models).
     */
    @Query("UPDATE messages SET content = :content, thinking_content = :thinkingContent WHERE id = :messageId")
    suspend fun updateContentWithThinking(messageId: String, content: String, thinkingContent: String?)

    /**
     * Update streaming status of a message.
     */
    @Query("UPDATE messages SET is_streaming = :isStreaming WHERE id = :messageId")
    suspend fun updateStreamingStatus(messageId: String, isStreaming: Boolean)

    /**
     * Update both content and streaming status (used when streaming completes).
     */
    @Query("UPDATE messages SET content = :content, is_streaming = :isStreaming WHERE id = :messageId")
    suspend fun updateContentAndStreamingStatus(messageId: String, content: String, isStreaming: Boolean)

    /**
     * Delete all messages in a conversation.
     */
    @Query("DELETE FROM messages WHERE conversation_id = :conversationId")
    suspend fun deleteAllMessagesInConversation(conversationId: String)

    /**
     * Get the count of messages in a conversation.
     */
    @Query("SELECT COUNT(*) FROM messages WHERE conversation_id = :conversationId")
    suspend fun getMessageCount(conversationId: String): Int

    /**
     * Delete the last N messages in a conversation (for regeneration).
     */
    @Query("""
        DELETE FROM messages
        WHERE id IN (
            SELECT id FROM messages
            WHERE conversation_id = :conversationId
            ORDER BY created_at DESC
            LIMIT :count
        )
    """)
    suspend fun deleteLastMessages(conversationId: String, count: Int)

    /**
     * Update thinking and total duration for a message.
     */
    @Query("UPDATE messages SET thinking_duration_ms = :thinkingDurationMs, total_duration_ms = :totalDurationMs WHERE id = :messageId")
    suspend fun updateDurations(messageId: String, thinkingDurationMs: Long?, totalDurationMs: Long?)

    @Query("UPDATE messages SET first_token_latency_ms = :firstTokenLatencyMs, generated_token_count = :generatedTokenCount WHERE id = :messageId")
    suspend fun updateGenerationMetrics(messageId: String, firstTokenLatencyMs: Long?, generatedTokenCount: Int?)

    /**
     * Check if any messages are currently streaming in a conversation.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE conversation_id = :conversationId AND is_streaming = 1)")
    suspend fun hasStreamingMessage(conversationId: String): Boolean

    /**
     * Observe conversation IDs with active streaming messages.
     */
    @Query("SELECT DISTINCT conversation_id FROM messages WHERE is_streaming = 1")
    fun observeStreamingConversationIds(): Flow<List<String>>

    /**
     * Observe assistant messages that contain generated images.
     */
    @Query("""
        SELECT
            m.id AS message_id,
            m.conversation_id AS conversation_id,
            m.image_attachments AS image_attachments,
            m.model_name AS model_name,
            m.created_at AS created_at,
            c.title AS conversation_title,
            c.icon AS conversation_icon,
            (
                SELECT u.content
                FROM messages u
                WHERE u.conversation_id = m.conversation_id
                  AND u.role = 'USER'
                  AND u.created_at <= m.created_at
                ORDER BY u.created_at DESC
                LIMIT 1
            ) AS prompt
        FROM messages m
        INNER JOIN conversations c ON c.id = m.conversation_id
        WHERE m.role = 'ASSISTANT'
          AND m.image_attachments IS NOT NULL
          AND m.model_name IS NOT NULL
          AND lower(m.model_name) LIKE '%image%'
        ORDER BY m.created_at DESC
    """)
    fun observeGeneratedImageMessages(): Flow<List<GeneratedImageMessageEntity>>

    /**
     * Get all streaming messages (for cleanup on app restart).
     */
    @Query("SELECT * FROM messages WHERE is_streaming = 1")
    suspend fun getAllStreamingMessages(): List<MessageEntity>

    /**
     * Mark all streaming messages as complete (for cleanup on app restart).
     */
    @Query("UPDATE messages SET is_streaming = 0 WHERE is_streaming = 1")
    suspend fun completeAllStreamingMessages()

    /**
     * Update the model name for a message.
     */
    @Query("UPDATE messages SET model_name = :modelName WHERE id = :messageId")
    suspend fun updateModelName(messageId: String, modelName: String)

    /**
     * Update the fusion metadata for a message.
     */
    @Query("UPDATE messages SET fusion_metadata = :fusionMetadata WHERE id = :messageId")
    suspend fun updateFusionMetadata(messageId: String, fusionMetadata: String?)

    /**
     * Update the web search metadata for a message.
     */
    @Query("UPDATE messages SET web_search_metadata = :metadata WHERE id = :messageId")
    suspend fun updateWebSearchMetadata(messageId: String, metadata: String?)

    /**
     * Update the passive memory metadata for a message.
     */
    @Query("UPDATE messages SET memory_metadata = :metadata WHERE id = :messageId")
    suspend fun updateMemoryMetadata(messageId: String, metadata: String?)

    /**
     * Chats with a non-system message containing [query], by their newest match. Chats, not
     * messages: with a limit on messages, one chat full of matches hid every other chat.
     *
     * @param query The search query string
     * @param limit Maximum number of chats to return
     */
    @Query("""
        SELECT m.conversation_id FROM messages m
        INNER JOIN conversations c ON c.id = m.conversation_id
        WHERE instr(lower(m.content), lower(:query)) > 0
        AND m.role != 'SYSTEM'
        AND c.is_ephemeral = 0
        GROUP BY m.conversation_id
        ORDER BY MAX(m.created_at) DESC
        LIMIT :limit
    """)
    suspend fun searchConversationIdsByContent(query: String, limit: Int): List<String>

    /** Saved, non-system message texts, newest first. */
    @Query("""
        SELECT m.conversation_id AS conversationId, m.content AS content FROM messages m
        INNER JOIN conversations c ON c.id = m.conversation_id
        WHERE m.role != 'SYSTEM' AND c.is_ephemeral = 0
        ORDER BY m.created_at DESC, m.id DESC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getSearchableMessageTexts(limit: Int, offset: Int): List<SearchableMessageText>

    /**
     * [searchConversationIdsByContent] for letters SQLite's lower() leaves alone (É, Я), compared
     * in Kotlin page by page.
     */
    suspend fun searchConversationIdsByContentUnicode(query: String, limit: Int): List<String> {
        val found = LinkedHashSet<String>()
        val pageSize = 200
        var offset = 0
        while (found.size < limit) {
            val page = getSearchableMessageTexts(pageSize, offset)
            page.filter { it.conversationId !in found && it.content.contains(query, ignoreCase = true) }
                .forEach { found.add(it.conversationId) }
            if (page.size < pageSize) break
            offset += pageSize
        }
        return found.take(limit)
    }

    /**
     * Get all non-system messages for a conversation.
     * Used for displaying search result context.
     *
     * @param conversationId The ID of the conversation
     * @param limit Maximum number of messages to return
     */
    @Query("""
        SELECT * FROM messages 
        WHERE conversation_id = :conversationId 
        AND role != 'SYSTEM'
        ORDER BY created_at ASC, id ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getNonSystemMessagesForConversation(
        conversationId: String,
        limit: Int = 20,
        offset: Int = 0
    ): List<MessageEntity>

    /** SQLite only folds ASCII; keep Kotlin's Unicode matching for title-hit context. */
    suspend fun searchNonSystemMessagesForConversation(
        conversationId: String,
        query: String,
        limit: Int = 3
    ): List<MessageEntity> {
        val matches = mutableListOf<MessageEntity>()
        val pageSize = 32
        var offset = 0
        while (matches.size < limit) {
            val page = getNonSystemMessagesForConversation(conversationId, pageSize, offset)
            for (message in page) {
                if (message.content.contains(query, ignoreCase = true)) matches.add(message)
                if (matches.size == limit) return matches
            }
            if (page.size < pageSize) break
            offset += pageSize
        }
        return matches
    }

    /**
     * Names of the models used last, newest first. Only the newest replies are read, straight from
     * the date index: model_name lies behind the text of a message, so going through all of them
     * would load every long chat. Older use is taken from the model each chat was left with.
     */
    @Query("""
        SELECT model_name FROM (
            SELECT * FROM (
                SELECT model_name, created_at AS answered_at, 0 AS changed_at FROM messages
                WHERE role = 'ASSISTANT' AND model_name IS NOT NULL
                ORDER BY created_at DESC LIMIT 200
            )
            UNION ALL
            SELECT model_name, 0 AS answered_at, updated_at AS changed_at FROM conversations
            WHERE EXISTS (SELECT 1 FROM messages WHERE messages.conversation_id = conversations.id)
        )
        GROUP BY model_name ORDER BY MAX(answered_at) DESC, MAX(changed_at) DESC
    """)
    suspend fun getRecentModelNames(): List<String>

    // ========== Insights Aggregate Queries ==========

    /**
     * Get model usage counts for assistant messages, grouped by model name.
     * Only counts messages with a non-null model_name.
     */
    @Query("""
        SELECT model_name, COUNT(*) as count FROM messages
        WHERE role = 'ASSISTANT' AND model_name IS NOT NULL
        GROUP BY model_name ORDER BY count DESC
    """)
    suspend fun getModelUsageCounts(): List<ModelUsageCount>

    /**
     * Get model usage counts since a timestamp.
     */
    @Query("""
        SELECT model_name, COUNT(*) as count FROM messages
        WHERE role = 'ASSISTANT' AND model_name IS NOT NULL AND created_at >= :timestamp
        GROUP BY model_name ORDER BY count DESC
    """)
    suspend fun getModelUsageCountsSince(timestamp: Long): List<ModelUsageCount>

    /**
     * Get average total duration by model for assistant messages.
     */
    @Query("""
        SELECT model_name, AVG(total_duration_ms) as avg_duration, COUNT(*) as message_count FROM messages
        WHERE role = 'ASSISTANT' AND model_name IS NOT NULL AND total_duration_ms IS NOT NULL
        GROUP BY model_name ORDER BY avg_duration ASC
    """)
    suspend fun getAvgDurationByModel(): List<ModelAvgDuration>

    /**
     * Get daily message counts for the last N days.
     */
    @Query("""
        SELECT DATE(created_at / 1000, 'unixepoch', 'localtime') as day, COUNT(*) as count
        FROM messages
        WHERE created_at >= :sinceTimestamp
        GROUP BY day ORDER BY day ASC
    """)
    suspend fun getMessageCountByDay(sinceTimestamp: Long): List<DailyMessageCount>

    /**
     * Get total message count across all conversations.
     */
    @Query("SELECT COUNT(*) FROM messages WHERE role != 'SYSTEM'")
    suspend fun getTotalMessageCount(): Int

    /**
     * Get total assistant message count.
     */
    @Query("SELECT COUNT(*) FROM messages WHERE role = 'ASSISTANT'")
    suspend fun getAssistantMessageCount(): Int

    /**
     * Get average thinking duration across all assistant messages.
     */
    @Query("SELECT AVG(thinking_duration_ms) FROM messages WHERE role = 'ASSISTANT' AND thinking_duration_ms IS NOT NULL")
    suspend fun getAverageThinkingDuration(): Double?

    /**
     * Get average total duration across all assistant messages.
     */
    @Query("SELECT AVG(total_duration_ms) FROM messages WHERE role = 'ASSISTANT' AND total_duration_ms IS NOT NULL")
    suspend fun getAverageTotalDuration(): Double?

    /**
     * Get message count since a timestamp.
     */
    @Query("SELECT COUNT(*) FROM messages WHERE role != 'SYSTEM' AND created_at >= :timestamp")
    suspend fun getMessageCountSince(timestamp: Long): Int

    /**
     * Get assistant message count since a timestamp.
     */
    @Query("SELECT COUNT(*) FROM messages WHERE role = 'ASSISTANT' AND created_at >= :timestamp")
    suspend fun getAssistantMessageCountSince(timestamp: Long): Int

    /**
     * Get average thinking duration since a timestamp.
     */
    @Query("SELECT AVG(thinking_duration_ms) FROM messages WHERE role = 'ASSISTANT' AND thinking_duration_ms IS NOT NULL AND created_at >= :timestamp")
    suspend fun getAverageThinkingDurationSince(timestamp: Long): Double?

    /**
     * Get average total duration since a timestamp.
     */
    @Query("SELECT AVG(total_duration_ms) FROM messages WHERE role = 'ASSISTANT' AND total_duration_ms IS NOT NULL AND created_at >= :timestamp")
    suspend fun getAverageTotalDurationSince(timestamp: Long): Double?

    /**
     * Get average duration by model since a timestamp.
     */
    @Query("""
        SELECT model_name, AVG(total_duration_ms) as avg_duration, COUNT(*) as message_count FROM messages
        WHERE role = 'ASSISTANT' AND model_name IS NOT NULL AND total_duration_ms IS NOT NULL AND created_at >= :timestamp
        GROUP BY model_name ORDER BY avg_duration ASC
    """)
    suspend fun getAvgDurationByModelSince(timestamp: Long): List<ModelAvgDuration>
}

/** Projection for [MessageDao.getUserMessageTexts]. */
data class UserMessageText(
    val conversationId: String,
    val content: String,
    val createdAt: Long
)

/** Projection for [MessageDao.searchPastMessages]. */
data class PastMessageHit(
    val conversationId: String,
    val title: String,
    val providerId: String?,
    val role: String,
    val createdAt: Long,
    val excerpt: String
)

/** One message's text for search. */
data class SearchableMessageText(
    val conversationId: String,
    val content: String
)
