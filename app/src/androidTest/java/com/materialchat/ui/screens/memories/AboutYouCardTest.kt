package com.materialchat.ui.screens.memories

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.ui.theme.MaterialChatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The "About you" card on a phone-width surface: empty state, a long profile collapsed to a few
 * lines with "Show all", expanding, editing, and the actions all fitting on one row. Captures are
 * saved as CI evidence in the about-you-card folder.
 */
@RunWith(AndroidJUnit4::class)
class AboutYouCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val longProfile = """
## Preferences
- Prefers concise answers with code first (2026-11-20)
- Uses metric units (2026-10-02)
## About them
- Android developer working in Kotlin and Jetpack Compose (2026-12-01)
- Lives in France, writes in English and French (2026-11-11)
## Projects and interests
- Building MaterialChat, an LLM chat client (2026-12-06)
- Planning a trip to Lisbon in March (2026-12-01)
## Notable past topics
- Room migrations and FTS (2026-11-28)
    """.trimIndent()

    @Test
    fun disabledHistoryDisablesBuilding() {
        setCard(AboutYouUiState(profile = "", chatHistoryEnabled = false))
        compose.onNodeWithText("Build now").assertIsNotEnabled()
        compose.onNodeWithText("Not shared · Reference chat history is off").assertIsDisplayed()
    }

    @Test
    fun emptyCardOffersBuildNow() {
        var rebuilds = 0
        setCard(AboutYouUiState(profile = ""), onRebuild = { rebuilds++ })
        compose.onNodeWithText("About you").assertIsDisplayed()
        compose.onNodeWithText("Build now").assertIsDisplayed().performClick()
        assertEquals(1, rebuilds)
        saveEvidence("empty", capture())
    }

    @Test
    fun longProfileCollapsesExpandsAndEdits() {
        var saved: String? = null
        var state by mutableStateOf(AboutYouUiState(profile = longProfile, builtAt = 1_764_979_200_000L, searchableChats = 412))
        compose.setContent {
            MaterialChatTheme(themeMode = AppPreferences.ThemeMode.LIGHT, dynamicColor = false) {
                Box(Modifier.width(360.dp).padding(16.dp).testTag("host")) {
                    AboutYouCard(
                        state = state,
                        onSave = { saved = it; state = state.copy(profile = it) },
                        onRebuild = {},
                        onClear = {}
                    )
                }
            }
        }
        compose.waitForIdle()
        // Markup is rendered, never shown raw.
        compose.onNodeWithText("## Preferences", substring = true).assertDoesNotExist()
        compose.onNodeWithText("• Prefers concise answers", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cloud models can search all 412 of your past chats").assertIsDisplayed()
        val collapsed = capture()
        saveEvidence("collapsed", collapsed)
        // Actions sit on one row inside the card at phone width.
        val tops = listOf("Clear", "Edit", "Update").map {
            compose.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot().top
        }
        assertEquals("actions must share one row: $tops", 1, tops.distinct().size)
        compose.onNodeWithText("Show all").assertIsDisplayed().performClick()
        compose.waitForIdle()
        val expanded = capture()
        saveEvidence("expanded", expanded)
        assertTrue("expanding must grow the card", expanded.height > collapsed.height)
        compose.onNodeWithText("Show less").assertIsDisplayed()

        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("Edit About you").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("- Likes tea")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals("- Likes tea", saved)
        compose.onNodeWithText("• Likes tea").assertIsDisplayed()
    }

    private fun setCard(state: AboutYouUiState, onRebuild: () -> Unit = {}) {
        compose.setContent {
            MaterialChatTheme(themeMode = AppPreferences.ThemeMode.LIGHT, dynamicColor = false) {
                Box(Modifier.width(360.dp).padding(16.dp).testTag("host")) {
                    AboutYouCard(state = state, onSave = {}, onRebuild = onRebuild, onClear = {})
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(): Bitmap = compose.onNodeWithTag("host").captureToImage().asAndroidBitmap()

    private fun saveEvidence(name: String, bitmap: Bitmap) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "about-you-card")
        else File(instrumentation.targetContext.getExternalFilesDir(null), "about-you-card")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
