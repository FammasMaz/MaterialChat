package com.materialchat.domain.usecase

import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.PastChatExcerpt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PastChatSearchTest {

    private fun hit(chat: String, text: String, at: Long = 1_764_547_200_000L, role: MessageRole = MessageRole.USER) =
        PastChatExcerpt(chat, "Title $chat", null, role, at, text)

    @Test
    fun `terms drop everyday and question words`() {
        assertEquals(listOf("lisbon", "trip", "sister"), PastChatSearch.terms("What did we say about the Lisbon trip with my sister?"))
        assertTrue(PastChatSearch.terms("can you help me with this please").isEmpty())
    }

    @Test
    fun `a chat needs two topic words, or one distinctive word for short messages`() {
        val terms = PastChatSearch.terms("sourdough starter smells weird")
        val ranked = PastChatSearch.rank(
            listOf(
                hit("both", "my sourdough starter is bubbling"),
                hit("one", "the starter motor on my car"),
                hit("other", "weird bug in compose")
            ),
            terms
        )
        assertEquals(listOf("both"), ranked.map { it.conversationId })
        assertEquals(listOf("trip"), PastChatSearch.rank(listOf(hit("trip", "Lisbon plans")), PastChatSearch.terms("Lisbon?")).map { it.conversationId })
        assertTrue(PastChatSearch.rank(listOf(hit("x", "the car was red")), PastChatSearch.terms("car?")).isEmpty())
    }

    @Test
    fun `word starts only, ranked by matched words then recency, secrets dropped`() {
        val terms = PastChatSearch.terms("kotlin coroutine flow")
        val ranked = PastChatSearch.rank(
            listOf(
                hit("partial", "kotlinx is not kotlin? coroutine", at = 3),
                hit("all", "kotlin coroutine flow operators", at = 1),
                hit("secret", "kotlin coroutine api key: sk-abcdefghijklmnopqrstuvwx", at = 9),
                hit("inside", "notkotlin xcoroutine", at = 5)
            ),
            terms
        )
        assertEquals(listOf("all", "partial"), ranked.map { it.conversationId })
    }

    @Test
    fun `block labels chats and caps excerpt length`() {
        val match = PastChatSearch.rank(listOf(hit("a", "lisbon march " + "x".repeat(600))), listOf("lisbon", "march")).single()
        val block = PastChatSearch.block(listOf(7 to match))!!
        assertTrue(block.startsWith("- [c7] "))
        assertTrue(block.length < 400)
    }
}
