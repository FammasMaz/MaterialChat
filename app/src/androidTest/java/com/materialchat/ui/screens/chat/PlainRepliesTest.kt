package com.materialchat.ui.screens.chat

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.ui.theme.MaterialChatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** "Replies without bubbles": the reply sits on the page, the user's message keeps its bubble. */
@RunWith(AndroidJUnit4::class)
class PlainRepliesTest {
    @get:Rule val compose = createComposeRule()

    private val question = "Which one should I pick?"
    private val answer = "Pick the first one"
    private val reply = """
        |$answer
        |
        || Option | Price | Battery |
        || --- | --- | --- |
        || First | 299 | 12 h |
        || Second | 349 | 9 h |
        |
        |```kotlin
        |val pick = options.first()
        |```
    """.trimMargin()

    @Test fun lightRepliesSitOnThePage() = verify(AppPreferences.ThemeMode.LIGHT, plain = true)

    @Test fun darkRepliesSitOnThePage() = verify(AppPreferences.ThemeMode.DARK, plain = true)

    @Test fun repliesKeepTheirBubbleByDefault() = verify(AppPreferences.ThemeMode.LIGHT, plain = false)

    private fun verify(mode: AppPreferences.ThemeMode, plain: Boolean) {
        var page = 0
        compose.setContent {
            MaterialChatTheme(themeMode = mode, dynamicColor = false, plainReplies = plain) {
                page = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    MessageList(
                        messages = listOf(
                            Message(id = "q", conversationId = "c", role = MessageRole.USER, content = question),
                            Message(id = "a", conversationId = "c", role = MessageRole.ASSISTANT, content = reply)
                        ).map { MessageUiItem(message = it, showActions = true) },
                        listState = LazyListState(),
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
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        save("replies-${if (plain) "plain" else "bubble"}-${mode.name.lowercase()}", bitmap)

        // Just left of the text: bubble padding when there is a bubble, the page when there is not.
        assertNotEquals("the user's message keeps its bubble", page, bitmap.leftOf(question))
        if (plain) assertEquals("the reply sits on the page", page, bitmap.leftOf(answer))
        else assertNotEquals("the reply has a bubble by default", page, bitmap.leftOf(answer))
    }

    private fun Bitmap.leftOf(text: String): Int {
        val bounds = compose.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        return getPixel(bounds.left.toInt() - 4, bounds.center.y.toInt())
    }

    private fun save(name: String, bitmap: Bitmap) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "plain-replies")
        else File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "plain-replies")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
