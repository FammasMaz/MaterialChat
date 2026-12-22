package com.materialchat.ui.screens.chat

import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.ui.components.buildMathHtml
import com.materialchat.ui.components.createMathWebView
import com.materialchat.ui.screens.chat.components.SmoothStreamingText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the user sees in the first frame of a chat, and in the frame where a reply ends. */
@RunWith(AndroidJUnit4::class)
class ChatOpenAndFinishTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun longChatIsAtItsEndTheFirstTimeItIsDrawn() {
        val listState = LazyListState()
        val drawnAwayFromEnd = mutableListOf<Boolean>()
        val messages = List(40) { index ->
            Message(
                id = "m$index",
                conversationId = "c",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Message $index. " + "A few more words to fill the line. ".repeat(12)
            )
        }
        val state = ChatUiState.Success(
            conversationId = "c",
            conversationTitle = "Long chat",
            providerName = "Test",
            modelName = "model",
            messages = messages.map { MessageUiItem(message = it, showActions = true) },
            hapticsEnabled = false
        )
        compose.setContent {
            MaterialTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            if (listState.layoutInfo.totalItemsCount > 0) {
                                drawnAwayFromEnd += listState.canScrollForward
                            }
                            drawContent()
                        }
                ) {
                    ChatContent(
                        state = state,
                        paddingValues = PaddingValues(),
                        listState = listState,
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
                        onConversationStarterSelected = {},
                        editingMessageId = null,
                        editingText = "",
                        onStartEditing = {},
                        onUpdateEditingText = {},
                        onSubmitEdit = {},
                        onCancelEdit = {}
                    )
                }
            }
        }
        compose.waitForIdle()

        assertTrue("the chat must have been drawn", drawnAwayFromEnd.isNotEmpty())
        assertFalse("the first frame showed older messages", drawnAwayFromEnd.first())
        assertFalse("the chat must stay at its end", listState.canScrollForward)
    }

    @Test
    fun finishingAReplyKeepsItsBlocksWhereTheUserLeftThem() {
        var streaming by mutableStateOf(true)
        val text = "Look:\n```kotlin\nval wide = \"" + "wide ".repeat(80) + "\"\n```\nDone."
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                SmoothStreamingText(
                    rawText = text,
                    isStreaming = streaming,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    hapticsEnabled = false
                )
            }
        }
        compose.mainClock.advanceTimeBy(5_000)
        val code = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange),
            useUnmergedTree = true
        )
        fun scrolled() = code.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        code.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(2_000)
        val before = scrolled()
        assertTrue("test precondition: the code moved sideways", before > 0f)

        streaming = false
        compose.mainClock.advanceTimeBy(1_000)

        assertEquals("the finished reply was rebuilt", before, scrolled(), 0f)
    }

    @Test
    fun equationsRenderFromFilesInsideTheApp() {
        val rendered = CountDownLatch(1)
        var count = "0"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            createMathWebView(context) { view: WebView ->
                view.evaluateJavascript("document.querySelectorAll('.katex').length") {
                    count = it
                    rendered.countDown()
                }
            }.apply {
                // Offline: only files the app itself hands over can load.
                clearCache(true)
                settings.blockNetworkLoads = true
                loadDataWithBaseURL(
                    "https://cdn.jsdelivr.net",
                    buildMathHtml(
                        expression = "\\frac{a}{b}",
                        fgColor = "#000000",
                        isDisplay = true,
                        fontScale = 1.2f,
                        horizontalPaddingPx = 12,
                        verticalPaddingPx = 4
                    ),
                    "text/html", "UTF-8", null
                )
            }
        }
        assertTrue("the page never finished", rendered.await(30, TimeUnit.SECONDS))
        assertEquals("1", count)
    }
}
