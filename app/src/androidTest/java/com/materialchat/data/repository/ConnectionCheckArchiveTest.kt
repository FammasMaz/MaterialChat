package com.materialchat.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.usecase.AutoArchiveConnectionChecksUseCase
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "u up?" / "test" chats sent only to check a model is responding must leave the main list
 * (archived, never deleted) through the real Room queries, while real chats, branched threads,
 * temporary chats and unanswered checks stay put.
 */
@RunWith(AndroidJUnit4::class)
class ConnectionCheckArchiveTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: MaterialChatDatabase
    private lateinit var repository: ConversationRepositoryImpl
    private lateinit var useCase: AutoArchiveConnectionChecksUseCase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, MaterialChatDatabase::class.java).build()
        repository = ConversationRepositoryImpl(database.conversationDao(), database.messageDao(), context)
        val preferences = mockk<AppPreferences>(relaxed = true)
        every { preferences.autoArchiveConnectionChecks } returns flowOf(true)
        every { preferences.connectionCheckSweepDone } returns flowOf(false)
        useCase = AutoArchiveConnectionChecksUseCase(repository, preferences)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sweepArchivesOnlyAnsweredCheckChats() = runBlocking {
        chat("check", "u up?" to "Yes, I'm here.")
        chat("checkAck", "hello?" to "Hi!", "ok thanks" to "Anytime.")
        chat("real", "explain quicksort" to "Quicksort is…")
        chat("mixed", "hey" to "Hi!", "what should I cook tonight" to "Try…")
        chat("unanswered", "test" to null)
        chat("temporary", "you up" to "Yes", ephemeral = true)
        chat("root", "test" to "Working.")
        chat("branch", "test" to "Working.", parentId = "root")

        assertEquals(2, useCase.sweepExisting())

        val archived = database.conversationDao().getArchivedConversations().first().map { it.id }.toSet()
        assertEquals(setOf("check", "checkAck"), archived)
        val active = database.conversationDao().getAllConversationsOnce().map { it.id }.toSet()
        assertTrue(active.containsAll(listOf("real", "mixed", "unanswered", "root")))
    }

    @Test
    fun replyArchivesAndARealFollowUpUnarchives() = runBlocking {
        chat("c", "are you up?" to "Yep.")
        assertTrue(useCase.onReplyCompleted("c"))
        assertTrue(repository.getConversation("c")!!.isArchived)

        addMessage("c", MessageRole.USER, "thanks")
        assertFalse(useCase.onUserMessageSaved("c"))
        assertTrue(repository.getConversation("c")!!.isArchived)

        addMessage("c", MessageRole.USER, "now help me write a cover letter")
        assertTrue(useCase.onUserMessageSaved("c"))
        assertFalse(repository.getConversation("c")!!.isArchived)
    }

    private suspend fun chat(
        id: String,
        vararg exchanges: Pair<String, String?>,
        ephemeral: Boolean = false,
        parentId: String? = null
    ) {
        database.conversationDao().insert(
            ConversationEntity(
                id = id,
                title = id,
                providerId = null,
                modelName = "model",
                isEphemeral = ephemeral,
                parentId = parentId,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        exchanges.forEach { (user, reply) ->
            addMessage(id, MessageRole.USER, user)
            if (reply != null) addMessage(id, MessageRole.ASSISTANT, reply)
        }
    }

    private suspend fun addMessage(conversationId: String, role: MessageRole, content: String) {
        repository.addMessage(Message(conversationId = conversationId, role = role, content = content))
    }
}
