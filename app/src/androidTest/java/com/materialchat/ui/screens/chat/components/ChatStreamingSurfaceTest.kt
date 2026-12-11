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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.ui.screens.chat.MessageUiItem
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

    private fun saveEvidence(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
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
