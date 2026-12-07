package com.materialchat.domain.usecase

import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionCheckDetectorTest {

    @Test
    fun `typical model check-ins are checks`() {
        listOf(
            "up", "u up", "u up?", "you up", "you up?", "are you up", "are you up?", "r u up",
            "UP??", "upppp", "you there?", "are you there", "hello?", "hellooo", "hi", "hey",
            "heyyy", "yo", "sup", "what's up", "whats up", "test", "testing", "testing 123",
            "test test", "ping", "is this working?", "are you working", "you alive?", "hello there",
            "?", "👋", "you awake", "anyone there?", "still up?"
        ).forEach { text ->
            assertEquals("'$text' should be a check", ConnectionCheckDetector.Kind.CHECK, ConnectionCheckDetector.classify(text))
        }
    }

    @Test
    fun `acknowledgements are acks`() {
        listOf("ok", "okay", "thanks", "thank you", "cool", "nice", "ty", "great").forEach { text ->
            assertEquals("'$text' should be an ack", ConnectionCheckDetector.Kind.ACK, ConnectionCheckDetector.classify(text))
        }
    }

    @Test
    fun `real requests are not checks`() {
        listOf(
            "hi, can you help me with my resume?",
            "is the server up",
            "are you working on the report",
            "hey what's the capital of France",
            "test my regex: ^a+$",
            "how are you",
            "write a haiku",
            "",
            "   ",
            "up up up up up up up up up up up up up up up up up up up up up up up up up up",
        ).forEach { text ->
            assertEquals("'$text' should not be a check", ConnectionCheckDetector.Kind.OTHER, ConnectionCheckDetector.classify(text))
        }
    }

    @Test
    fun `conversation of checks and acks qualifies`() {
        assertTrue(ConnectionCheckDetector.isConnectionCheckConversation(chat("u up?", "ok thanks")))
        assertTrue(ConnectionCheckDetector.isConnectionCheckConversation(chat("hello?", "you there", "test")))
    }

    @Test
    fun `conversation with a real message does not qualify`() {
        assertFalse(ConnectionCheckDetector.isConnectionCheckConversation(chat("u up?", "explain quicksort")))
        assertFalse(ConnectionCheckDetector.isConnectionCheckConversation(chat("hey", "what should I cook tonight")))
    }

    @Test
    fun `ack-only, too many turns, or attachments do not qualify`() {
        assertFalse(ConnectionCheckDetector.isConnectionCheckConversation(chat("ok", "thanks")))
        assertFalse(ConnectionCheckDetector.isConnectionCheckConversation(chat("up", "up", "up", "up", "up")))
        val withImage = listOf(
            Message(conversationId = "c", role = MessageRole.USER, content = "test", attachments = listOf(mockk<Attachment>()))
        )
        assertFalse(ConnectionCheckDetector.isConnectionCheckConversation(withImage))
        assertFalse(ConnectionCheckDetector.isConnectionCheckConversation(emptyList()))
    }

    private fun chat(vararg userTexts: String): List<Message> = userTexts.flatMap { text ->
        listOf(
            Message(conversationId = "c", role = MessageRole.USER, content = text),
            Message(conversationId = "c", role = MessageRole.ASSISTANT, content = "Yes, I'm here.")
        )
    }
}
