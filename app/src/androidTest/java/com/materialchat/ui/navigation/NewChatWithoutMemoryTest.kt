package com.materialchat.ui.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.ui.glass.GlassHost
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.screens.chat.ChatContent
import com.materialchat.ui.screens.chat.ChatUiState
import com.materialchat.ui.screens.chat.ContextWindowUsage
import com.materialchat.ui.screens.chat.components.ChatTopBar
import com.materialchat.ui.screens.conversations.ConversationGroupUiItem
import com.materialchat.ui.screens.conversations.ConversationUiItem
import com.materialchat.ui.screens.conversations.ConversationsTopBar
import com.materialchat.ui.screens.conversations.GroupedConversationList
import com.materialchat.ui.screens.explore.ExploreScreen
import com.materialchat.ui.theme.MaterialChatTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Starting a chat: a tap on + opens one, holding + offers the other kinds, and a new chat's menu
 * turns memory off. Pictures of home, Explore and an empty chat, light and dark, glass on and off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
class NewChatWithoutMemoryTest {
    @get:Rule val compose = createComposeRule()

    private var dark by mutableStateOf(false)
    private var glass by mutableStateOf(false)

    /** Each look in turn; [check] gets its name for the pictures. */
    private fun inEveryLook(check: (String) -> Unit) {
        for (g in listOf(false, true)) for (d in listOf(false, true)) {
            compose.runOnIdle { glass = g; dark = d }
            compose.waitForIdle()
            check((if (g) "glass" else "solid") + (if (d) "-dark" else "-light"))
        }
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) = MaterialChatTheme(
        themeMode = if (dark) AppPreferences.ThemeMode.DARK else AppPreferences.ThemeMode.LIGHT,
        dynamicColor = false,
        glassControls = glass,
        content = content
    )

