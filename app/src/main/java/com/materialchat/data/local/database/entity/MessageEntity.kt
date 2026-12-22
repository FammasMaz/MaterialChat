package com.materialchat.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing a single message in a conversation.
 *
 * This entity stores message content, role, and metadata. Messages are
 * automatically cascade deleted when their parent conversation is deleted.
 */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["conversation_id"]),
        Index(value = ["created_at"]),
        // Without it, "is anything streaming?" reads every message's text.
        Index(value = ["is_streaming", "conversation_id"])
    ]
)
data class MessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "conversation_id")
    val conversationId: String,

    @ColumnInfo(name = "role")
    val role: String,

    @ColumnInfo(name = "content")
    val content: String,

    @ColumnInfo(name = "thinking_content")
    val thinkingContent: String? = null,

    @ColumnInfo(name = "image_attachments")
    val imageAttachments: String? = null,

    @ColumnInfo(name = "is_streaming")
    val isStreaming: Boolean,

    @ColumnInfo(name = "thinking_duration_ms")
    val thinkingDurationMs: Long? = null,

    @ColumnInfo(name = "total_duration_ms")
    val totalDurationMs: Long? = null,

    @ColumnInfo(name = "first_token_latency_ms")
    val firstTokenLatencyMs: Long? = null,

    @ColumnInfo(name = "generated_token_count")
    val generatedTokenCount: Int? = null,

    @ColumnInfo(name = "model_name")
    val modelName: String? = null,

    @ColumnInfo(name = "fusion_metadata")
    val fusionMetadata: String? = null,

    @ColumnInfo(name = "web_search_metadata")
    val webSearchMetadata: String? = null,

    @ColumnInfo(name = "memory_metadata")
    val memoryMetadata: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
