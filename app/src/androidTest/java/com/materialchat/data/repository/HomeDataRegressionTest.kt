package com.materialchat.data.repository

import android.database.sqlite.SQLiteDatabase
import android.os.Build
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.backup.BackupRepository
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.database.entity.MessageEntity
import com.materialchat.domain.model.Bookmark
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.SearchQuery
import com.materialchat.domain.usecase.BranchConversationUseCase
import com.materialchat.domain.usecase.ChatLabelLine
import com.materialchat.domain.usecase.applyChatLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The home page's data rules against a real database, and the upgrades that lead to it. */
@RunWith(AndroidJUnit4::class)
class HomeDataRegressionTest {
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
        context.deleteDatabase(FILE)
    }

    private suspend fun chat(id: String, title: String = id, updatedAt: Long = 1, parentId: String? = null) =
        database.conversationDao().insert(
            ConversationEntity(
                id = id, title = title, providerId = null, modelName = "m", parentId = parentId,
                createdAt = 1, updatedAt = updatedAt
            )
        )

    private suspend fun message(chatId: String, id: String, content: String, at: Long = 1) =
        database.messageDao().insert(
            MessageEntity(id = id, conversationId = chatId, role = "USER", content = content, isStreaming = false, createdAt = at)
        )

    private suspend fun updatedAt(id: String) = database.conversationDao().getConversationById(id)!!.updatedAt

    @Test
    fun automaticTitlesOnlyNameUntitledChats() = runBlocking {
        chat("new", title = "New Chat")
        chat("branch", title = "New Branch")
        assertTrue(repository.nameUntitledConversation("new", "Trip to Lisbon", "x"))
        assertTrue(repository.nameUntitledConversation("branch", "Trip to Porto"))

        repository.updateConversationTitle("new", "My own name")
        assertFalse(repository.nameUntitledConversation("new", "Late automatic title"))
        assertEquals("My own name", repository.getConversation("new")!!.title)

        chat("blank", title = "New Chat")
        assertFalse(repository.nameUntitledConversation("blank", " "))
        assertEquals("New Chat", repository.getConversation("blank")!!.title)
    }

    @Test
    fun archivingRestoringAndRenamingKeepTheDate() = runBlocking {
        chat("parent", updatedAt = 10)
        chat("child", updatedAt = 20, parentId = "parent")
        repository.archiveConversation("parent")
        assertTrue(repository.getConversation("child")!!.isArchived)
        repository.unarchiveConversation("parent")
        repository.updateConversationTitle("parent", "Renamed")
        repository.updateConversationTitleAndIcon("child", "Renamed too", null)

        assertEquals(10L, updatedAt("parent"))
        assertEquals(20L, updatedAt("child"))
        assertNull(database.conversationDao().getConversationById("parent")!!.archiveTime)
    }

    @Test
    fun aChatIsSummedUpByItsFirstQuestionUntilItsAnswerNamesIt() = runBlocking {
        chat("c", title = "New Chat", updatedAt = 5)
        chat("branch", title = "New Branch", parentId = "c")
        suspend fun ask(chatId: String, text: String) =
            repository.addMessage(Message(conversationId = chatId, role = MessageRole.USER, content = text))
        ask("c", "> quoted text\n\nWhich car\ninsurance?")
        ask("c", "And in winter?")
        ask("branch", "Copied from the first chat")
        assertEquals("Which car insurance?", repository.getConversation("c")!!.summary)
        assertNull(repository.getConversation("branch")!!.summary)

        val asked = updatedAt("c")
        val answer = ChatLabelLine.parse("The **first** one.\n\n[[chat: 🚗 | Car insurance | Comparing two offers]]")
        assertEquals("The **first** one.", answer.content)
        repository.applyChatLabel(repository.getConversation("c")!!, answer.label!!, "namer")
        repository.setConversationUnread("c", true)

        val named = repository.getConversation("c")!!
        assertEquals(listOf("Car insurance", "🚗", "Comparing two offers", "namer"), listOf(named.title, named.icon, named.summary, named.titleGeneratedByModel))
        assertTrue(named.hasUnread)
        assertEquals("none of this is activity", asked, named.updatedAt)
        repository.setConversationUnread("c", false)
        assertFalse(repository.getConversation("c")!!.hasUnread)
    }

    @Test
    fun aNameTypedByHandIsNotCreditedToAModel() = runBlocking {
        chat("c")
        repository.updateConversationTitleGenerationMetadata("c", "p", "titler", 3)
        repository.updateConversationTitle("c", "My own name")

        val renamed = repository.getConversation("c")!!
        assertEquals("My own name", renamed.title)
        assertNull(renamed.titleGeneratedByProviderId)
        assertNull(renamed.titleGeneratedByModel)
        assertNull(renamed.titleGeneratedAt)
    }

    @Test
    fun undoingARestoreKeepsTheArchiveDate() = runBlocking {
        chat("parent")
        chat("child", parentId = "parent")
        repository.archiveConversation("parent", archiveTime = 42)
        repository.unarchiveConversation("child")
        repository.archiveConversation("child", archiveTime = 42)

        assertEquals(42L, repository.getConversation("parent")!!.archiveTime)
        assertEquals(42L, repository.getConversation("child")!!.archiveTime)
    }

    @Test
    fun chatsNeverWrittenInAreNotFound() = runBlocking {
        for (i in 1..12) chat("blank$i", title = "New Chat", updatedAt = 100L + i)
        chat("accents", title = "Nouveau chat à Paris", updatedAt = 200)
        chat("real", title = "Chat about Lisbon à pied")
        message("real", "m", "hello")

        assertEquals(listOf("real"), repository.searchConversations(SearchQuery("chat")).map { it.conversation.id })
        assertEquals(listOf("real"), repository.searchConversations(SearchQuery("à p")).map { it.conversation.id })
    }

    @Test
    fun aTagFilterShowsOnlyThatTag() = runBlocking {
        chat("c")
        message("c", "m", "hello")
        val bookmarks = BookmarkRepositoryImpl(database.bookmarkDao())
        for ((id, tag) in listOf("a" to "ai", "b" to "email")) {
            bookmarks.addBookmark(Bookmark(id = id, messageId = "m", conversationId = "c", tags = listOf(tag)))
        }
        assertEquals(listOf("a"), bookmarks.observeBookmarksByTag("ai").first().map { it.id })
    }

    @Test
    fun oneChatFullOfMatchesDoesNotHideTheOthers() = runBlocking {
        chat("busy")
        chat("quiet")
        message("quiet", "q", "a needle long ago", at = 1)
        for (i in 1..60) message("busy", "b$i", "needle $i", at = 100L + i)

        val results = repository.searchConversations(SearchQuery("needle"))
        assertEquals(listOf("busy", "quiet"), results.map { it.conversation.id })
        assertEquals(3, results.first().matchingMessages.size)
    }

    @Test
    fun searchIgnoresCaseBeyondAscii() = runBlocking {
        chat("title", title = "École de Paris")
        message("title", "t", "Bonjour")
        chat("content")
        message("content", "m", "Une ÉCOLE en ville")
        val results = repository.searchConversations(SearchQuery("école"))
        assertEquals(setOf("title", "content"), results.map { it.conversation.id }.toSet())
    }

    @Test
    fun aBranchKeepsEverythingKnownAboutItsMessages() = runBlocking {
        database.conversationDao().insert(
            ConversationEntity(id = "source", title = "Source", providerId = null, modelName = "m", createdAt = 1, updatedAt = 1)
        )
        val original = MessageEntity(
            id = "a", conversationId = "source", role = "ASSISTANT", content = "Found it", isStreaming = false,
            webSearchMetadata = "sources", fusionMetadata = "fusion", memoryMetadata = "memory",
            totalDurationMs = 5, firstTokenLatencyMs = 2, generatedTokenCount = 9, createdAt = 1
        )
        database.messageDao().insert(original)

        val branchId = BranchConversationUseCase(repository)("source", "a")

        val copy = database.messageDao().getMessagesForConversationOnce(branchId).single()
        assertEquals(original, copy.copy(id = "a", conversationId = "source"))
    }

    @Test
    fun aBackupKeepsTitleAndTimingDetails() = runBlocking {
        val saved = ConversationEntity(
            id = "c", title = "Lisbon", providerId = null, modelName = "m", titleGeneratedByProviderId = "p",
            titleGeneratedByModel = "titler", titleGeneratedAt = 3, summary = "Four days in March", createdAt = 1, updatedAt = 2
        )
        val answer = MessageEntity(
            id = "a", conversationId = "c", role = "ASSISTANT", content = "Hi", isStreaming = false,
            firstTokenLatencyMs = 4, generatedTokenCount = 5, createdAt = 1
        )
        database.conversationDao().insert(saved)
        database.messageDao().insert(answer)
        // Saved before chats had summaries.
        chat("older")
        message("older", "q", "What is\nKotlin?")
        val backups = BackupRepository(
            database, database.providerDao(), database.conversationDao(), database.messageDao(),
            database.bookmarkDao(), database.memoryDao(), Json { ignoreUnknownKeys = true }, Dispatchers.IO
        )

        val file = backups.createEncryptedBackup("correct horse").bytes
        repository.deleteConversation("c")
        repository.deleteConversation("older")
        backups.restoreEncryptedBackup(file, "correct horse")

        assertEquals(saved, database.conversationDao().getConversationById("c"))
        assertEquals(answer, database.messageDao().getMessageById("a"))
        assertEquals("What is Kotlin?", repository.getConversation("older")!!.summary)
    }

    // ---- Upgrades. Room compares the result with the declared schema and throws if they differ. ----

    private fun openFile() = Room.databaseBuilder(context, MaterialChatDatabase::class.java, FILE)
        .addMigrations(*MaterialChatDatabase.MIGRATIONS)
        .build()

    @Test
    fun updateFromThePreviousVersionShowsTheFirstQuestionOfEachChat() {
        // Turning a current database back into the previous version needs ALTER TABLE DROP COLUMN.
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        context.deleteDatabase(FILE)
        openFile().run {
            runBlocking {
                fun chat(id: String, parentId: String? = null) =
                    ConversationEntity(id = id, title = id, providerId = null, modelName = "m", parentId = parentId, createdAt = 1, updatedAt = 1)
                fun message(id: String, chatId: String, role: String, content: String, at: Long) =
                    MessageEntity(id = id, conversationId = chatId, role = role, content = content, isStreaming = false, createdAt = at)
                conversationDao().insertAll(listOf(chat("c"), chat("branch", parentId = "c"), chat("picture")))
                messageDao().insertAll(
                    listOf(
                        message("1", "c", "USER", "Which car\ninsurance?", 1),
                        message("2", "c", "ASSISTANT", "The first one", 2),
                        message("3", "c", "USER", "Why?", 3),
                        message("4", "branch", "USER", "Which car\ninsurance?", 1),
                        message("5", "picture", "USER", "", 1)
                    )
                )
            }
            close()
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(FILE).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("ALTER TABLE conversations DROP COLUMN summary")
            it.execSQL("ALTER TABLE conversations DROP COLUMN has_unread")
            it.version = 26
        }

        val upgraded = openFile()
        try {
            val summaries = runBlocking {
                listOf("c", "branch", "picture").map { upgraded.conversationDao().getConversationById(it)!!.summary }
            }
            assertEquals(listOf("Which car insurance?", null, null), summaries)
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun theUpdateThatRemovesPersonasKeepsTheirChats() {
        context.deleteDatabase(FILE)
        openFile().run {
            runBlocking {
                conversationDao().insertAll(
                    listOf(
                        ConversationEntity(id = "c", title = "Treasure", providerId = null, modelName = "m", personaId = "pirate", createdAt = 1, updatedAt = 1),
                        ConversationEntity(id = "plain", title = "Plain", providerId = null, modelName = "m", createdAt = 1, updatedAt = 1)
                    )
                )
                messageDao().insertAll(
                    listOf("c", "plain").map {
                        MessageEntity(id = "in $it", conversationId = it, role = "USER", content = "Where is it?", isStreaming = false, createdAt = 1)
                    }
                )
            }
            close()
        }
        // Version 27 differs only in the table that is dropped.
        SQLiteDatabase.openDatabase(context.getDatabasePath(FILE).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("CREATE TABLE personas (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            it.execSQL("INSERT INTO personas VALUES ('pirate', 'Pirate')")
            it.version = 27
        }

        val upgraded = openFile()
        try {
            runBlocking {
                for ((id, title) in listOf("c" to "Treasure", "plain" to "Plain")) {
                    assertEquals(title, upgraded.conversationDao().getConversationById(id)!!.title)
                    assertEquals("Where is it?", upgraded.messageDao().getMessagesForConversationOnce(id).single().content)
                }
            }
            upgraded.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE name = 'personas'").use {
                assertEquals("the personas table is gone", 0, it.count)
            }
        } finally {
            upgraded.close()
        }
    }

    /** v1.4.9 and older had database version 4; every later version crashed on opening it. */
    @Test
    fun updateFromDatabaseVersionFourOpensAndDeletesBranchesWithTheirChat() {
        context.deleteDatabase(FILE)
        context.getDatabasePath(FILE).parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(FILE), null).use { db ->
            VERSION_FOUR.forEach(db::execSQL)
            db.execSQL("INSERT INTO conversations VALUES ('old', 'Old chat', NULL, NULL, 'm', 1, 1)")
            db.execSQL("INSERT INTO messages VALUES ('m', 'old', 'USER', 'hello', NULL, NULL, 0, 1)")
            db.version = 4
        }

        val upgraded = openFile()
        try {
            runBlocking {
                val old = upgraded.conversationDao().getConversationById("old")!!
                assertEquals("Old chat", old.title)
                assertEquals("hello", old.summary)
                assertFalse(old.hasUnread)
                val plan = upgraded.openHelper.readableDatabase
                    .query("EXPLAIN QUERY PLAN SELECT DISTINCT conversation_id FROM messages WHERE is_streaming = 1")
                    .use { it.moveToFirst(); it.getString(it.getColumnIndexOrThrow("detail")) }
                assertTrue(plan, "index_messages_is_streaming_conversation_id" in plan)
                assertEquals("hello", upgraded.messageDao().getMessageById("m")!!.content)
                upgraded.conversationDao().insert(
                    ConversationEntity(id = "branch", title = "Branch", providerId = null, modelName = "m", parentId = "old", createdAt = 1, updatedAt = 1)
                )
                upgraded.conversationDao().deleteById("old")
                assertNull(upgraded.conversationDao().getConversationById("branch"))
            }
        } finally {
            upgraded.close()
        }
    }

    private companion object {
        const val FILE = "home-upgrade-test.db"

        /** The tables as Room created them for v1.4.9. */
        val VERSION_FOUR = listOf(
            "CREATE TABLE `providers` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `base_url` TEXT NOT NULL, `default_model` TEXT NOT NULL, `requires_api_key` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE `conversations` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `icon` TEXT DEFAULT NULL, `provider_id` TEXT, `model_name` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`provider_id`) REFERENCES `providers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
            "CREATE INDEX `index_conversations_provider_id` ON `conversations` (`provider_id`)",
            "CREATE INDEX `index_conversations_updated_at` ON `conversations` (`updated_at`)",
            "CREATE TABLE `messages` (`id` TEXT NOT NULL, `conversation_id` TEXT NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `thinking_content` TEXT, `image_attachments` TEXT, `is_streaming` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`conversation_id`) REFERENCES `conversations`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX `index_messages_conversation_id` ON `messages` (`conversation_id`)",
            "CREATE INDEX `index_messages_created_at` ON `messages` (`created_at`)"
        )
    }
}
