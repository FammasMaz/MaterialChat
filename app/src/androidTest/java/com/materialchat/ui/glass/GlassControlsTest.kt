package com.materialchat.ui.glass

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.ui.navigation.GlassNavBar
import com.materialchat.ui.navigation.TopLevelTab
import com.materialchat.ui.screens.chat.ChatContent
import com.materialchat.ui.screens.chat.ChatUiState
import com.materialchat.ui.screens.chat.MessageUiItem
import com.materialchat.ui.theme.MaterialChatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** "Glass controls": see-through controls that still work like the solid ones. */
@RunWith(AndroidJUnit4::class)
class GlassControlsTest {
    @get:Rule val compose = createComposeRule()

    @Before fun glassNeedsAndroid13() = assumeTrue(GlassSupported)

    @Test
    fun aGlassButtonShowsThePageBehindItAndTakesTaps() {
        var taps = 0
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize().testTag("page")) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stripe = 16.dp.toPx()
                        repeat((size.width / stripe).toInt() + 1) { i ->
                            drawRect(
                                if (i % 2 == 0) Color.Black else Color.White,
                                Offset(i * stripe, 0f),
                                Size(stripe, size.height)
                            )
                        }
                    }
                    LocalGlassScope.current!!.GlassButton(
                        onClick = { taps++ },
                        containerColor = Color(0xFF3050A0),
                        contentColor = Color.White,
                        size = 96.dp,
                        modifier = Modifier.align(Alignment.Center).semantics { contentDescription = "Button" }
                    ) {}
                }
            }
        }
        val page = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()
        save(page, "glass-stripes")
        val reach = (30 * compose.density.density).toInt()
        val row = (-reach..reach).map { page.getPixel(page.width / 2 + it, page.height / 2) }
        val blue = row.map { android.graphics.Color.blue(it) - android.graphics.Color.red(it) }
        val light = row.map { android.graphics.Color.green(it) }
        assertTrue("the button must be tinted blue: $blue", blue.all { it > 30 })
        assertTrue("the stripes must show through: $light", light.max() - light.min() > 25)

        compose.onNodeWithContentDescription("Button").performClick()
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test
    fun messagesPassBehindTheMessageBoxAndTheLastOneEndsAboveIt() {
        val listState = LazyListState()
        var sent = 0
        var typed = ""
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            Themed { Chat(listState, onInput = { typed = it }, onSend = { sent++ }) }
        }
        compose.waitForIdle()
        fun box() = compose.onNodeWithText("Draft").fetchSemanticsNode().boundsInRoot
        fun lastMessage() = compose.onNodeWithText("Message 39.", substring = true).fetchSemanticsNode().boundsInRoot

        save(compose.onRoot().captureToImage().asAndroidBitmap(), "glass-chat-light")
        assertFalse("the chat opens at its end", listState.canScrollForward)
        assertTrue("the last message ends above the message box", lastMessage().bottom <= box().top)
        val screen = compose.onRoot().fetchSemanticsNode().size.height
        assertEquals("the list reaches the bottom of the screen", screen, listState.layoutInfo.viewportSize.height)

        // With the keyboard open the end of the chat rises with the message box.
        val resting = box().bottom
        compose.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 500))
                    .build()
            )
        }
        compose.waitForIdle()
        assertEquals(resting - 500f, box().bottom, 2f)
        assertFalse("the end of the chat stays in view", listState.canScrollForward)
        assertTrue("above the message box", lastMessage().bottom <= box().top)

        compose.onNodeWithText("Draft").performTextInput("a")
        compose.onNodeWithContentDescription("Send message").performClick()
        compose.onNodeWithContentDescription("Image actions").performClick()
        compose.onNodeWithText("Take photo").assertExists()
        compose.runOnIdle {
            assertTrue("typing reaches the message box", typed.contains("a"))
            assertEquals(1, sent)
        }
    }

    @Test
    fun theDarkChatIsDrawnWithGlassToo() {
        val listState = LazyListState()
        compose.setContent { Themed(dark = true) { Chat(listState) } }
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.5f) }
        compose.waitForIdle()
        save(compose.onRoot().captureToImage().asAndroidBitmap(), "glass-chat-dark")
        // A message is behind the message box now; the button to go back down is there and works.
        compose.onNodeWithContentDescription("Scroll to bottom").performClick()
        compose.waitForIdle()
        assertFalse(listState.canScrollForward)
    }

    @Test
    fun theBottomBarFoldsIntoThePlusButtonAndPoursOutAgain() {
        var expanded by mutableStateOf(true)
        var visible by mutableStateOf(true)
        val log = mutableListOf<String>()
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Surface(Modifier.fillMaxSize()) {}
                    LocalGlassScope.current!!.GlassNavBar(
                        visible = visible,
                        currentRoute = TopLevelTab.CHAT.route,
                        onTabSelected = { log += it.name },
                        onNewChat = { log += "new" },
                        onNewChatLongPress = { log += "persona" },
                        expanded = expanded,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        fun plus() = compose.onNodeWithContentDescription("New chat").fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().size.width
        save(compose.onRoot().captureToImage().asAndroidBitmap(), "glass-bar")
        val beside = plus()
        compose.onNodeWithContentDescription(TopLevelTab.SETTINGS.label).performClick()
        compose.onNodeWithContentDescription("New chat").performClick()
        compose.onNodeWithContentDescription("New chat").performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(listOf("SETTINGS", "new", "persona"), log.toList()) }

        compose.mainClock.autoAdvance = false
        expanded = false
        compose.mainClock.advanceTimeBy(180)
        save(compose.onRoot().captureToImage().asAndroidBitmap(), "glass-bar-folding")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val margin = 16 * compose.density.density
        assertTrue("the + goes to the corner: ${plus()} of $screen", abs(screen - margin - plus().right) < 2f)
        compose.onNodeWithContentDescription(TopLevelTab.SETTINGS.label).assertDoesNotExist()
        compose.onNodeWithContentDescription("New chat").performClick()

        expanded = true
        compose.waitForIdle()
        assertEquals("and back next to the bar", beside.left, plus().left, 1f)

        visible = false
        compose.waitForIdle()
        compose.onNodeWithContentDescription("New chat").assertDoesNotExist()
    }

    @Composable
    private fun Themed(dark: Boolean = false, content: @Composable () -> Unit) = MaterialChatTheme(
        themeMode = if (dark) AppPreferences.ThemeMode.DARK else AppPreferences.ThemeMode.LIGHT,
        dynamicColor = false,
        glassControls = true,
        content = content
    )

    @Composable
    private fun Chat(listState: LazyListState, onInput: (String) -> Unit = {}, onSend: () -> Unit = {}) {
        val messages = List(40) { index ->
            Message(
                id = "m$index",
                conversationId = "c",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Message $index. " + "A few more words to fill the line. ".repeat(12)
            )
        }
        ChatContent(
            state = ChatUiState.Success(
                conversationId = "c",
                conversationTitle = "Long chat",
                providerName = "Test",
                modelName = "model",
                messages = messages.map { MessageUiItem(message = it, showActions = true) },
                inputText = "Draft",
                hapticsEnabled = false
            ),
            paddingValues = PaddingValues(),
            listState = listState,
            onInputChange = onInput,
            onSendMessage = onSend,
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
            onConversationStarterSelected = {},
            editingMessageId = null,
            editingText = "",
            onStartEditing = {},
            onUpdateEditingText = {},
            onSubmitEdit = {},
            onCancelEdit = {}
        )
    }

    private fun save(bitmap: Bitmap, name: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "glass")
        else File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "glass")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
