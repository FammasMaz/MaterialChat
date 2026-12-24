package com.materialchat.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.materialchat.data.local.database.dao.ArenaDao
import com.materialchat.data.local.database.dao.BookmarkDao
import com.materialchat.data.local.database.dao.ConversationDao
import com.materialchat.data.local.database.dao.FILL_MISSING_SUMMARIES
import com.materialchat.data.local.database.dao.MessageDao
import com.materialchat.data.local.database.dao.MemoryDao
import com.materialchat.data.local.database.dao.ProviderDao
import com.materialchat.data.local.database.dao.WorkflowDao
import com.materialchat.data.local.database.entity.ArenaBattleEntity
import com.materialchat.data.local.database.entity.ArenaContenderEntity
import com.materialchat.data.local.database.entity.BookmarkEntity
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.database.entity.MessageEntity
import com.materialchat.data.local.database.entity.MemoryEntity
import com.materialchat.data.local.database.entity.MemorySnippetEntity
import com.materialchat.data.local.database.entity.MessageFtsEntity
import com.materialchat.data.local.database.entity.ModelRatingEntity
import com.materialchat.data.local.database.entity.ProviderEntity
import com.materialchat.data.local.database.entity.WorkflowEntity
import com.materialchat.data.local.database.entity.WorkflowStepEntity

/**
 * Room database for MaterialChat application.
 *
 * This database stores all local data including:
 * - Provider configurations (API endpoints, settings)
 * - Conversations (chat sessions)
 * - Messages (individual chat messages with optional image attachments)
 * - Arena battles and model ELO ratings
 * - Message bookmarks for the knowledge base
 *
 * Note: API keys are NOT stored in this database. They are stored separately
 * in encrypted storage using Google Tink (see EncryptedPreferences).
 */
@Database(
    entities = [
        ProviderEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        ArenaBattleEntity::class,
        ArenaContenderEntity::class,
        ModelRatingEntity::class,
        BookmarkEntity::class,
        WorkflowEntity::class,
        WorkflowStepEntity::class,
        MemoryEntity::class,
        MemorySnippetEntity::class,
        MessageFtsEntity::class
    ],
    version = 28,
    exportSchema = true
)
abstract class MaterialChatDatabase : RoomDatabase() {

    /**
     * DAO for provider operations.
     */
    abstract fun providerDao(): ProviderDao

    /**
     * DAO for conversation operations.
     */
    abstract fun conversationDao(): ConversationDao

    /**
     * DAO for message operations.
     */
    abstract fun messageDao(): MessageDao

    /**
     * DAO for passive memory operations.
     */
    abstract fun memoryDao(): MemoryDao

    /**
     * DAO for arena battle and model rating operations.
     */
    abstract fun arenaDao(): ArenaDao

    /**
     * DAO for bookmark operations.
     */
    abstract fun bookmarkDao(): BookmarkDao

    /**
     * DAO for workflow operations.
     */
    abstract fun workflowDao(): WorkflowDao

