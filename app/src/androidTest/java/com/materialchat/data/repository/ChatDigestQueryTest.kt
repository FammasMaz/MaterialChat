package com.materialchat.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.mapper.toEntity
import com.materialchat.domain.model.MatchType
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.SearchQuery
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "Reference chat history" digests come from real Room queries: newest first, user messages only
 * (in order), and never the current chat, temporary chats, archived chats, branches, or chats
 * without a user message.
 */
@RunWith(AndroidJUnit4::class)
class ChatDigestQueryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: MaterialChatDatabase
    private lateinit var repository: ConversationRepositoryImpl

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, MaterialChatDatabase::class.java).build()
        repository = ConversationRepositoryImpl(database.conversationDao(), database.messageDao(), context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun digestsAreNewestFirstUserOnlyAndFiltered() = runBlocking {
        conversation("old", updatedAt = 100)
        message("old", MessageRole.USER, "first question", 1)
        message("old", MessageRole.ASSISTANT, "long assistant answer", 2)
        message("old", MessageRole.USER, "follow up", 3)
        conversation("new", updatedAt = 300)
        message("new", MessageRole.USER, "newest question", 4)
        conversation("current", updatedAt = 400)
        message("current", MessageRole.USER, "this chat", 5)
        conversation("temp", updatedAt = 500, ephemeral = true)
        message("temp", MessageRole.USER, "temporary", 6)
        conversation("archived", updatedAt = 600, archived = true)
        message("archived", MessageRole.USER, "u up?", 7)
        conversation("branch", updatedAt = 700, parentId = "old")
        message("branch", MessageRole.USER, "branch question", 8)
        conversation("assistantOnly", updatedAt = 800)
        message("assistantOnly", MessageRole.ASSISTANT, "hello", 9)

        val digests = repository.getRecentChatDigests(excludeConversationId = "current", limit = 10)
        assertEquals(listOf("new", "old"), digests.map { it.conversationId })
        assertEquals(listOf("first question", "follow up"), digests[1].userMessages)
        // Activity is the last user message time, not the conversation's updated_at.
        assertEquals(3L, digests[1].updatedAt)

        val since = repository.getRecentChatDigests(excludeConversationId = null, limit = 10, updatedAfter = 3)
        assertEquals(listOf("current", "new"), since.map { it.conversationId })
        val oldestFirst = repository.getRecentChatDigests(excludeConversationId = null, limit = 10, updatedAfter = 0, oldestFirst = true)
        assertEquals(listOf("old", "new", "current"), oldestFirst.map { it.conversationId })
        assertEquals(1, repository.getRecentChatDigests(excludeConversationId = null, limit = 1).size)
    }

    @Test
    fun renamingOrArchiveTogglingIsNotActivity() = runBlocking {
        conversation("a", updatedAt = 100)
        message("a", MessageRole.USER, "real question", 10)
        repository.updateConversationTitle("a", "Renamed")
        repository.archiveConversation("a")
        repository.unarchiveConversation("a")
        assertEquals(0, repository.getRecentChatDigests(excludeConversationId = null, limit = 10, updatedAfter = 10).size)
        assertEquals("Renamed", repository.getRecentChatDigests(excludeConversationId = null, limit = 10).single().title)
    }

    @Test
    fun hugeMessagesAreCutInSql() = runBlocking {
        conversation("big", updatedAt = 100)
        message("big", MessageRole.USER, "x".repeat(200_000), 10)
        assertEquals(400, repository.getRecentChatDigests(excludeConversationId = null, limit = 10).single().userMessages.single().length)
    }

    @Test
    fun titleSearchFindsTheFirstThreeMatchingMessagesEvenAfterTwentyMisses() = runBlocking {
        conversation("Lisbon", updatedAt = 100)
        message("Lisbon", MessageRole.SYSTEM, "Lisbon system", 0)
        for (i in 1L..40L) message("Lisbon", MessageRole.USER, "unrelated", i)
        for (i in 41L..44L) message("Lisbon", MessageRole.ASSISTANT, "Lisbon $i", i)

        val result = repository.searchConversations(SearchQuery("lisbon")).single()
        assertEquals(MatchType.BOTH, result.matchType)
        assertEquals(listOf("Lisbon 41", "Lisbon 42", "Lisbon 43"), result.matchingMessages.map { it.message.content })
    }

    @Test
    fun temporaryChatsCannotConsumeTheTitleOrContentLimit() = runBlocking {
        conversation("saved", updatedAt = 100)
        message("saved", MessageRole.USER, "needle", 1)
        conversation("temporary needle", updatedAt = 200, ephemeral = true)
        for (i in 2L..6L) message("temporary needle", MessageRole.USER, "needle", i)

        val result = repository.searchConversations(SearchQuery("needle", limit = 1)).single()
        assertEquals("saved", result.conversation.id)
        assertEquals(MatchType.CONTENT, result.matchType)
    }

    @Test
    fun titleAndMessageSearchTreatLikeWildcardsAndEscapeCharactersLiterally() = runBlocking {
        val symbols = "%_\\"
        conversation("plain", updatedAt = 300)
        message("plain", MessageRole.USER, "no symbols", 100)
        conversation(symbols, updatedAt = 200)
        for (i in 1L..4L) message(symbols, MessageRole.USER, "unrelated", i)
        message(symbols, MessageRole.USER, "actual $symbols", 5)
        conversation("content", updatedAt = 100)
        message("content", MessageRole.USER, "actual $symbols", 6)

        for (text in listOf("%", "_", "\\", symbols)) {
            val results = repository.searchConversations(SearchQuery(text))
            assertEquals(listOf(symbols, "content"), results.map { it.conversation.id })
            assertEquals(listOf(MatchType.BOTH, MatchType.CONTENT), results.map { it.matchType })
            for (hit in results) assertEquals("actual $symbols", hit.matchingMessages.single().message.content)
        }
    }

    @Test
    fun titleHitContextPreservesUnicodeIgnoreCase() = runBlocking {
        conversation("école", updatedAt = 200)
        message("école", MessageRole.USER, "École du soir", 1)

        val result = repository.searchConversations(SearchQuery("école")).single()
        assertEquals(MatchType.BOTH, result.matchType)
        assertEquals("École du soir", result.matchingMessages.single().contextSnippet)
    }

    /** "Reference chat history" searches every past chat through the real FTS index. */
    @Test
    fun pastChatSearchFindsOldChatsAndSkipsExcludedOnes() = runBlocking {
        conversation("ancient", updatedAt = 100)
        message("ancient", MessageRole.USER, "Planning a trip to Lisbon in March with my sister", 1)
        message("ancient", MessageRole.ASSISTANT, "Lisbon in March is mild, around 18°C.", 2)
        conversation("other", updatedAt = 200)
        message("other", MessageRole.USER, "Fix my Room migration crash", 3)
        conversation("current", updatedAt = 300)
        message("current", MessageRole.USER, "Lisbon again", 4)
        conversation("temp", updatedAt = 400, ephemeral = true)
        message("temp", MessageRole.USER, "Lisbon secret plan", 5)
        conversation("branch", updatedAt = 500, parentId = "ancient")
        message("branch", MessageRole.USER, "Lisbon branch", 6)

        val hits = repository.searchPastChats(listOf("lisbon", "march"), excludeConversationId = "current", limit = 50)
        assertEquals(setOf("ancient"), hits.map { it.conversationId }.toSet())
        assertEquals(listOf(MessageRole.ASSISTANT, MessageRole.USER), hits.map { it.role })
        org.junit.Assert.assertTrue(hits.last().excerpt.contains("Lisbon"))
        // Prefix match: "migrat" finds "migration"; edits and deletes keep the index in sync.
        assertEquals("other", repository.searchPastChats(listOf("migrat"), null, 10).single().conversationId)
        val edited = database.messageDao().getMessagesForConversationOnce("other").single()
        database.messageDao().update(edited.copy(content = "Fix my Gradle build"))
        assertEquals(0, repository.searchPastChats(listOf("migration"), null, 10).size)
        assertEquals(1, repository.searchPastChats(listOf("gradle"), null, 10).size)
    }

    /** Upgrading an existing install indexes the messages that were already there. */
    @Test
    fun migrationIndexesExistingMessages() = runBlocking {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_messages_fts_BEFORE_UPDATE")
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_messages_fts_BEFORE_DELETE")
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_messages_fts_AFTER_UPDATE")
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_messages_fts_AFTER_INSERT")
        db.execSQL("DROP TABLE IF EXISTS messages_fts")
        conversation("before", updatedAt = 100)
        message("before", MessageRole.USER, "Sourdough starter keeps dying", 1)

        MaterialChatDatabase.MIGRATION_22_23.migrate(db)

        assertEquals("before", repository.searchPastChats(listOf("sourdough"), null, 10).single().conversationId)
        conversation("after", updatedAt = 200)
        message("after", MessageRole.USER, "Sourdough hydration ratio", 2)
        assertEquals(2, repository.searchPastChats(listOf("sourdough"), null, 10).size)
    }

    private suspend fun conversation(
        id: String,
        updatedAt: Long,
        ephemeral: Boolean = false,
        archived: Boolean = false,
        parentId: String? = null
    ) {
        database.conversationDao().insert(
            ConversationEntity(
                id = id,
                title = id,
                providerId = null,
                modelName = "model",
                isEphemeral = ephemeral,
                isArchived = archived,
                parentId = parentId,
                createdAt = 1L,
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun message(conversationId: String, role: MessageRole, content: String, createdAt: Long) {
        // Inserted directly so the conversations' updated_at stays as set above.
        database.messageDao().insert(
            Message(conversationId = conversationId, role = role, content = content, createdAt = createdAt).toEntity()
        )
    }
}
