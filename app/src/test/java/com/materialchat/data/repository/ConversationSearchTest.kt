package com.materialchat.data.repository

import android.content.Context
import com.materialchat.data.local.database.dao.ConversationDao
import com.materialchat.data.local.database.dao.MessageDao
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.database.entity.MessageEntity
import com.materialchat.domain.model.MatchType
import com.materialchat.domain.model.SearchQuery
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConversationSearchTest {

    private lateinit var conversationDao: ConversationDao
    private lateinit var messageDao: MessageDao
    private lateinit var repository: ConversationRepositoryImpl

    @Before
    fun setup() {
        conversationDao = mockk(relaxUnitFun = true)
        messageDao = mockk(relaxUnitFun = true)
        repository = ConversationRepositoryImpl(conversationDao, messageDao, mockk<Context>(relaxed = true))
        coEvery { messageDao.searchConversationIdsByContent(any(), any()) } returns emptyList()
    }

    @Test
    fun `title match reports BOTH when the query word appears past the first messages`() = runTest {
        val conversation = conversationEntity(id = "c1", title = "Lisbon trip")
        coEvery { conversationDao.searchConversationsByTitle("lisbon", 10) } returns listOf(conversation)
        coEvery { conversationDao.getConversationById("c1") } returns conversation
        // The match is the 25th message: it must still be found, not hidden by a 20-row cap.
        coEvery {
            messageDao.searchNonSystemMessagesForConversation("c1", "lisbon", limit = 3)
        } returns listOf(messageEntity(id = "m25", conversationId = "c1", content = "Lisbon hotel tips"))

        val results = repository.searchConversations(SearchQuery(text = "lisbon"))

        assertEquals(1, results.size)
        assertEquals(MatchType.BOTH, results.single().matchType)
        assertEquals(listOf("m25"), results.single().matchingMessages.map { it.message.id })
        assertTrue(results.single().matchingMessages.single().contextSnippet.contains("Lisbon"))
        coVerify(exactly = 0) { messageDao.getNonSystemMessagesForConversation(any(), any()) }
    }

    @Test
    fun `title match without any matching message reports TITLE`() = runTest {
        val conversation = conversationEntity(id = "c2", title = "Lisbon trip")
        coEvery { conversationDao.searchConversationsByTitle("lisbon", 10) } returns listOf(conversation)
        coEvery { conversationDao.getConversationById("c2") } returns conversation
        coEvery {
            messageDao.searchNonSystemMessagesForConversation("c2", "lisbon", limit = 3)
        } returns emptyList()

        val results = repository.searchConversations(SearchQuery(text = "lisbon"))

        assertEquals(MatchType.TITLE, results.single().matchType)
        assertTrue(results.single().matchingMessages.isEmpty())
    }

    @Test
    fun `a save that changes nothing in the lists is not passed on`() = runTest {
        // Room re-runs both queries for every saved message, with a new but equal list each time.
        fun reruns() = flow { repeat(3) { emit(listOf(conversationEntity(id = "c1", title = "Lisbon trip"))) } }
        every { conversationDao.getAllConversations() } returns reruns()
        every { conversationDao.getArchivedConversations() } returns reruns()

        assertEquals(1, repository.observeConversations().toList().size)
        assertEquals(1, repository.observeArchivedConversations().toList().size)
    }

    private fun conversationEntity(id: String, title: String) = ConversationEntity(
        id = id,
        title = title,
        providerId = "p",
        modelName = "m",
        createdAt = 1L,
        updatedAt = 1L
    )

    private fun messageEntity(id: String, conversationId: String, content: String) = MessageEntity(
        id = id,
        conversationId = conversationId,
        role = "USER",
        content = content,
        isStreaming = false,
        createdAt = 1L
    )
}
