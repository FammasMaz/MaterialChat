package com.materialchat.data.backup

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Older backup files lack newer fields, and list personas, which are gone. They must still open. */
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

    @Test
    fun `a file with personas still opens and keeps its chats`() {
        val payload = json.decodeFromString<BackupPayload>(
            """{"formatVersion":1,"databaseVersion":19,"appVersionName":"2.52.1","appVersionCode":1,"createdAtMillis":1,
               "providers":[],
               "personas":[{"id":"pirate","name":"Pirate","emoji":"P","description":"","systemPrompt":"Arr","expertiseTags":null,
                 "tone":"CASUAL","conversationStarters":null,"colorSeed":null,"isBuiltin":0,"createdAt":1,"updatedAt":1}],
               "conversations":[{"id":"c","title":"Treasure","icon":null,"providerId":null,"modelName":"m","isArchived":false,
                 "archiveTime":null,"parentId":null,"branchSourceMessageId":null,"createdAt":1,"personaId":"pirate","updatedAt":2}],
               "messages":[],"bookmarks":[]}"""
        )
        assertEquals("Treasure", payload.conversations.single().title)
    }
}
