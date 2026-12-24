package com.materialchat.data.local.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.materialchat.data.local.database.entity.ConversationEntity
import kotlinx.coroutines.flow.Flow

/** Gives every chat without a summary what was asked first in it. Branches share that question, so they wait for their own. */
internal const val FILL_MISSING_SUMMARIES = """
    UPDATE conversations SET summary = (
        SELECT NULLIF(trim(substr(replace(replace(m.content, char(10), ' '), char(13), ' '), 1, 160)), '')
        FROM messages m
        WHERE m.conversation_id = conversations.id AND m.role = 'USER'
        ORDER BY m.created_at ASC LIMIT 1
    )
    WHERE summary IS NULL AND parent_id IS NULL
"""

/**
 * Data Access Object for conversation operations.
 *
 * Provides CRUD operations for conversations stored in the database.
 * All query methods return Flow for reactive UI updates.
 */
@Dao
interface ConversationDao {

    /**
     * Insert a new conversation. Replaces on conflict.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conversation: ConversationEntity)

    /**
     * Insert multiple conversations. Replaces on conflict.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(conversations: List<ConversationEntity>)

    /**
     * Update an existing conversation.
     */
    @Update
    suspend fun update(conversation: ConversationEntity)

    /**
     * Delete a conversation. Messages are cascade deleted.
     */
    @Delete
    suspend fun delete(conversation: ConversationEntity)

    /**
     * Delete a conversation by ID. Messages are cascade deleted.
     */
    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteById(conversationId: String)

    @Query("SELECT id FROM conversations WHERE is_ephemeral = 1")
    suspend fun getEphemeralConversationIds(): List<String>

