package com.materialchat.ui.screens.chat.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.R
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.ui.components.ExpressiveSwitch
import com.materialchat.ui.screens.chat.MessageUiItem
import com.materialchat.ui.theme.LocalControlShapeStyle
import com.materialchat.ui.theme.MaterialChatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Device acceptance for the chat-window pass:
 *  - the folding masthead no longer drags the messages with it (HoldListPositionAcrossTopInset),
 *    with a control run proving the same layout WITHOUT the hold does lurch;
 *  - a streaming reply and an in-progress thinking block show the stock M3 Expressive
 *    LoadingIndicator, and both disappear once the reply settles.
 * Screenshots go to the instrumentation's additional output for visual review.
 */
@RunWith(AndroidJUnit4::class)
class ChatStreamingSurfaceTest {
    @get:Rule val compose = createComposeRule()

    private fun rowTopAfterFold(
        hold: Boolean,
        startIndex: Int = 20,
        probeRow: Int = 24,
        probeBottom: Boolean = false
    ): Pair<Float, Float> {
        var expanded by mutableStateOf(true)
        val listState = LazyListState(firstVisibleItemIndex = startIndex)
        compose.setContent {
            MaterialTheme {
                val header by animateDpAsState(
                    targetValue = if (expanded) 168.dp else 64.dp,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "testHeader"
                )
                val density = LocalDensity.current
                if (hold) {
                    HoldListPositionAcrossTopInset(listState) { with(density) { header.toPx() } }
                }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(header))
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        items(count = 120) { index ->
                            Text(
                                "Row $index",
                                Modifier.fillMaxWidth().height(48.dp).testTag("row-$index")
                            )
                        }
                    }
                }
            }
        }
        fun probe(): Float = compose.onNodeWithTag("row-$probeRow").fetchSemanticsNode().boundsInRoot
            .let { if (probeBottom) it.bottom else it.top }
        compose.waitForIdle()
        val before = probe()
        expanded = false
        compose.waitForIdle()
        val collapsed = probe()
        expanded = true
        compose.waitForIdle()
        val reexpanded = probe()
        return (collapsed - before) to (reexpanded - before)
    }

    @Test
    fun foldingHeaderDoesNotMoveMessages() {
        val (afterCollapse, afterExpand) = rowTopAfterFold(hold = true)
        val tolerance = with(compose.density) { 2.dp.toPx() }
        assertTrue("collapse moved the row by ${afterCollapse}px", abs(afterCollapse) <= tolerance)
        assertTrue("re-expand moved the row by ${afterExpand}px", abs(afterExpand) <= tolerance)
    }

    @Test
    fun foldingHeaderAtTheListEndKeepsTheLastMessagePinned() {
        // At the end the list refills the grown viewport itself; the hold must not add a
        // second correction that pushes the last lines below the viewport.
        val (afterCollapse, afterExpand) = rowTopAfterFold(
            hold = true,
            startIndex = 119,
            probeRow = 119,
            probeBottom = true
        )
        val tolerance = with(compose.density) { 2.dp.toPx() }
        assertTrue("collapse moved the last row by ${afterCollapse}px", abs(afterCollapse) <= tolerance)
        assertTrue("re-expand moved the last row by ${afterExpand}px", abs(afterExpand) <= tolerance)
    }

    @Test
    fun withoutTheHoldTheFoldDragsMessages() {
        // Control: proves the scenario above really exercises the lurch the hold removes.
        val (afterCollapse, _) = rowTopAfterFold(hold = false)
        val fold = with(compose.density) { (168.dp - 64.dp).toPx() }
        assertEquals(-fold, afterCollapse, with(compose.density) { 2.dp.toPx() })
    }

    @Test
    fun streamingReplyShowsExpressiveTailIndicatorUntilSettled() {
        var message by mutableStateOf(
            Message(
                id = "assistant-stream",
                conversationId = "conv",
                role = MessageRole.ASSISTANT,
                content = "Streaming replies now end in the Material 3 Expressive loading indicator.",
                isStreaming = true
            )
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                MessageBubble(messageItem = MessageUiItem(message = message), onCopy = {}, hapticsEnabled = false)
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag(STREAMING_TAIL_INDICATOR_TAG, useUnmergedTree = true).assertExists()
        saveEvidence("streaming-reply")

        message = message.copy(isStreaming = false)
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag(STREAMING_TAIL_INDICATOR_TAG, useUnmergedTree = true).assertDoesNotExist()
        saveEvidence("settled-reply")
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun aGrowingReplyKeepsItsRoundCorners() {
        var message by mutableStateOf(
            Message(id = "m", conversationId = "c", role = MessageRole.ASSISTANT, content = "Short.")
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(background = Color.White)) {
                Surface(Modifier.fillMaxSize(), color = Color.White) {
                    MessageBubble(messageItem = MessageUiItem(message = message), onCopy = {}, hapticsEnabled = false)
                }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        message = message.copy(content = "A longer reply.\n".repeat(12).trim())
        val white = android.graphics.Color.WHITE
        val heights = mutableSetOf<Int>()
        repeat(12) {
            compose.mainClock.advanceTimeByFrame()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dp = compose.density.density
            // Down the middle of the text column: the last bubble pixel is its bottom edge.
            val middle = (60 * dp).toInt()
            val bottom = (image.height - 1 downTo 0).first { y -> image.getPixel(middle, y) != white }
            val edge = (0 until image.width).first { x -> image.getPixel(x, bottom - (40 * dp).toInt()) != white }
            heights += bottom
            assertEquals("square corner at height $bottom", white, image.getPixel(edge + 1, bottom - 1))
            if (it == 5) saveEvidence("growing-reply")
        }
        assertTrue("the bubble was not caught while growing: $heights", heights.size > 3)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun theMarkUnderAGrowingReplyIsNeverCutOff() {
        var message by mutableStateOf(
            Message(id = "m", conversationId = "c", role = MessageRole.ASSISTANT, content = "One line.", isStreaming = true)
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                MessageBubble(messageItem = MessageUiItem(message = message), onCopy = {}, hapticsEnabled = false)
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        message = message.copy(content = "One line.\n" + "And one more line.\n".repeat(8).trim())
        val positions = mutableSetOf<Int>()
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            val mark = compose.onNodeWithTag(STREAMING_TAIL_INDICATOR_TAG, useUnmergedTree = true).fetchSemanticsNode()
            // The bounds leave out what a parent cuts off; the size does not.
            assertEquals("cut off in frame $it", mark.size.height.toFloat(), mark.boundsInRoot.height, 1f)
            positions += mark.boundsInRoot.top.toInt()
            if (it == 10) saveEvidence("growing-reply-mark")
        }
        assertTrue("the reply was not caught while growing: $positions", positions.size > 5)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun textSavedAfterTheReplyFinishedIsStillShown() {
        var message by mutableStateOf(
            Message(id = "m", conversationId = "c", role = MessageRole.ASSISTANT, content = "The answer", isStreaming = true)
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                MessageBubble(messageItem = MessageUiItem(message = message), onCopy = {}, hapticsEnabled = false)
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        message = message.copy(isStreaming = false)
        compose.mainClock.advanceTimeBy(2_000)
        message = message.copy(content = "The answer is 42.")
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("The answer is 42.", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(STREAMING_TAIL_INDICATOR_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun speedFiguresCloseWithoutSnapping() {
        var open by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                MessageActionRow(
                    specs = emptyList(),
                    onAction = {},
                    stats = MessageSpeedStats(tps = "42 tok/s", total = "11s"),
                    statsExpanded = open,
                    onToggleStats = {},
                    bookmark = null,
                    elapsedLabel = null,
                    hapticsEnabled = false
                )
            }
        }
        fun width() = compose.onNode(hasClickAction()).fetchSemanticsNode().size.width
        compose.mainClock.advanceTimeBy(1_000)
        val wide = width()
        open = false
        val steps = List(60) { compose.mainClock.advanceTimeByFrame(); width() }
        val icon = with(compose.density) { 40.dp.roundToPx() }
        assertTrue("the figures were never shown: $wide", wide > icon * 2)
        assertEquals("closed width", icon.toFloat(), steps.last().toFloat(), 2f)
        val biggest = (listOf(wide) + steps).zipWithNext { a, b -> a - b }.max()
        assertTrue("shrank by $biggest px in one frame, from $wide: $steps", biggest < (wide - icon) / 2)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun thinkingPhaseShowsExpressiveIndicatorInHeader() {
        var message by mutableStateOf(
            Message(
                id = "assistant-thinking",
                conversationId = "conv",
                role = MessageRole.ASSISTANT,
                content = "",
                thinkingContent = "Weighing the options before answering.",
                isStreaming = true
            )
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                MessageBubble(messageItem = MessageUiItem(message = message), onCopy = {}, hapticsEnabled = false)
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag(THINKING_INDICATOR_TAG, useUnmergedTree = true).assertExists()
        saveEvidence("thinking-phase")

        message = message.copy(content = "Answer.", isStreaming = false)
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag(THINKING_INDICATOR_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun composerOnlySendsReadyTextAndStopsOnce() {
        var draft by mutableStateOf("")
        var streaming by mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialChatTheme(hapticsEnabled = false) {
                assertEquals(AppPreferences.ControlShapeStyle.EXPRESSIVE, LocalControlShapeStyle.current)
                Surface(Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        MessageInput(
                            inputText = draft,
                            isStreaming = streaming,
                            canSend = draft.isNotBlank() && !streaming,
                            onInputChange = { draft = it },
                            onSend = {
                                actions += "send:$draft"
                                draft = ""
                                streaming = true
                            },
                            onCancel = {
                                actions += "stop"
                                streaming = false
                            },
                            hapticsEnabled = false
                        )
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun button(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
        val idle = button(R.string.chat_send_message_disabled)
        val send = button(R.string.chat_send_message)
        val stop = button(R.string.chat_stop_generating)
        idle.assertIsDisplayed().assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        saveEvidence("composer-idle")

        compose.onNode(hasSetTextAction()).performTextInput("Test message")
        send.assertIsDisplayed().assertIsEnabled()
        stop.assertDoesNotExist()
        saveEvidence("composer-ready")
        send.performTouchInput { click() }

        stop.assertIsDisplayed().assertIsEnabled()
        send.assertDoesNotExist()
        compose.onNodeWithContentDescription("Image actions").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(listOf("send:Test message"), actions) }
        saveEvidence("composer-streaming")
        stop.performTouchInput { click() }

        idle.assertIsDisplayed().assertIsNotEnabled()
        stop.assertDoesNotExist()
        compose.onNode(hasSetTextAction()).assertIsEnabled()
        compose.runOnIdle { assertEquals(listOf("send:Test message", "stop"), actions) }
        saveEvidence("composer-stopped")
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun beautifulTopBarSwitchesModelsByTouchUnlessStreaming() {
        val models = listOf("openai/gpt-4.1", "openai/gpt-5").map { AiModel(id = it, providerId = "test") }
        var current by mutableStateOf(models.first())
        var streaming by mutableStateOf(false)
        val selections = mutableListOf<String>()
        compose.setContent {
            MaterialChatTheme(hapticsEnabled = false) {
                ChatTopBar(
                    title = "Weekend plans",
                    modelName = current.id,
                    providerName = "Test",
                    isStreaming = streaming,
                    availableModels = models,
                    isLoadingModels = false,
                    beautifulModelNamesEnabled = true,
                    onNavigateBack = {},
                    onExportClick = {},
                    onModelSelected = {
                        selections += it.id
                        current = it
                    },
                    onLoadModels = {}
                )
            }
        }
        compose.onNodeWithText("OpenAI").assertIsDisplayed().assertIsEnabled()
        val initial = compose.onNodeWithText("GPT 4.1").assertIsDisplayed().assertIsEnabled()
        saveEvidence("top-bar-beautiful-models")
        initial.performTouchInput { click() }
        compose.onNode(hasText("GPT 5") and hasAnyAncestor(isPopup()))
            .assertIsDisplayed().performTouchInput { click() }

        // The closing menu briefly contains the same label as the updated badge.
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty()
        }
        val selected = compose.onNodeWithText("GPT 5").assertIsDisplayed().assertIsEnabled()
        compose.runOnIdle {
            assertEquals(listOf(models.last().id), selections)
            streaming = true
        }
        compose.onNodeWithText("OpenAI").assertIsNotEnabled()
        selected.assertIsNotEnabled().performTouchInput { click() }
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(models.last().id), selections) }
        saveEvidence("top-bar-streaming")
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun foldedTitleIsAFullSizeButtonThatUnfoldsTheHeader() {
        lateinit var header: ChatHeaderScrollState
        compose.setContent {
            MaterialChatTheme(hapticsEnabled = false) {
                header = rememberChatHeaderScrollState()
                ChatTopBar(
                    title = "Weekend plans",
                    modelName = "openai/gpt-5",
                    providerName = "Test",
                    isStreaming = false,
                    availableModels = emptyList(),
                    isLoadingModels = false,
                    onNavigateBack = {},
                    onExportClick = {},
                    onModelSelected = {},
                    onLoadModels = {},
                    headerScrollState = header
                )
            }
        }
        compose.runOnIdle {
            header.nestedScrollConnection.onPostScroll(Offset(0f, -5_000f), Offset.Zero, NestedScrollSource.UserInput)
        }
        val folded = compose.onNodeWithContentDescription("Weekend plans. Tap to expand header")
        folded.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHeightIsAtLeast(48.dp)
        saveEvidence("top-bar-folded")
        folded.performTouchInput { click() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(false, header.isCollapsed) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun redoSheetMarksTheCurrentModelAndPicksAnother() {
        val models = listOf("gpt-4.1", "gpt-5").map { AiModel(id = it, providerId = "test") }
        val picked = mutableListOf<String>()
        compose.setContent {
            MaterialChatTheme(hapticsEnabled = false) {
                RedoModelPickerSheet(
                    isVisible = true,
                    models = models,
                    isLoading = false,
                    currentModelName = "gpt-4.1",
                    onModelSelected = { picked += it.id },
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("gpt-4.1").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("gpt-5").assertIsDisplayed().assertIsNotSelected().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf("gpt-5"), picked) }
    }

    @Test
    fun interactionSwitchTogglesOnAndOff() {
        var checked by mutableStateOf(false)
        compose.setContent {
            MaterialChatTheme(hapticsEnabled = false) {
                Surface(Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        ExpressiveSwitch(
                            checked = checked,
                            onCheckedChange = { checked = it },
                            modifier = Modifier.testTag("interaction-switch")
                        )
                    }
                }
            }
        }
        val toggle = compose.onNodeWithTag("interaction-switch")
        toggle.assertIsDisplayed().assertIsOff().performTouchInput { click() }
        toggle.assertIsOn()
        saveEvidence("interaction-switch-on")
        toggle.performTouchInput { click() }
        toggle.assertIsOff()
        saveEvidence("interaction-switch-off")
    }

    @Test
    fun fusionPickerScrollsPastLongModelListToJudgeAndStart() {
        val models = (1..30).map { AiModel(id = "Model $it", providerId = "test") }
        var judge by mutableStateOf<String?>(null)
        var starts = 0
        compose.setContent {
            MaterialChatTheme(hapticsEnabled = false) {
                FusionModelSelector(
                    isVisible = true,
                    models = models,
                    isLoading = false,
                    selectedModelIds = setOf(models[0].id, models[1].id),
                    judgeModelId = judge,
                    onModelToggle = {},
                    onJudgeModelSelect = { judge = it.id },
                    onStartFusion = { starts++ },
                    onDismiss = {}
                )
            }
        }
        // Expand the modal first: scrolling the list alone can leave its bottom off screen.
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipeUp() }
        list.performScrollToKey("start")
        val start = compose.onNodeWithText("Start fusion")
        start.assertIsDisplayed().assertIsNotEnabled()
        val lastJudge = compose.onNodeWithText(models.last().name)
        lastJudge.assertIsDisplayed().performTouchInput { click() }
        lastJudge.assertIsSelected()
        start.assertIsEnabled()
        // Compose can't capture dialog windows below API 28.
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            saveEvidence("fusion-judge-and-start", list)
        }
        start.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(models.last().id, judge)
            assertEquals(1, starts)
        }
    }

    private fun saveEvidence(name: String, node: SemanticsNodeInteraction = compose.onRoot()) {
        val bitmap = node.captureToImage().asAndroidBitmap()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "chat-streaming-surface")
        else File(instrumentation.targetContext.getExternalFilesDir(null), "chat-streaming-surface")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
