package com.materialchat.ui.whatsnew

import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.ui.theme.MaterialChatTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The "What's new" sheet with the notes that ship in the app. Screenshots go to the CI evidence. */
@RunWith(AndroidJUnit4::class)
class WhatsNewSheetTest {
    @get:Rule val compose = createComposeRule()

    private val releases = runBlocking {
        WhatsNew.load(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    @Test
    fun gotItClosesTheSheet() {
        var dismissals = 0
        compose.setContent {
            MaterialChatTheme(themeMode = AppPreferences.ThemeMode.LIGHT, dynamicColor = false) {
                WhatsNewSheet(releases = releases.take(1), onDismiss = { dismissals++ })
            }
        }
        compose.onNodeWithText(releases.first().sections.first().items.first()).assertIsDisplayed()
        compose.onNodeWithText("Got it").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { dismissals > 0 }
        assertEquals(1, dismissals)
    }

    @Test
    fun fullHistoryScrollsUnderTheButtonLight() = showHistory(AppPreferences.ThemeMode.LIGHT, "light")

    @Test
    fun fullHistoryScrollsUnderTheButtonDark() = showHistory(AppPreferences.ThemeMode.DARK, "dark")

    private fun showHistory(mode: AppPreferences.ThemeMode, name: String) {
        compose.setContent {
            MaterialChatTheme(themeMode = mode, dynamicColor = false) {
                Surface(
                    modifier = Modifier.width(360.dp).height(620.dp).testTag("host"),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    WhatsNewContent(releases = releases, onDone = {})
                }
            }
        }
        compose.onNodeWithText("Got it").assertIsDisplayed()
        save("$name-top")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(releases.lastIndex)
        compose.onNodeWithText(releases.last().sections.last().items.last()).assertIsDisplayed()
        compose.onNodeWithText("Got it").assertIsDisplayed()
        save("$name-end")
    }

    private fun save(name: String) {
        val bitmap = compose.onNodeWithTag("host").captureToImage().asAndroidBitmap()
        val root = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val directory = File(root, "whats-new").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
