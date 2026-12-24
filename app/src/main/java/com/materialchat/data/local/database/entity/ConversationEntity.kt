package com.materialchat.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing a conversation with an AI assistant.
 *
 * This entity stores conversation metadata including the associated provider,
 * model, and timestamps. Messages are stored in a separate entity with a
 * foreign key reference to this entity.
 */
@Entity(
    tableName = "conversations",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["provider_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["parent_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["provider_id"]),
        Index(value = ["updated_at"]),
        Index(value = ["parent_id"]),
        Index(value = ["is_ephemeral"]),
        Index(value = ["is_archived"]),
        Index(value = ["archive_time"])
    ]
)
data class ConversationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "icon", defaultValue = "NULL")
    val icon: String? = null,

    @ColumnInfo(name = "provider_id")
    val providerId: String?,

    @ColumnInfo(name = "model_name")
    val modelName: String,

    @ColumnInfo(name = "is_ephemeral", defaultValue = "0")
    val isEphemeral: Boolean = false,

    @ColumnInfo(name = "is_archived", defaultValue = "0")
    val isArchived: Boolean = false,

    @ColumnInfo(name = "archive_time", defaultValue = "NULL")
    val archiveTime: Long? = null,

    @ColumnInfo(name = "parent_id", defaultValue = "NULL")
    val parentId: String? = null,

    @ColumnInfo(name = "branch_source_message_id", defaultValue = "NULL")
    val branchSourceMessageId: String? = null,

    @ColumnInfo(name = "memory_disabled", defaultValue = "0")
    val memoryDisabled: Boolean = false,

    @ColumnInfo(name = "is_pinned", defaultValue = "0")
    val isPinned: Boolean = false,

    @ColumnInfo(name = "summary", defaultValue = "NULL")
    val summary: String? = null,

    @ColumnInfo(name = "has_unread", defaultValue = "0")
    val hasUnread: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    // Unused since personas were removed; see MIGRATION_27_28 for why the column stays.
    @ColumnInfo(name = "persona_id", defaultValue = "NULL")
    val personaId: String? = null,

    @ColumnInfo(name = "title_generated_by_provider_id", defaultValue = "NULL")
    val titleGeneratedByProviderId: String? = null,

    @ColumnInfo(name = "title_generated_by_model", defaultValue = "NULL")
    val titleGeneratedByModel: String? = null,

    @ColumnInfo(name = "title_generated_at", defaultValue = "NULL")
    val titleGeneratedAt: Long? = null,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
