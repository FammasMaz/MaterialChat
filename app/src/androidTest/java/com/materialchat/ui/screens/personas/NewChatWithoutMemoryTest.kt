package com.materialchat.ui.screens.personas

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Persona
import com.materialchat.ui.screens.chat.ContextWindowUsage
import com.materialchat.ui.screens.chat.components.ChatTopBar
import com.materialchat.ui.screens.personas.components.PersonaPickerSheet
import com.materialchat.ui.screens.personas.components.personaColor
import com.materialchat.ui.theme.MaterialChatTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Long-press New chat → "New chat without memory": the option is in the sheet and fires, the
 * flag survives a real Room round trip, and the chat header shows "Memory off".
 */
@RunWith(AndroidJUnit4::class)
class NewChatWithoutMemoryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sheetOffersNewChatWithoutMemory() {
        var started = 0
        compose.setContent {
            MaterialTheme {
                PersonaPickerSheet(
                    personas = emptyList(),
                    isVisible = true,
                    onDismiss = {},
                    onPersonaSelected = {},
                    onNoPersona = {},
                    onNewChatWithoutMemory = { started++ }
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Doesn't use or update your memories and past chats").assertIsDisplayed()
        // The clickable row merges its texts, so this node is the whole row inside the sheet window.
        // Compose can't capture dialog windows below API 28; the assertions above still run there.
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            saveBitmap("new-chat-without-memory-row", compose.onNodeWithText("New chat without memory").captureToImage().asAndroidBitmap())
        }
        compose.onNodeWithText("New chat without memory").performClick()
        compose.waitForIdle()
        assertEquals(1, started)
    }

    @Test
    fun noPersonaStartsAPlainChat() {
        val started = mutableListOf<String>()
        compose.setContent {
            MaterialChatTheme(themeMode = AppPreferences.ThemeMode.DARK, dynamicColor = false) {
                PersonaPickerSheet(
                    personas = listOf(Persona(name = "Pirate", systemPrompt = "Arr", description = "Talks like one")),
                    isVisible = true,
                    onDismiss = { started += "dismissed" },
                    onPersonaSelected = { started += it.name },
                    onNoPersona = { started += "plain" },
                    onNewChatWithoutMemory = {}
                )
            }
        }
        compose.waitForIdle()
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            // Not its root: only from the dialog node down is the sheet's own window captured.
            val sheet = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
            saveBitmap("new-chat-sheet", sheet)
            assertNotEquals("the picture is blank", sheet.getPixel(sheet.width / 2, 1), sheet.getPixel(sheet.width / 2, sheet.height - 1))
        }
        // Not a touch: on a small screen the half-open sheet leaves the last row below the edge.
        compose.onNodeWithText("No persona").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Pirate").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(listOf("plain", "Pirate"), started)
    }

    @Test
    fun personaTilesFollowTheTheme() {
        var light = Color.Unspecified
        var dark = Color.Unspecified
        val persona = Persona(name = "Pirate", systemPrompt = "Arr")
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) { light = personaColor(persona) }
            MaterialTheme(colorScheme = darkColorScheme()) { dark = personaColor(persona) }
        }
        compose.runOnIdle {
            assertTrue("light tile $light", light.luminance() > 0.5f)
            assertTrue("dark tile $dark", dark.luminance() < 0.2f)
        }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test
    fun headerShowsMemoryOffChip() {
        compose.setContent {
            MaterialTheme {
                ChatTopBar(
                    title = "Fresh start",
                    isEphemeral = false,
                    isMemoryOff = true,
                    isArchived = false,
                    modelName = "gpt",
                    providerName = "Cloud",
                    isStreaming = false,
                    availableModels = emptyList(),
                    isLoadingModels = false,
                    contextWindowUsage = ContextWindowUsage(),
                    onNavigateBack = {},
                    onExportClick = {},
                    onModelSelected = {},
                    onLoadModels = {}
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Memory off").assertIsDisplayed()
        saveScreenshot("chat-header-memory-off")
    }

    @Test
    fun flagSurvivesTheDatabase() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MaterialChatDatabase::class.java).build()
        try {
            db.conversationDao().insert(
                ConversationEntity(id = "c", title = "t", providerId = null, modelName = "m", memoryDisabled = true, createdAt = 1, updatedAt = 1)
            )
            assertTrue(db.conversationDao().getConversationById("c")!!.memoryDisabled)
        } finally {
            db.close()
        }
    }

    private fun saveBitmap(name: String, bitmap: Bitmap) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "new-chat-without-memory")
        else File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "new-chat-without-memory")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun saveScreenshot(name: String) {
        // The bottom sheet is its own window, so there can be two roots; capture the visible one.
        val roots = compose.onAllNodes(isRoot())
        val index = roots.fetchSemanticsNodes().withIndex().maxBy { it.value.size.width * it.value.size.height }.index
        val bitmap = roots[index].captureToImage().asAndroidBitmap()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "new-chat-without-memory")
        else File(instrumentation.targetContext.getExternalFilesDir(null), "new-chat-without-memory")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