    @Test
    fun plusOpensAChatAndHoldingItOffersTheOtherKinds() {
        val started = mutableListOf<String>()
        val groups = listOf("Trip to Lisbon", "Kotlin question", "Dinner for six").map {
            ConversationGroupUiItem(
                parent = ConversationUiItem(
                    conversation = Conversation(id = it, title = it, providerId = "p", modelName = "gpt-5"),
                    providerName = "OpenAI",
                    relativeTime = "2h"
                ),
                branches = emptyList(),
                isExpanded = false
            )
        }
        val listState = LazyListState()
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            ConversationsTopBar(
                                scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                                statusText = "3 chats"
                            )
                            GroupedConversationList(
                                groups = groups,
                                listState = listState,
                                onConversationClick = {},
                                onConversationDelete = {},
                                onConversationArchiveToggle = {},
                                onConversationSwipeRight = {},
                                onToggleGroupExpanded = {},
                                hapticsEnabled = false
                            )
                        }
                    }
                    val bar = Modifier.align(Alignment.BottomCenter)
                    glassScope()?.GlassNavBar(
                        visible = true,
                        currentRoute = TopLevelTab.CHAT.route,
                        onTabSelected = {},
                        onNewChat = { started += "plain" },
                        onNewChatWithoutMemory = { started += "no memory" },
                        onTemporaryChat = { started += "temporary" },
                        expanded = true,
                        modifier = bar
                    ) ?: MaterialChatNavBar(
                        currentRoute = TopLevelTab.CHAT.route,
                        onTabSelected = {},
                        onNewChat = { started += "plain" },
                        onNewChatWithoutMemory = { started += "no memory" },
                        onTemporaryChat = { started += "temporary" },
                        modifier = bar
                    )
                }
            }
        }
        fun plus() = compose.onNodeWithContentDescription("New chat")
        inEveryLook { look ->
            started.clear()
            save("home-$look")
            plus().performClick()
            compose.runOnIdle { assertEquals("$look: a tap opens a chat right away", listOf("plain"), started.toList()) }
            assertEquals(
                NEW_CHAT_MENU_LABEL,
                plus().fetchSemanticsNode().config[SemanticsActions.OnLongClick].label
            )
            for (item in listOf("New chat", "New chat without memory", "Temporary chat")) {
                plus().performTouchInput { longClick() }
                compose.onNodeWithText(item).assertIsDisplayed()
                if (item == "New chat") save("home-menu-$look", menu = true)
                compose.onNodeWithText(item).performClick()
                compose.onNodeWithText("Temporary chat").assertDoesNotExist()
            }
            compose.runOnIdle { assertEquals(look, listOf("plain", "plain", "no memory", "temporary"), started.toList()) }
        }
    }

    @Test
    fun exploreHasNoGapWherePersonasWere() {
        compose.setContent { Themed { GlassHost(Modifier.fillMaxSize()) { ExploreScreen({}, {}, {}, {}, {}) } } }
        inEveryLook {
            compose.onRoot().performTouchInput { swipeDown() }
            save("explore-$it")
            compose.onRoot().performTouchInput { swipeUp() }
            compose.onNodeWithText("Workflows").assertIsDisplayed()
            save("explore-end-$it")
        }
    }

    @Test
    fun anEmptyChatCanTurnMemoryOffAndOnAgain() {
        var memoryOff by mutableStateOf(false)
        var empty by mutableStateOf(true)
        val chatList = LazyListState()
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Surface(Modifier.fillMaxSize()) {
                        ChatContent(
                            state = ChatUiState.Success(
                                conversationId = "c",
                                conversationTitle = "New Chat",
                                providerName = "Cloud",
                                modelName = "gpt-5",
                                messages = emptyList(),
                                hapticsEnabled = false
                            ),
                            paddingValues = PaddingValues(top = 160.dp),
                            listState = chatList,
                            onInputChange = {},
                            onSendMessage = {},
                            onGenerateImage = {},
                            onCancelStreaming = {},
                            onCopyMessage = {},
                            onRegenerateResponse = {},
                            onBranchFromMessage = {},
                            onRedoWithModel = {},
                            onBookmarkToggle = {},
                            onBookmarkLongPress = {},
                            bookmarkedMessageIds = emptySet(),
                            onNavigatePrevious = {},
                            onNavigateNext = {},
                            onAttachImage = {},
                            onTakePhoto = {},
                            onRemoveAttachment = {},
                            reasoningEffort = ReasoningEffort.HIGH,
                            onReasoningEffortChange = {},
                            editingMessageId = null,
                            editingText = "",
                            onStartEditing = {},
                            onUpdateEditingText = {},
                            onSubmitEdit = {},
                            onCancelEdit = {}
                        )
                    }
                    Box(Modifier.align(Alignment.TopCenter)) {
                        ChatTopBar(
                            title = "New Chat",
                            isEphemeral = false,
                            isMemoryOff = memoryOff,
                            isArchived = false,
                            modelName = "gpt-5",
                            providerName = "Cloud",
                            isStreaming = false,
                            availableModels = emptyList(),
                            isLoadingModels = false,
                            contextWindowUsage = ContextWindowUsage(),
                            onNavigateBack = {},
                            onExportClick = {},
                            onModelSelected = {},
                            onLoadModels = {},
                            canChangeMemory = empty,
                            onMemoryOffChange = { memoryOff = it }
                        )
                    }
                }
            }
        }
        fun menu() = compose.onNodeWithContentDescription("More options").performClick()
        inEveryLook { look ->
            compose.onNodeWithText("gpt-5 is ready. Replies stream in word by word.").assertIsDisplayed()
            compose.onNodeWithText("Memory off").assertDoesNotExist()
            save("empty-chat-$look")
            menu()
            compose.onNodeWithText("Don't use memory in this chat").assertIsDisplayed()
            save("empty-chat-menu-$look", menu = true)
            compose.onNodeWithText("Don't use memory in this chat").performClick()
            compose.onNodeWithText("Memory off").assertIsDisplayed()
            save("empty-chat-memory-off-$look")
            menu()
            compose.onNodeWithText("Use memory in this chat").performClick()
            compose.onNodeWithText("Memory off").assertDoesNotExist()
        }
        empty = false
        menu()
        compose.onNodeWithText("Don't use memory in this chat").assertDoesNotExist()
    }

    @Test
    fun theChoiceSurvivesTheDatabase() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MaterialChatDatabase::class.java).build()
        try {
            val dao = db.conversationDao()
            dao.insert(
                ConversationEntity(id = "c", title = "t", providerId = null, modelName = "m", memoryDisabled = true, createdAt = 1, updatedAt = 1)
            )
            assertTrue(dao.getConversationById("c")!!.memoryDisabled)
            dao.updateMemoryDisabled("c", false)
            assertFalse(dao.getConversationById("c")!!.memoryDisabled)
            dao.updateMemoryDisabled("c", true)
            val chat = dao.getConversationById("c")!!
            assertTrue(chat.memoryDisabled)
            assertEquals("not activity", 1L, chat.updatedAt)
        } finally {
            db.close()
        }
    }

    /** A [menu] is a window of its own, which only a picture of the whole screen has. */
    private fun save(name: String, menu: Boolean = false) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "new-chat")
        else File(instrumentation.targetContext.getExternalFilesDir(null), "new-chat")
        check(directory.isDirectory || directory.mkdirs())
        val picture = if (menu) instrumentation.uiAutomation.takeScreenshot() ?: return else page()
        File(directory, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The first glass can take the test phone longer to draw than a picture waits for. */
    private fun page(): Bitmap {
        repeat(3) {
            try {
                return compose.onRoot().captureToImage().asAndroidBitmap()
            } catch (_: ComposeTimeoutException) {
                // Drawn by now, or the next try waits again.
            }
        }
        return compose.onRoot().captureToImage().asAndroidBitmap()
    }
}
