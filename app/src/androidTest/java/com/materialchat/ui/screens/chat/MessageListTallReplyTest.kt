package com.materialchat.ui.screens.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A wide table at the end of a very long reply must scroll sideways like one in a short reply.
 *
 * The bubble's corners are unequal, so clipping it to its shape made Compose hit-test every
 * touch by intersecting a 0.01px square with the outline path. Past about 8192px down the
 * bubble that square rounds away to nothing, every touch counted as "outside the clip", and
 * nothing inside the lower part of a long reply received gestures any more.
 */
@RunWith(AndroidJUnit4::class)
class MessageListTallReplyTest {
    @get:Rule val compose = createComposeRule()

    private val table = buildString {
        val columns = 0 until 8
        appendLine(columns.joinToString(" | ", "| ", " |") { "Column $it" })
        appendLine(columns.joinToString(" | ", "| ", " |") { "---" })
        repeat(3) { row -> appendLine(columns.joinToString(" | ", "| ", " |") { "r${row}c$it" }) }
    }

    private fun showReply(content: String): LazyListState {
        // Opens at the end of the reply, where the table is.
        val listState = LazyListState(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 1_000_000)
        val messages = listOf(
            Message(id = "q", conversationId = "c", role = MessageRole.USER, content = "Compare them"),
            Message(id = "a", conversationId = "c", role = MessageRole.ASSISTANT, content = content)
        )
        compose.setContent {
            MaterialTheme {
                MessageList(
                    messages = messages.map { MessageUiItem(message = it, showActions = true) },
                    listState = listState,
                    onCopyMessage = {},
                    onRegenerateResponse = {},
                    onBranchFromMessage = {},
                    onRedoWithModel = {},
                    onBookmarkToggle = {},
                    onBookmarkLongPress = {},
                    bookmarkedMessageIds = emptySet(),
                    onNavigatePrevious = {},
                    onNavigateNext = {},
                    onQuoteMessage = {},
                    hapticsEnabled = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        compose.waitForIdle()
        return listState
    }

    private fun tableNode() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange),
        useUnmergedTree = true
    )

    private fun tableScroll(): Float = tableNode().fetchSemanticsNode()
        .config[SemanticsProperties.HorizontalScrollAxisRange].value()

    private fun assertTableSwipes() {
        assertEquals("test precondition: the table starts unscrolled", 0f, tableScroll(), 0f)
        tableNode().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertTrue("the table must scroll sideways, scroll=${tableScroll()}", tableScroll() > 0f)
    }

    @Test
    fun tableScrollsInAShortReply() {
        showReply("Here you go:\n\n$table")
        assertTableSwipes()
    }

    @Test
    fun tableScrollsAtTheEndOfAVeryLongReply() {
        val listState = showReply(
            (0 until 900).joinToString("\n", postfix = "\n\n") { "Line $it of a long answer" } + table
        )
        val replyHeight = listState.layoutInfo.visibleItemsInfo.last().size
        assertTrue("test precondition: the reply must be taller than 9000px, was $replyHeight", replyHeight > 9_000)
        assertTableSwipes()
    }
}
