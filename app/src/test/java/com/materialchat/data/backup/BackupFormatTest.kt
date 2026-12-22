package com.materialchat.data.backup

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Backup files made before v2.48 lack the newer fields and must still open. */
class BackupFormatTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `an old chat and message still decode`() {
        val chat = json.decodeFromString<BackupConversation>(
            """{"id":"c","title":"Lisbon","icon":null,"providerId":null,"modelName":"m","isArchived":false,
               "archiveTime":null,"parentId":null,"branchSourceMessageId":null,"createdAt":1,"personaId":null,"updatedAt":2}"""
        )
        assertEquals("Lisbon", chat.title)
        assertNull(chat.titleGeneratedByModel)

        val message = json.decodeFromString<BackupMessage>(
            """{"id":"m","conversationId":"c","role":"USER","content":"hi","thinkingContent":null,"imageAttachments":null,
               "thinkingDurationMs":null,"totalDurationMs":null,"modelName":null,"fusionMetadata":null,
               "webSearchMetadata":null,"createdAt":1}"""
        )
        assertEquals("hi", message.content)
        assertNull(message.generatedTokenCount)
    }
}