    /**
     * Get archived conversations ordered by archive time.
     */
    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.is_ephemeral = 0
        AND c.is_archived = 1
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.archive_time DESC, c.updated_at DESC
    """)
    fun getArchivedConversations(): Flow<List<ConversationEntity>>

    /**
     * Get all conversations as a Flow, ordered by updated_at (newest first).
     * Only includes conversations that have at least one message.
     */
    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.is_ephemeral = 0
        AND c.is_archived = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.updated_at DESC
    """)
    fun getAllConversations(): Flow<List<ConversationEntity>>

    /**
     * Get all conversations as a one-shot list.
     * Only includes conversations that have at least one message.
     */
    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.is_ephemeral = 0
        AND c.is_archived = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.updated_at DESC
    """)
    suspend fun getAllConversationsOnce(): List<ConversationEntity>

    /**
     * Get all non-ephemeral conversations for encrypted backup, including archived chats.
     */
    @Query("""
        SELECT * FROM conversations
        WHERE is_ephemeral = 0
        ORDER BY created_at ASC
    """)
    suspend fun getAllConversationsForBackup(): List<ConversationEntity>

    /**
     * Updates the archived state for a conversation tree rooted at [rootConversationId].
     * Not activity: `updated_at` is untouched, so a restored chat returns to its own place.
     */
    @Query("""
        WITH RECURSIVE conversation_tree(id) AS (
            SELECT id FROM conversations WHERE id = :rootConversationId
            UNION ALL
            SELECT c.id FROM conversations c
            INNER JOIN conversation_tree ct ON c.parent_id = ct.id
        )
        UPDATE conversations
        SET is_archived = :archived,
            archive_time = :archiveTime
        WHERE id IN (SELECT id FROM conversation_tree)
    """)
    suspend fun updateArchivedStateForTree(
        rootConversationId: String,
        archived: Boolean,
        archiveTime: Long?
    )

    /** Pins or unpins a conversation without counting as activity (`updated_at` is untouched). */
    @Query("UPDATE conversations SET is_pinned = :pinned WHERE id = :conversationId")
    suspend fun updatePinned(conversationId: String, pinned: Boolean)

    /** Turns memory off or on for a chat. Not activity: `updated_at` is untouched. */
    @Query("UPDATE conversations SET memory_disabled = :disabled WHERE id = :conversationId")
    suspend fun updateMemoryDisabled(conversationId: String, disabled: Boolean)

    /** The line under the title in the chat list. Not activity: `updated_at` is untouched. */
    @Query("UPDATE conversations SET summary = :summary WHERE id = :conversationId")
    suspend fun updateSummary(conversationId: String, summary: String)

    /** Uses [question] as the summary until a model writes one. Touches no row when there is one. */
    @Query("UPDATE conversations SET summary = :question WHERE id = :conversationId AND summary IS NULL AND parent_id IS NULL")
    suspend fun setSummaryIfMissing(conversationId: String, question: String)

    @Query(FILL_MISSING_SUMMARIES)
    suspend fun fillMissingSummaries()

    /** Touches no row, and so refreshes no list, when nothing changes. */
    @Query("UPDATE conversations SET has_unread = :unread WHERE id = :conversationId AND has_unread != :unread")
    suspend fun updateUnread(conversationId: String, unread: Boolean)

    /**
     * Get a conversation by ID.
     */
    @Query("SELECT * FROM conversations WHERE id = :conversationId")
    suspend fun getConversationById(conversationId: String): ConversationEntity?

    /**
     * Get a conversation by ID as a Flow for reactive updates.
     */
    @Query("SELECT * FROM conversations WHERE id = :conversationId")
    fun getConversationByIdFlow(conversationId: String): Flow<ConversationEntity?>

    /**
     * Get all conversations for a specific provider.
     */
    @Query("SELECT * FROM conversations WHERE provider_id = :providerId AND is_ephemeral = 0 ORDER BY updated_at DESC")
    fun getConversationsByProvider(providerId: String): Flow<List<ConversationEntity>>

    /**
     * Update the title to one the user typed, so no model is credited with it any more.
     * Not activity: `updated_at` is untouched.
     */
    @Query("""
        UPDATE conversations SET title = :title,
            title_generated_by_provider_id = NULL, title_generated_by_model = NULL, title_generated_at = NULL
        WHERE id = :conversationId
    """)
    suspend fun updateTitle(conversationId: String, title: String)

    /**
     * Update the title and icon of a conversation. Not activity: `updated_at` is untouched.
     */
    @Query("UPDATE conversations SET title = :title, icon = :icon WHERE id = :conversationId")
    suspend fun updateTitleAndIcon(conversationId: String, title: String, icon: String?)

    /**
     * Update the title and icon only while the title is still one of [defaultTitles].
     *
     * @return The number of rows changed: 0 when the chat was named in the meantime
     */
    @Query("UPDATE conversations SET title = :title, icon = :icon WHERE id = :conversationId AND title IN (:defaultTitles)")
    suspend fun updateTitleIfDefault(conversationId: String, title: String, icon: String?, defaultTitles: List<String>): Int

    /**
     * Record which model generated the current title.
     */
    @Query("UPDATE conversations SET title_generated_by_provider_id = :providerId, title_generated_by_model = :modelName, title_generated_at = :generatedAt WHERE id = :conversationId")
    suspend fun updateTitleGenerationMetadata(
        conversationId: String,
        providerId: String?,
        modelName: String?,
        generatedAt: Long?
    )

    /**
     * Update the model of a conversation.
     */
    @Query("UPDATE conversations SET model_name = :modelName, updated_at = :updatedAt WHERE id = :conversationId")
    suspend fun updateModel(conversationId: String, modelName: String, updatedAt: Long)

    /**
     * Update both provider and model of a conversation.
     */
    @Query("UPDATE conversations SET provider_id = :providerId, model_name = :modelName, updated_at = :updatedAt WHERE id = :conversationId")
    suspend fun updateProviderAndModel(conversationId: String, providerId: String, modelName: String, updatedAt: Long)

    /**
     * Update the updated_at timestamp of a conversation.
     */
    @Query("UPDATE conversations SET updated_at = :updatedAt WHERE id = :conversationId")
    suspend fun updateTimestamp(conversationId: String, updatedAt: Long)

    /**
     * Get the count of conversations.
     */
    @Query("SELECT COUNT(*) FROM conversations")
    suspend fun getConversationCount(): Int

    /** Chats "Reference chat history" can search: saved (not temporary), not branches, with a user message. */
    @Query("""
        SELECT COUNT(*) FROM conversations c
        WHERE c.is_ephemeral = 0 AND c.parent_id IS NULL
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id AND m.role = 'USER')
    """)
    fun observeSearchableChatCount(): kotlinx.coroutines.flow.Flow<Int>

    /**
     * Check if a conversation exists by ID.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM conversations WHERE id = :conversationId)")
    suspend fun conversationExists(conversationId: String): Boolean

    /**
     * Search conversations by title.
     */
    @Query("SELECT * FROM conversations WHERE is_ephemeral = 0 AND instr(lower(title), lower(:query)) > 0 ORDER BY updated_at DESC")
    fun searchConversations(query: String): Flow<List<ConversationEntity>>

    /**
     * Search conversations by title (one-shot).
     * Used for search functionality to avoid loading all conversations into memory.
     * Like the home lists, it leaves out chats that were opened but never written in.
     *
     * @param query The search query string
     * @param limit Maximum number of results to return
     */
    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.is_ephemeral = 0
        AND instr(lower(c.title), lower(:query)) > 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.updated_at DESC
        LIMIT :limit
    """)
    suspend fun searchConversationsByTitle(query: String, limit: Int): List<ConversationEntity>

    /**
     * [searchConversationsByTitle] for letters SQLite's lower() leaves alone (É, Я), compared in Kotlin.
     */
    suspend fun searchConversationsByTitleUnicode(query: String, limit: Int): List<ConversationEntity> =
        getSearchableConversations()
            .filter { it.title.contains(query, ignoreCase = true) }
            .take(limit)

    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.is_ephemeral = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.updated_at DESC
    """)
    suspend fun getSearchableConversations(): List<ConversationEntity>

    // ========== Branch Operations ==========

    /**
     * Get all root conversations (conversations without a parent) as a Flow.
     * Only includes conversations that have at least one message.
     */
    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.parent_id IS NULL
        AND c.is_ephemeral = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.updated_at DESC
    """)
    fun getRootConversations(): Flow<List<ConversationEntity>>

    /**
     * Get all branches for a specific parent conversation.
     * Ordered by most recently updated first.
     */
    @Query("""
        SELECT * FROM conversations
        WHERE parent_id = :parentId
        ORDER BY updated_at DESC
    """)
    fun getBranchesForConversation(parentId: String): Flow<List<ConversationEntity>>

    /**
     * Get all branches for a specific parent conversation (one-shot).
     */
    @Query("""
        SELECT * FROM conversations
        WHERE parent_id = :parentId
        ORDER BY updated_at DESC
    """)
    suspend fun getBranchesForConversationOnce(parentId: String): List<ConversationEntity>

    /**
     * Get branch count for a specific parent conversation.
     */
    @Query("SELECT COUNT(*) FROM conversations WHERE parent_id = :parentId")
    suspend fun getBranchCount(parentId: String): Int

    /**
     * Pre-filter for throwaway connection-check chats ("u up?", "test"): active root conversations
     * without branches that have an assistant reply, few user messages, and only short ones.
     */
    @Query("""
        SELECT c.id FROM conversations c
        WHERE c.is_ephemeral = 0
        AND c.is_archived = 0
        AND c.is_pinned = 0
        AND c.parent_id IS NULL
        AND NOT EXISTS (SELECT 1 FROM conversations b WHERE b.parent_id = c.id)
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id AND m.role = 'ASSISTANT')
        AND (SELECT COUNT(*) FROM messages m WHERE m.conversation_id = c.id AND m.role = 'USER')
            BETWEEN 1 AND :maxUserMessages
        AND NOT EXISTS (
            SELECT 1 FROM messages m
            WHERE m.conversation_id = c.id AND m.role = 'USER' AND LENGTH(TRIM(m.content)) > :maxUserMessageChars
        )
    """)
    suspend fun getConnectionCheckCandidateIds(maxUserMessages: Int, maxUserMessageChars: Int): List<String>

    /**
     * Main-list conversations for chat-history context, by when the user last wrote in them
     * (model switches bump `updated_at` but are not activity).
     * Not temporary, not archived (which also keeps auto-archived "u up?" chats out), root
     * threads only, excluding [excludeId], last user message after [after]. Newest first.
     */
    @Query("""
        SELECT c.id AS id, c.title AS title, c.provider_id AS providerId, MAX(m.created_at) AS lastUserMessageAt
        FROM conversations c
        INNER JOIN messages m ON m.conversation_id = c.id AND m.role = 'USER'
        WHERE c.is_ephemeral = 0 AND c.is_archived = 0 AND c.parent_id IS NULL AND c.id != :excludeId
        GROUP BY c.id
        HAVING MAX(m.created_at) > :after
        ORDER BY lastUserMessageAt DESC
        LIMIT :limit
    """)
    suspend fun getRecentConversationsForContext(excludeId: String, after: Long, limit: Int): List<ContextConversationRow>

    /** Same as [getRecentConversationsForContext] but oldest first, for paging a rebuild backlog. */
    @Query("""
        SELECT c.id AS id, c.title AS title, c.provider_id AS providerId, MAX(m.created_at) AS lastUserMessageAt
        FROM conversations c
        INNER JOIN messages m ON m.conversation_id = c.id AND m.role = 'USER'
        WHERE c.is_ephemeral = 0 AND c.is_archived = 0 AND c.parent_id IS NULL AND c.id != :excludeId
        GROUP BY c.id
        HAVING MAX(m.created_at) > :after
        ORDER BY lastUserMessageAt ASC
        LIMIT :limit
    """)
    suspend fun getOldestChangedConversationsForContext(excludeId: String, after: Long, limit: Int): List<ContextConversationRow>

    /**
     * Get all root conversations with their branch counts.
     * Returns a Flow of root conversations.
     */
    @Query("""
        SELECT c.* FROM conversations c
        WHERE c.parent_id IS NULL
        AND c.is_ephemeral = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
        ORDER BY c.updated_at DESC
    """)
    fun getRootConversationsWithBranches(): Flow<List<ConversationEntity>>

    // ========== Insights Aggregate Queries ==========

    /**
     * Get count of root conversations (no parent).
     * Only counts conversations that have at least one message.
     */
    @Query("""
        SELECT COUNT(*) FROM conversations c
        WHERE c.parent_id IS NULL
        AND c.is_ephemeral = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
    """)
    suspend fun getRootConversationCount(): Int

    /**
     * Get count of root conversations created since a timestamp.
     * Only counts conversations that have at least one message.
     */
    @Query("""
        SELECT COUNT(*) FROM conversations c
        WHERE c.parent_id IS NULL
        AND c.created_at >= :timestamp
        AND c.is_ephemeral = 0
        AND EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
    """)
    suspend fun getConversationCountSince(timestamp: Long): Int
}

/** Projection for chat-history context queries. */
data class ContextConversationRow(
    val id: String,
    val title: String,
    val providerId: String?,
    val lastUserMessageAt: Long
)
