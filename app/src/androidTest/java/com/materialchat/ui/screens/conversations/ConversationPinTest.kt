package com.materialchat.ui.screens.conversations

import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.domain.model.Conversation
import com.materialchat.ui.theme.MaterialChatTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Pinning a chat: the update keeps existing chats, the flag is stored, and the home list shows it. */
@RunWith(AndroidJUnit4::class)
class ConversationPinTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun openDatabase(name: String) =
        Room.databaseBuilder(context, MaterialChatDatabase::class.java, name)
            .addMigrations(*MaterialChatDatabase.MIGRATIONS)
            .build()

    @Test
    fun updateFromThePreviousVersionKeepsChatsAndCanPinThem() {
        // Turning a current database back into the previous version needs ALTER TABLE DROP COLUMN.
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        val name = "pin-migration-test.db"
        context.deleteDatabase(name)
        try {
            openDatabase(name).run {
                runBlocking {
                    conversationDao().insert(
                        ConversationEntity(id = "old", title = "Old chat", providerId = null, modelName = "m", createdAt = 1, updatedAt = 7)
                    )
                }
                close()
            }
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use {
                it.execSQL("ALTER TABLE conversations DROP COLUMN is_pinned")
                it.version = 24
            }

            // Room runs 24 -> 25 here and throws if the result differs from the declared schema.
            val db = openDatabase(name)
            runBlocking {
                val dao = db.conversationDao()
                assertFalse(dao.getConversationById("old")!!.isPinned)
                dao.updatePinned("old", true)
                val pinned = dao.getConversationById("old")!!
                assertTrue(pinned.isPinned)
                assertEquals("Old chat", pinned.title)
                assertEquals("pinning is not activity", 7L, pinned.updatedAt)
            }
            db.close()
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun item(id: String, title: String, pinned: Boolean = false) = ConversationUiItem(
        conversation = Conversation(id = id, title = title, providerId = "p", modelName = "gpt-5", isPinned = pinned),
        providerName = "OpenAI",
        relativeTime = "2h",
        messagePreview = null
    )

    @Test
    fun homeListShowsPinnedChatsAsTheirOwnStack() {
        val items = listOf(
            item("1", "Trip to Lisbon", pinned = true),
            item("2", "Thesis outline", pinned = true),
            item("3", "Pasta recipe"),
            item("4", "Fix the build"),
            item("5", "Gift ideas")
        )
        compose.setContent {
            MaterialChatTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    GroupedConversationList(
                        groups = items.map { ConversationGroupUiItem(parent = it, branches = emptyList(), isExpanded = false) },
                        listState = LazyListState(),
                        onConversationClick = {},
                        onConversationDelete = {},
                        onConversationArchiveToggle = {},
                        onToggleGroupExpanded = {},
                        hapticsEnabled = false
                    )
                }
            }
        }
        compose.waitForIdle()
        save("home-list-pinned", compose.onRoot().captureToImage().asAndroidBitmap())
        compose.onAllNodesWithContentDescription("Pinned", useUnmergedTree = true).assertCountEquals(2)

        fun top(title: String) = compose.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "the pinned stack is set apart from the rest",
            top("Pasta recipe") - top("Thesis outline") > top("Fix the build") - top("Pasta recipe")
        )
    }

    @Test
    fun chatInfoOffersPinAndUnpin() {
        var toggles = 0
        compose.setContent {
            MaterialChatTheme(dynamicColor = false) {
                ConversationMetadataDialog(item = item("1", "Trip to Lisbon"), onTogglePinned = { toggles++ }, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Pin to top").performClick()
        compose.runOnIdle { assertEquals(1, toggles) }
    }

    private fun save(name: String, bitmap: Bitmap) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "pinned-chats")
        else File(context.getExternalFilesDir(null), "pinned-chats")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
