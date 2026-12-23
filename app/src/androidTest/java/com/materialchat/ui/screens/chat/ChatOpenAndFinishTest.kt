package com.materialchat.ui.screens.chat

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.domain.model.MemoryMessageMetadata
import com.materialchat.domain.model.MemoryReference
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.ui.components.MarkdownText
import com.materialchat.ui.components.MathWebView
import com.materialchat.ui.components.buildMathHtml
import com.materialchat.ui.components.createMathWebView
import com.materialchat.ui.screens.chat.components.SmoothStreamingText
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** What the user sees in the first frame of a chat, and in the frame where a reply ends. */
@RunWith(AndroidJUnit4::class)
class ChatOpenAndFinishTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun longChatIsAtItsEndTheFirstTimeItIsDrawn() {
        val listState = LazyListState()
        val drawnAwayFromEnd = mutableListOf<Boolean>()
        val state = longChat()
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
                    Chat(state, listState)
                }
            }
        }
        compose.waitForIdle()

        assertTrue("the chat must have been drawn", drawnAwayFromEnd.isNotEmpty())
        assertFalse("the first frame showed older messages", drawnAwayFromEnd.first())
        assertFalse("the chat must stay at its end", listState.canScrollForward)
    }

    /** Insets are handed to the page directly, so no real keyboard is needed. */
    @Test
    fun composerAndLastMessageRiseWithTheKeyboard() {
        assumeTrue("keyboard insets can be set from Android 11", Build.VERSION.SDK_INT >= 30)
        val listState = LazyListState()
        val state = longChat()
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            MaterialTheme { Chat(state, listState) }
        }
        fun showInsets(keyboard: Int) {
            compose.runOnIdle {
                ViewCompat.dispatchApplyWindowInsets(
                    view,
                    WindowInsetsCompat.Builder()
                        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 60))
                        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
                        .build()
                )
            }
            compose.waitForIdle()
        }
        fun composerBottom() = compose.onNodeWithText("Ask anything").fetchSemanticsNode().boundsInRoot.bottom

        showInsets(keyboard = 0)
        val resting = composerBottom()
        showInsets(keyboard = 500)
        // The composer already stands clear of the navigation bar, which the keyboard covers.
        assertEquals("the composer rises by the keyboard's height", resting - 440f, composerBottom(), 2f)
        assertFalse("the last message stays in view", listState.canScrollForward)
        showInsets(keyboard = 0)
        assertEquals("the composer comes back down", resting, composerBottom(), 2f)
    }

    @Test
    fun aSidewaysChatStaysClearOfTheCameraAndTheNavigationBar() {
        assumeTrue("insets can be set from Android 11", Build.VERSION.SDK_INT >= 30)
        val listState = LazyListState()
        val state = longChat()
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            MaterialTheme { Chat(state, listState) }
        }
        compose.waitForIdle()
        fun plus() = compose.onNodeWithContentDescription("Image actions").fetchSemanticsNode().boundsInRoot
        fun reasoning() = compose.onNodeWithContentDescription("Reasoning", substring = true).fetchSemanticsNode().boundsInRoot
        fun reply() = compose.onNodeWithText("Message 39.", substring = true).fetchSemanticsNode().boundsInRoot
        val (plusBefore, reasoningBefore, replyBefore) = Triple(plus(), reasoning(), reply())

        compose.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 60, 0))
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(40, 0, 0, 0))
                    .build()
            )
        }
        compose.waitForIdle()

        assertEquals("the + button moves off the camera", plusBefore.left + 40f, plus().left, 1f)
        assertEquals("so do the messages", replyBefore.left + 40f, reply().left, 1f)
        assertEquals("the buttons move off the navigation bar", reasoningBefore.right - 60f, reasoning().right, 1f)
    }

    @Test
    fun theArrivingLineNeverCoversTheReply() {
        val listState = LazyListState()
        val chat = longChat()
        val last = chat.messages.last()
        var state by mutableStateOf(
            chat.copy(
                messages = chat.messages.dropLast(1) + last.copy(message = last.message.copy(isStreaming = true)),
                streamingState = StreamingState.Starting
            )
        )
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { Chat(state, listState) } }
        compose.mainClock.advanceTimeBy(3_000)

        val line = compose.onNodeWithContentDescription("Response arriving").fetchSemanticsNode().boundsInRoot
        // Material adds an invisible margin for TalkBack around the 12dp line; the middle is exact.
        val lineTop = line.center.y - with(compose.density) { 6.dp.toPx() }
        val withLine = listState.layoutInfo.viewportSize.height
        assertTrue("the messages reach under the line: $withLine, $line", withLine <= lineTop + 1f)
        assertFalse("the reply must stay in view above the line", listState.canScrollForward)

        state = chat
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithContentDescription("Response arriving").assertDoesNotExist()
        assertTrue("the room must be given back", listState.layoutInfo.viewportSize.height > withLine)
        assertFalse("the chat must stay at its end", listState.canScrollForward)
        compose.mainClock.autoAdvance = true
    }

    /** Each paragraph is its own text, so a long reply is not laid out again at every step. */
    @Test
    fun paragraphsSitExactlyWhereOneTextPutsThem() {
        val paragraphs = listOf("First one.", "A longer one. ".repeat(20).trim(), "Third.\nIts second line.", "Last.")
        val style = TextStyle(fontSize = 16.sp, lineHeight = 26.sp)
        val tops = mutableMapOf<String, Float>()
        var split by mutableStateOf(false)
        var wholeLayout: TextLayoutResult? = null
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(300.dp).testTag("reply")) {
                    val text = paragraphs.joinToString("\n\n")
                    if (split) MarkdownText(markdown = text, style = style)
                    else Text(text, style = style, onTextLayout = { wholeLayout = it })
                }
            }
        }
        compose.waitForIdle()
        fun height() = compose.onNodeWithTag("reply").fetchSemanticsNode().size.height.toFloat()
        val wholeHeight = height()
        val whole = checkNotNull(wholeLayout)
        var offset = 0
        for (paragraph in paragraphs) {
            tops[paragraph] = whole.getLineBaseline(whole.getLineForOffset(offset))
            offset += paragraph.length + 2
        }

        split = true
        compose.waitForIdle()

        assertEquals("height", wholeHeight, height(), 2f)
        val origin = compose.onNodeWithText(paragraphs.first(), substring = true).fetchSemanticsNode().boundsInRoot.top
        for (paragraph in paragraphs) {
            val node = compose.onNodeWithText(paragraph, substring = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            val baseline = node.boundsInRoot.top - origin + layouts.single().firstBaseline
            assertEquals("baseline of '$paragraph'", tops.getValue(paragraph), baseline, 2f)
        }
    }

    /** Tapping "Thought for ..." in the last reply used to scroll the tapped line off the top. */
    @Test
    fun openingThinkingInTheLastReplyKeepsTheTappedLineInPlace() {
        val listState = LazyListState()
        val chat = longChat()
        val last = chat.messages.last()
        val state = chat.copy(
            messages = chat.messages.dropLast(1) + last.copy(
                message = last.message.copy(
                    thinkingContent = List(60) { "Step $it of the reasoning." }.joinToString("\n"),
                    thinkingDurationMs = 3_000L
                )
            )
        )
        compose.setContent { MaterialTheme { Chat(state, listState) } }
        compose.waitForIdle()
        fun lineTop() = compose.onNodeWithText("Thought for 3s").fetchSemanticsNode().boundsInRoot.top
        val before = lineTop()

        compose.onNodeWithContentDescription("Expand thinking").performClick()
        compose.waitForIdle()

        assertTrue("test precondition: the opened text is longer than the screen", listState.canScrollForward)
        assertEquals("the tapped line moved", before, lineTop(), 2f)
    }

    /** The panel under the last reply used to open below the edge, as if the tap did nothing. */
    @Test
    fun openingTheMemoryPanelUnderTheLastReplyShowsAllOfIt() {
        val chat = longChat()
        val last = chat.messages.last()
        val metadata = MemoryMessageMetadata(
            saved = List(4) { MemoryReference(id = "m$it", label = "Remembered fact $it") }
        )
        val state = chat.copy(
            messages = chat.messages.dropLast(1) +
                last.copy(message = last.message.copy(memoryMetadata = Json.encodeToString(metadata)))
        )
        compose.setContent { MaterialTheme { Chat(state, LazyListState()) } }
        compose.waitForIdle()

        compose.onNodeWithText("Memory saved", substring = true).performClick()
        compose.waitForIdle()

        // The panel lists three facts and then says how many more there are.
        val panelLine = compose.onNodeWithText("+1 more")
        panelLine.assertIsDisplayed()
        val composerTop = compose.onNodeWithText("Ask anything").fetchSemanticsNode().boundsInRoot.top
        val line = panelLine.fetchSemanticsNode()
        assertTrue(
            "the last line sits behind the message box",
            line.positionInRoot.y + line.size.height <= composerTop
        )
    }

    @Test
    fun switchingToAnotherVersionOpensAtThatAnswer() {
        val chat = longChat()
        val listState = LazyListState()
        var state by mutableStateOf(chat)
        compose.setContent { MaterialTheme { Chat(state, listState) } }
        compose.waitForIdle()

        // The other chat goes on after the switched answer (m9), which is followed by m10.
        state = chat.copy(conversationId = "other", openAboveMessageId = "m10")
        compose.waitForIdle()

        val shown = listState.layoutInfo.visibleItemsInfo.map { it.key }
        assertTrue("the switched answer must be on screen, shown=$shown", "m9" in shown)
    }

    @Test
    fun messagesOfferQuoteAndHideEditWhileAReplyArrives() {
        var state by mutableStateOf(shortChat())
        val quoted = mutableListOf<String>()
        compose.setContent { MaterialTheme { Chat(state, LazyListState(), onQuote = { quoted += it }) } }

        compose.onNodeWithContentDescription("Quote message").performClick()
        assertEquals(listOf("answer"), quoted)

        compose.onNodeWithText("A question").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Edit").assertExists()
        compose.onNodeWithContentDescription("Quote").performClick()
        assertEquals(listOf("answer", "question"), quoted)

        compose.mainClock.autoAdvance = false
        state = state.copy(streamingState = StreamingState.Starting)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("A question").performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("Copy").assertExists()
        compose.onNodeWithContentDescription("Edit").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }

    /** TalkBack reads out every tap a message offers, so a tap must exist only where it works. */
    @Test
    fun tapsThatDoNothingAreNotAnnounced() {
        compose.setContent { MaterialTheme { Chat(shortChat(), LazyListState()) } }

        val answer = compose.onNodeWithText("An answer", useUnmergedTree = true)
        assertTrue(
            "an answer has no tap of its own",
            answer.fetchSemanticsNode().let { node -> generateSequence(node) { it.parent } }
                .none { it.config.contains(SemanticsActions.OnClick) }
        )
        compose.onNodeWithText("A question").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("Copy").assertExists()
    }

    @Test
    fun aClosingQuoteKeepsItsLabel() {
        val chat = shortChat()
        var quoted by mutableStateOf<Message?>(chat.messages.last().message)
        compose.setContent { MaterialTheme { Chat(chat, LazyListState(), quoted = quoted) } }
        compose.onNodeWithText("Assistant").assertExists()

        compose.mainClock.autoAdvance = false
        quoted = null
        repeat(6) {
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText("System").assertDoesNotExist()
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Assistant").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }

    /** The composer's height is what lifts messages like "Message copied" above it. */
    @Test
    fun theComposerReportsItsHeight() {
        var height = 0
        compose.setContent {
            MaterialTheme { Chat(shortChat(), LazyListState(), onComposerHeight = { height = it }) }
        }
        compose.waitForIdle()

        assertTrue("height=$height", height >= with(compose.density) { 48.dp.roundToPx() })
    }

    /** A notice like "Message bookmarked" opened under or over the jump button. */
    @Test
    fun theJumpButtonMakesRoomForANotice() {
        val state = longChat()
        val listState = LazyListState()
        var notice by mutableStateOf(0)
        compose.setContent { MaterialTheme { Chat(state, listState, notice = { notice }) } }
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.5f) }
        compose.waitForIdle()
        val button = compose.onNodeWithContentDescription("Scroll to bottom")
        val before = button.fetchSemanticsNode().boundsInRoot.bottom

        notice = with(compose.density) { 80.dp.roundToPx() }
        compose.waitForIdle()
        val lifted = before - button.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("lifted by $lifted of $notice px", lifted >= notice * 0.75f)

        notice = 0
        compose.waitForIdle()
        assertEquals(before, button.fetchSemanticsNode().boundsInRoot.bottom, 1f)
    }

    @Composable
    private fun Chat(
        state: ChatUiState.Success,
        listState: LazyListState,
        quoted: Message? = null,
        onQuote: (String) -> Unit = {},
        onComposerHeight: (Int) -> Unit = {},
        notice: () -> Int = { 0 }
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
            onCancelEdit = {},
            onQuoteMessage = onQuote,
            quotedMessage = quoted,
            onComposerHeightChange = onComposerHeight,
            noticeHeightPx = notice
        )
    }

    private fun shortChat() = longChat().copy(
        conversationId = "short",
        messages = listOf(
            Message(id = "question", conversationId = "short", role = MessageRole.USER, content = "A question"),
            Message(id = "answer", conversationId = "short", role = MessageRole.ASSISTANT, content = "An answer")
        ).map { MessageUiItem(message = it, showActions = true) }
    )

    private fun longChat(): ChatUiState.Success {
        val messages = List(40) { index ->
            Message(
                id = "m$index",
                conversationId = "c",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Message $index. " + "A few more words to fill the line. ".repeat(12)
            )
        }
        return ChatUiState.Success(
            conversationId = "c",
            conversationTitle = "Long chat",
            providerName = "Test",
            modelName = "model",
            messages = messages.map { MessageUiItem(message = it, showActions = true) },
            hapticsEnabled = false
        )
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
                        fontSizePx = 16f,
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

    private fun page(view: View): MathWebView? = when (view) {
        is MathWebView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { page(view.getChildAt(it)) }
        else -> null
    }

    /** Each scroll back used to start a new web page and run the equation library again. */
    @Test
    fun anEquationScrolledAwayComesBackAsItWas() {
        val listState = LazyListState()
        lateinit var root: View
        compose.setContent {
            root = LocalView.current
            MaterialTheme {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(40, contentType = { if (it == 0) "equation" else "text" }) { index ->
                        if (index == 0) MarkdownText(markdown = "\$\$c = \\frac{a}{b}\$\$")
                        else Text("Line $index", Modifier.height(100.dp))
                    }
                }
            }
        }
        compose.waitUntil(30_000) { compose.runOnUiThread { page(root)?.isPageReady == true } }
        val shown = compose.runOnUiThread { page(root) }

        compose.runOnIdle { listState.requestScrollToItem(30) }
        assertNull("test precondition: the equation left the screen", compose.runOnIdle { page(root) })
        compose.runOnIdle { listState.requestScrollToItem(0) }

        compose.runOnIdle {
            assertSame("a new page was started", shown, page(root))
            assertTrue("the equation loaded again", shown!!.isPageReady)
            assertEquals("the equation stayed hidden", 1f, shown.alpha, 0f)
        }
    }

    /** Large text used to push the top of a fraction out of its box. */
    @Test
    fun equationGrowsWithTheTextSizeAndSitsInTheMiddle() {
        lateinit var root: View
        var textSize = 0f
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    root = LocalView.current
                    // Android scales large text less than small text: 16sp is 23dp here, not 24dp.
                    textSize = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toDp().value }
                    MarkdownText(markdown = "So:\n\n\$\$c = \\frac{699}{26} \\approx 26.9\$\$\n\nDone.")
                }
            }
        }
        var found = ""
        compose.waitUntil(30_000) {
            val answered = CountDownLatch(1)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val web = page(root) ?: return@runOnMainSync answered.countDown()
                web.evaluateJavascript(
                    """(function() {
                        var math = document.getElementById('math');
                        if (!math || !math.querySelector('.katex')) return '';
                        if (getComputedStyle(math).opacity !== '1') return '';
                        var box = math.getBoundingClientRect();
                        return [getComputedStyle(document.body).fontSize, box.top, innerHeight - box.bottom,
                            Number(document.fonts.check('italic 16px KaTeX_Math'))].join(' ');
                    })()"""
                ) {
                    found = it.orEmpty().trim('"')
                    answered.countDown()
                }
            }
            answered.await(5, TimeUnit.SECONDS)
            // Wait for the height that follows the first measurement, too.
            // The box starts at an estimated height and takes the measured one a moment later.
            found.isNotEmpty() && found.split(' ').drop(1).map(String::toFloat).let { (top, bottom) ->
                top >= 7f && bottom >= 7f && abs(top - bottom) <= 2f
            }
        }
        val (size, _, _, letters) = found.split(' ')
        assertEquals("shown before its letters were loaded", "1", letters)
        assertTrue("test precondition: large text", textSize > 20f)
        assertEquals("the equation is not the size of the text", textSize, size.removeSuffix("px").toFloat(), 0.1f)
    }
}