    companion object {
        private const val DATABASE_NAME = "materialchat.db"

        @Volatile
        private var INSTANCE: MaterialChatDatabase? = null

        /**
         * Migration from version 2 to 3: Add icon column to conversations table.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN icon TEXT DEFAULT NULL")
            }
        }

        /**
         * Migration from version 3 to 4: Add image_attachments column to messages table.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN image_attachments TEXT DEFAULT NULL")
            }
        }

        /**
         * Migration from version 4 to 5: Add parent_id column for conversation branching.
         * The REFERENCES clause is required: the entity declares this foreign key, no later
         * migration rebuilds the table, and Room refuses to open a database without it.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN parent_id TEXT DEFAULT NULL REFERENCES conversations(id) ON DELETE CASCADE")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_parent_id ON conversations(parent_id)")
            }
        }

        /**
         * Migration from version 20 to 21: Add generation metrics columns.
         */
    /**
     * Full-text index over all message text (messages_fts) for searching every past chat.
     * The statements are exactly the ones Room generates for [MessageFtsEntity], so the opened
     * database validates; 'rebuild' indexes the messages that already exist.
     */
    internal val MIGRATION_22_23 = object : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `messages_fts` USING FTS4(`content` TEXT NOT NULL, tokenize=unicode61, content=`messages`)")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_messages_fts_BEFORE_UPDATE BEFORE UPDATE ON `messages` BEGIN DELETE FROM `messages_fts` WHERE `docid`=OLD.`rowid`; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_messages_fts_BEFORE_DELETE BEFORE DELETE ON `messages` BEGIN DELETE FROM `messages_fts` WHERE `docid`=OLD.`rowid`; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_messages_fts_AFTER_UPDATE AFTER UPDATE ON `messages` BEGIN INSERT INTO `messages_fts`(`docid`, `content`) VALUES (NEW.`rowid`, NEW.`content`); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_messages_fts_AFTER_INSERT AFTER INSERT ON `messages` BEGIN INSERT INTO `messages_fts`(`docid`, `content`) VALUES (NEW.`rowid`, NEW.`content`); END")
            db.execSQL("INSERT INTO `messages_fts`(`messages_fts`) VALUES ('rebuild')")
        }
    }

    /**
     * Personas are gone. `conversations.persona_id` stays as an unused column: dropping it means
     * rebuilding the table, and on old Android that can delete the messages of every chat.
     */
    internal val MIGRATION_27_28 = object : Migration(27, 28) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS personas")
        }
    }

    /**
     * The line under each chat title, and the mark for an answer nobody has seen yet. Older chats
     * show what was asked first in them.
     */
    internal val MIGRATION_26_27 = object : Migration(26, 27) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN summary TEXT DEFAULT NULL")
            db.execSQL("ALTER TABLE conversations ADD COLUMN has_unread INTEGER NOT NULL DEFAULT 0")
            db.execSQL(FILL_MISSING_SUMMARIES)
        }
    }

    /** Finds streaming messages without reading every message's text (startup, home list). */
    internal val MIGRATION_25_26 = object : Migration(25, 26) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_is_streaming_conversation_id` ON `messages` (`is_streaming`, `conversation_id`)")
        }
    }

    /** Pinned chats. */
    internal val MIGRATION_24_25 = object : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** Per-chat "without memory" flag (long-press New chat). */
    internal val MIGRATION_23_24 = object : Migration(23, 24) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN memory_disabled INTEGER NOT NULL DEFAULT 0")
        }
    }

    private val MIGRATION_21_22 = object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS arena_contenders (
                    id TEXT NOT NULL PRIMARY KEY,
                    battle_id TEXT NOT NULL,
                    slot INTEGER NOT NULL,
                    model_name TEXT NOT NULL,
                    provider_id TEXT,
                    response TEXT NOT NULL,
                    thinking_content TEXT,
                    duration_ms INTEGER,
                    FOREIGN KEY(battle_id) REFERENCES arena_battles(id) ON DELETE CASCADE
                )"""
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_arena_contenders_battle_id ON arena_contenders(battle_id)")
            // Backfill legacy two-model battles into slots 0/1.
            db.execSQL(
                """INSERT INTO arena_contenders (id, battle_id, slot, model_name, provider_id, response, thinking_content, duration_ms)
                   SELECT left_model_name || '-0-' || id, id, 0, left_model_name, left_provider_id, left_response, left_thinking_content, left_duration_ms FROM arena_battles"""
            )
            db.execSQL(
                """INSERT INTO arena_contenders (id, battle_id, slot, model_name, provider_id, response, thinking_content, duration_ms)
                   SELECT right_model_name || '-1-' || id, id, 1, right_model_name, right_provider_id, right_response, right_thinking_content, right_duration_ms FROM arena_battles"""
            )
        }
    }

        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN first_token_latency_ms INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN generated_token_count INTEGER DEFAULT NULL")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN thinking_duration_ms INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE messages ADD COLUMN total_duration_ms INTEGER DEFAULT NULL")
            }
        }

        /**
         * Migration from version 6 to 7: Add model_name to messages and branch_source_message_id to conversations.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN model_name TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE conversations ADD COLUMN branch_source_message_id TEXT DEFAULT NULL")
            }
        }

        /**
         * Migration from version 7 to 8: Add arena battles, model ratings, personas, bookmarks,
         * persona_id on conversations, and fusion_metadata on messages.
         */
        /**
         * Migration from version 8 to 9: Add workflows and workflow_steps tables.
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS workflows (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL DEFAULT '',
                        icon TEXT NOT NULL DEFAULT '🔗',
                        is_template INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                """)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS workflow_steps (
                        id TEXT NOT NULL PRIMARY KEY,
                        workflow_id TEXT NOT NULL,
                        step_order INTEGER NOT NULL,
                        prompt_template TEXT NOT NULL,
                        model_name TEXT DEFAULT NULL,
                        provider_id TEXT DEFAULT NULL,
                        system_prompt TEXT DEFAULT NULL,
                        FOREIGN KEY (workflow_id) REFERENCES workflows(id) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_workflow_steps_workflow_id ON workflow_steps(workflow_id)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Arena battles table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS arena_battles (
                        id TEXT NOT NULL PRIMARY KEY,
                        prompt TEXT NOT NULL,
                        left_model_name TEXT NOT NULL,
                        left_provider_id TEXT,
                        left_response TEXT NOT NULL,
                        right_model_name TEXT NOT NULL,
                        right_provider_id TEXT,
                        right_response TEXT NOT NULL,
                        winner TEXT,
                        left_thinking_content TEXT,
                        right_thinking_content TEXT,
                        left_duration_ms INTEGER,
                        right_duration_ms INTEGER,
                        created_at INTEGER NOT NULL
                    )
                """)

                // Model ratings table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS model_ratings (
                        model_name TEXT NOT NULL PRIMARY KEY,
                        elo_rating REAL NOT NULL DEFAULT 1500.0,
                        wins INTEGER NOT NULL DEFAULT 0,
                        losses INTEGER NOT NULL DEFAULT 0,
                        ties INTEGER NOT NULL DEFAULT 0,
                        total_battles INTEGER NOT NULL DEFAULT 0,
                        last_battle_at INTEGER
                    )
                """)

                // Personas table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS personas (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        emoji TEXT NOT NULL DEFAULT '🤖',
                        description TEXT NOT NULL DEFAULT '',
                        system_prompt TEXT NOT NULL,
                        expertise_tags TEXT,
                        tone TEXT NOT NULL DEFAULT 'balanced',
                        conversation_starters TEXT,
                        color_seed INTEGER,
                        is_builtin INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                """)

                // Add persona_id to conversations
                db.execSQL("ALTER TABLE conversations ADD COLUMN persona_id TEXT DEFAULT NULL")

                // Bookmarks table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bookmarks (
                        id TEXT NOT NULL PRIMARY KEY,
                        message_id TEXT NOT NULL,
                        conversation_id TEXT NOT NULL,
                        tags TEXT,
                        note TEXT,
                        category TEXT NOT NULL DEFAULT 'general',
                        created_at INTEGER NOT NULL,
                        FOREIGN KEY (message_id) REFERENCES messages(id) ON DELETE CASCADE,
                        FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_message_id ON bookmarks(message_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_conversation_id ON bookmarks(conversation_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_category ON bookmarks(category)")

                // Add fusion_metadata to messages
                db.execSQL("ALTER TABLE messages ADD COLUMN fusion_metadata TEXT DEFAULT NULL")
            }
        }

        /**
         * Migration from version 9 to 10: Remove OPENCLAW providers.
         * OpenClaw is no longer a provider type — it has its own independent subsystem.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM providers WHERE type = 'OPENCLAW'")
            }
        }

        /**
         * Migration from version 10 to 11: Add web_search_metadata column to messages table.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN web_search_metadata TEXT DEFAULT NULL")
            }
        }

        /**
         * Migration from version 11 to 12: Add ephemeral conversations.
         */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN is_ephemeral INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_is_ephemeral ON conversations(is_ephemeral)")
            }
        }

        /**
         * Migration from version 12 to 13: Add chat archiving support.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN archive_time INTEGER DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_is_archived ON conversations(is_archived)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_archive_time ON conversations(archive_time)")
            }
        }

        /**
         * Migration from version 13 to 14: Prevent oversized generated-image
         * base64 blobs from crashing Room CursorWindow reads.
         */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    UPDATE messages
                    SET image_attachments = NULL,
                        content = CASE
                            WHEN content = '' THEN 'Generated image could not be restored. Please regenerate it.'
                            ELSE content
                        END,
                        is_streaming = 0
                    WHERE image_attachments IS NOT NULL
                      AND length(image_attachments) > 750000
                """)
            }
        }

        /**
         * Migration from version 14 to 15: Clean up any oversized attachment
         * blobs created by version 14 before attachments were moved to files.
         */
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    UPDATE messages
                    SET image_attachments = NULL,
                        content = CASE
                            WHEN content = '' THEN 'Image attachment could not be restored. Please resend it.'
                            ELSE content
                        END,
                        is_streaming = 0
                    WHERE image_attachments IS NOT NULL
                      AND length(image_attachments) > 750000
                """)
            }
        }

        /**
         * Migration from version 15 to 16: Move old Codex aliases to a current model.
         */
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    UPDATE providers
                    SET default_model = 'gpt-5.4'
                    WHERE type = 'CODEX_NATIVE'
                      AND default_model = 'gpt-5-codex'
                """)
            }
        }

        /**
         * Migration from version 16 to 17: Prefer the Codex model that currently
         * works with ChatGPT-backed Codex accounts.
         */
        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    UPDATE providers
                    SET default_model = 'gpt-5.4'
                    WHERE type = 'CODEX_NATIVE'
                      AND default_model = 'gpt-5.5'
                """)
            }
        }

        /**
         * Migration from version 17 to 18: Add passive memories and message-level
         * metadata that discloses when memories were recalled or saved.
         */
        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN memory_metadata TEXT DEFAULT NULL")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS memories (
                        id TEXT NOT NULL PRIMARY KEY,
                        content TEXT NOT NULL,
                        normalized_content TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        confidence REAL NOT NULL,
                        source_conversation_id TEXT DEFAULT NULL,
                        source_message_id TEXT DEFAULT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        last_recalled_at INTEGER DEFAULT NULL,
                        recall_count INTEGER NOT NULL DEFAULT 0,
                        is_archived INTEGER NOT NULL DEFAULT 0
                    )
                """)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_memories_normalized_content ON memories(normalized_content)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_kind ON memories(kind)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_updated_at ON memories(updated_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_last_recalled_at ON memories(last_recalled_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_source_conversation_id ON memories(source_conversation_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_source_message_id ON memories(source_message_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memories_is_archived ON memories(is_archived)")
            }
        }

        /**
         * Migration from version 18 to 19: Add MemPalace-style verbatim memory
         * snippets for hybrid transcript recall alongside extracted memories.
         */
        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS memory_snippets (
                        id TEXT NOT NULL PRIMARY KEY,
                        conversation_id TEXT NOT NULL,
                        message_id TEXT NOT NULL,
                        role TEXT NOT NULL,
                        content TEXT NOT NULL,
                        normalized_content TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        last_recalled_at INTEGER DEFAULT NULL,
                        recall_count INTEGER NOT NULL DEFAULT 0,
                        is_archived INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY (message_id) REFERENCES messages(id) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_snippets_conversation_id ON memory_snippets(conversation_id)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_memory_snippets_message_id ON memory_snippets(message_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_snippets_role ON memory_snippets(role)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_snippets_updated_at ON memory_snippets(updated_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_snippets_last_recalled_at ON memory_snippets(last_recalled_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_snippets_is_archived ON memory_snippets(is_archived)")
                db.execSQL("""
                    INSERT OR IGNORE INTO memory_snippets (
                        id,
                        conversation_id,
                        message_id,
                        role,
                        content,
                        normalized_content,
                        created_at,
                        updated_at,
                        last_recalled_at,
                        recall_count,
                        is_archived
                    )
                    SELECT
                        'snippet:' || m.id,
                        m.conversation_id,
                        m.id,
                        m.role,
                        substr(replace(replace(trim(m.content), char(10), ' '), char(13), ' '), 1, 2400),
                        lower(substr(replace(replace(trim(m.content), char(10), ' '), char(13), ' '), 1, 2400)),
                        m.created_at,
                        m.created_at,
                        NULL,
                        0,
                        0
                    FROM messages m
                    INNER JOIN conversations c ON c.id = m.conversation_id
                    WHERE c.is_ephemeral = 0
                      AND m.is_streaming = 0
                      AND m.role IN ('USER', 'ASSISTANT')
                      AND length(trim(m.content)) >= 24
                      AND lower(m.content) NOT LIKE '%api key%'
                      AND lower(m.content) NOT LIKE '%password%'
                      AND lower(m.content) NOT LIKE '%secret%'
                      AND lower(m.content) NOT LIKE '%token%'
                      AND lower(m.content) NOT LIKE '%private key%'
                      AND lower(m.content) NOT LIKE '%credit card%'
                      AND lower(m.content) NOT LIKE '%ssn%'
                      AND lower(m.content) NOT LIKE '%social security%'
                """)
            }
        }

        /**
         * Migration from version 19 to 20: Track the model that generated conversation titles.
         */
        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN title_generated_by_provider_id TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE conversations ADD COLUMN title_generated_by_model TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE conversations ADD COLUMN title_generated_at INTEGER DEFAULT NULL")
            }
        }

        internal val MIGRATIONS = arrayOf(
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20,
            MIGRATION_20_21,
            MIGRATION_21_22,
            MIGRATION_22_23,
            MIGRATION_23_24,
            MIGRATION_24_25,
            MIGRATION_25_26,
            MIGRATION_26_27,
            MIGRATION_27_28
        )

        /**
         * Get the singleton database instance.
         *
         * Uses double-checked locking to ensure thread-safe lazy initialization.
         */
        fun getInstance(context: Context): MaterialChatDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): MaterialChatDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                MaterialChatDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(*MIGRATIONS)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
        }
    }
}
