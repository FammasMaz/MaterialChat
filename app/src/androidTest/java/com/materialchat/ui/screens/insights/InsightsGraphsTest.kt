package com.materialchat.ui.screens.insights

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.database.entity.ConversationEntity
import com.materialchat.data.local.database.entity.MessageEntity
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.InsightsData
import com.materialchat.domain.model.InsightsTimeRange
import com.materialchat.domain.usecase.GetConversationInsightsUseCase
import com.materialchat.ui.screens.insights.components.InsightsCards
import com.materialchat.ui.theme.MaterialChatTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Random

/** The Insights page on a real database: what is counted, what is left out, and how it looks. */
@RunWith(AndroidJUnit4::class)
class InsightsGraphsTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: MaterialChatDatabase
    private lateinit var insights: GetConversationInsightsUseCase
    private val rows = mutableListOf<MessageEntity>()

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, MaterialChatDatabase::class.java).build()
        insights = GetConversationInsightsUseCase(database.messageDao(), database.conversationDao())
    }

    @After
    fun tearDown() = database.close()

    private class Model(val name: String, val weight: Int, val firstMs: Int, val tokensPerSecond: Int)

    private val models = listOf(
        Model("openai/gpt-5.5", 9, 900, 72),
        Model("anthropic/claude-opus-4.6", 7, 1_600, 48),
        Model("google/gemini-3-flash", 5, 420, 190),
        Model("deepseek/deepseek-v4", 3, 2_300, 31),
        Model("qwen3-32b", 2, 700, 110)
    )

    /** 120 days of chats, about half of the evenings, with everything that must not count as speed. */
    private fun seed() = runBlocking {
        val random = Random(7)
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        for (daysAgo in 119 downTo 0) {
            val day = today.minusDays(daysAgo.toLong())
            val chat = "day-$daysAgo"
            var at = day.atTime(if (random.nextInt(4) == 0) 8 + random.nextInt(5) else 18 + random.nextInt(4), 5)
                .atZone(zone).toInstant().toEpochMilli()
            if (daysAgo == 0) at = day.atStartOfDay(zone).toInstant().toEpochMilli() + 1_000
            database.conversationDao().insert(
                ConversationEntity(id = chat, title = chat, providerId = null, modelName = "m", createdAt = at, updatedAt = at)
            )
            val turns = if (day.dayOfWeek.value >= 6) random.nextInt(3) else 1 + random.nextInt(6)
            repeat(turns) {
                at += 60_000
                add(chat, "USER", at, model = null)
                val model = pick(random)
                // Slowly faster over the months, with a natural spread.
                val first = (model.firstMs * (0.75 + random.nextDouble() * 0.7 + daysAgo / 300.0)).toLong()
                val tokens = 80 + random.nextInt(900)
                val writing = (tokens * 1000.0 / (model.tokensPerSecond * (0.8 + random.nextDouble() * 0.4))).toLong()
                // The first two weeks are from a version that stored no speeds.
                if (daysAgo > 105) add(chat, "ASSISTANT", at + 1_000, model.name, total = first + writing)
                else add(chat, "ASSISTANT", at + 1_000, model.name, first, first + writing, tokens)
            }
        }
        val now = today.minusDays(1).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val chat = "day-1"
        // The same model under its bare name.
        repeat(3) { add(chat, "ASSISTANT", now + it, "gpt-5.5", 800, 5_000, 300) }
        // One reply that hung for four minutes.
        add(chat, "ASSISTANT", now + 10, "google/gemini-3-flash", 240_000, 243_000, 500)
        // An image model, before and after its name was stored with it, and a picture that failed.
        repeat(6) { add(chat, "ASSISTANT", now + 20 + it, "openai/gpt-image-2", total = 95_000, images = PICTURE) }
        add(chat, "ASSISTANT", now + 30, "openai/gpt-5.5", total = 88_000, images = PICTURE)
        add(chat, "ASSISTANT", now + 31, "nano-banana", total = 60_000, content = "Image generation failed: no quota")
        // Stopped, in one piece, and by several models together.
        add(chat, "ASSISTANT", now + 40, "one-piece", 9_000, 9_010, 400)
        add(chat, "ASSISTANT", now + 41, "one-piece", 9_000, null, null)
        repeat(4) { add(chat, "ASSISTANT", now + 50 + it, "judge", 200, 1_000, 900, fusion = "{}") }
        // A branch holds copies of the messages before it.
        database.conversationDao().insert(
            ConversationEntity(id = "branch", title = "branch", providerId = null, modelName = "m", parentId = chat, createdAt = now, updatedAt = now)
        )
        val copies = rows.filter { it.conversationId == chat }.map { it.copy(id = "copy-${it.id}", conversationId = "branch") }
        (rows + copies).forEach { database.messageDao().insert(it) }
    }

    private fun pick(random: Random): Model {
        var at = random.nextInt(models.sumOf { it.weight })
        return models.first { at -= it.weight; at < 0 }
    }

    private fun add(
        chat: String, role: String, at: Long, model: String?, first: Long? = null, total: Long? = null, tokens: Int? = null,
        images: String? = null, content: String = "text", fusion: String? = null
    ) {
        rows += MessageEntity(
            id = "${rows.size}", conversationId = chat, role = role, content = content, imageAttachments = images, isStreaming = false,
            totalDurationMs = total, firstTokenLatencyMs = first, generatedTokenCount = tokens, modelName = model,
            fusionMetadata = fusion, createdAt = at
        )
    }

    private fun load(range: InsightsTimeRange): InsightsData = runBlocking { insights(range) }

    @Test
    fun picturesOutliersAndOldRepliesDoNotDecideModelSpeed() {
        seed()
        val all = load(InsightsTimeRange.ALL_TIME)

        assertEquals("a branch does not count its copies again", rows.size, all.messages)
        assertEquals(7, all.imagesMade)
        val used = all.modelUsage.map { it.modelName }
        assertTrue("no image model in $used", used.none { "image" in it || "banana" in it })
        assertEquals("one entry per model in $used", 7, used.size)
        assertEquals("openai/gpt-5.5", used.first())

        val speeds = all.modelSpeeds.associateBy { it.key }
        assertTrue("fusion and one-piece replies say nothing: ${speeds.keys}", "judge" !in speeds && "one-piece" !in speeds)
        assertEquals(5, speeds.size)
        assertEquals("the hung reply does not cost it the first place", "gemini-3-flash", speeds.values.minBy { it.firstTokenMs }.key)
        assertEquals("gemini-3-flash", speeds.values.maxBy { it.tokensPerSecond!! }.key)
        assertTrue(speeds.values.all { it.slowFirstTokenMs >= it.firstTokenMs })
        assertEquals(all.messages, all.byHour.sum())
        assertEquals(all.messages, all.byWeekday.sum())

        val week = load(InsightsTimeRange.WEEK)
        assertEquals(7, week.activity.size)
        assertTrue(week.messages in 1 until all.messages)
    }

    @Test
    fun wholePageInLightAndDarkAndWithPickedPoints() {
        seed()
        var data by mutableStateOf(load(InsightsTimeRange.ALL_TIME))
        var mode by mutableStateOf(AppPreferences.ThemeMode.LIGHT)
        var width by mutableStateOf(380.dp)
        var fontScale by mutableStateOf(1f)
        lateinit var layer: GraphicsLayer
        compose.setContent {
            layer = rememberGraphicsLayer()
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
                MaterialChatTheme(themeMode = mode, dynamicColor = false) {
                    // The emulator's screen is shorter than the page, so the page is drawn into a picture of its own.
                    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) {
                        Surface(
                            Modifier.requiredWidth(width).drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            },
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            InsightsCards(data, Modifier.padding(16.dp))
                        }
                    }
                }
            }
        }
        fun shot(name: String) {
            compose.waitForIdle()
            save(name, runBlocking(Dispatchers.Main) { layer.toImageBitmap() }.asAndroidBitmap())
        }
        shot("page-light")
        compose.runOnIdle { mode = AppPreferences.ThemeMode.DARK }
        shot("page-dark")

        // Off the screen there is nothing to touch, so these go the way TalkBack does.
        graph("Messages per ").performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }
        bar("Gemini 3 Flash", 0).performSemanticsAction(SemanticsActions.OnClick) { it() }
        bar("Gemini 3 Flash", 1).performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        graph("Time to first token per ").performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        graph("Messages by hour").performSemanticsAction(SemanticsActions.SetProgress) { it(9f) }
        shot("page-dark-picked")
        compose.runOnIdle { mode = AppPreferences.ThemeMode.LIGHT }
        shot("page-light-picked")
        graph("Messages by hour").assert(
            SemanticsMatcher("says the picked value") { "message" in it.config[SemanticsProperties.StateDescription] }
        )

        compose.runOnIdle { data = load(InsightsTimeRange.MONTH) }
        shot("page-light-30-days")
        compose.runOnIdle { fontScale = 2f }
        shot("page-light-large-text")
        compose.runOnIdle { fontScale = 1f; width = 760.dp }
        shot("page-light-sideways")
    }

    @Test
    fun touchPicksAPointAndRangesSwitch() {
        seed()
        var range by mutableStateOf(InsightsTimeRange.ALL_TIME)
        compose.setContent {
            MaterialChatTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    InsightsPage(InsightsUiState.Success(load(range)), range) { range = it }
                }
            }
        }
        compose.waitForIdle()
        save("screen", compose.onRoot().captureToImage().asAndroidBitmap())

        val activity = graph("Messages per ")
        activity.performScrollTo().assertIsDisplayed()
        activity.performTouchInput { click(center) }
        compose.waitForIdle()
        val tapped = state(activity)
        assertTrue("a tap reads a value: '$tapped'", "message" in tapped)
        activity.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(width / 24f, 0f)) }
            up()
        }
        compose.waitForIdle()
        val slid = state(activity)
        assertTrue("sliding moves on from '$tapped' to '$slid'", "message" in slid && slid != tapped)
        save("screen-slid", compose.onRoot().captureToImage().asAndroidBitmap())

        compose.onNodeWithText("7 days").performClick()
        compose.waitForIdle()
        assertEquals(InsightsTimeRange.WEEK, range)
        assertEquals("another range starts without a picked point", "", state(graph("Messages per day")))
    }

    @Test
    fun emptyAndNearlyEmptyPagesSaySo() {
        var data by mutableStateOf(load(InsightsTimeRange.ALL_TIME))
        compose.setContent {
            MaterialChatTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    InsightsPage(InsightsUiState.Success(data), InsightsTimeRange.ALL_TIME) {}
                }
            }
        }
        compose.onNodeWithText("Nothing here yet. Your chats will show up as graphs.").assertIsDisplayed()

        runBlocking {
            val now = System.currentTimeMillis()
            database.conversationDao().insert(
                ConversationEntity(id = "c", title = "c", providerId = null, modelName = "m", createdAt = now, updatedAt = now)
            )
            add("c", "USER", now, model = null)
            add("c", "ASSISTANT", now + 1, "gpt-5.5", 500, 3_000, 200)
            rows.forEach { database.messageDao().insert(it) }
        }
        compose.runOnIdle { data = load(InsightsTimeRange.ALL_TIME) }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("To first token: not enough replies yet")).assertExists()
        save("screen-first-day", compose.onRoot().captureToImage().asAndroidBitmap())
    }

    private fun graph(start: String): SemanticsNodeInteraction = compose.onNode(
        SemanticsMatcher("graph '$start'") { node ->
            SemanticsProperties.ProgressBarRangeInfo in node.config &&
                node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith(start) }
        }
    )

    /** The bar of a model in the first-token card (0) or the tokens-per-second card (1). */
    private fun bar(model: String, card: Int): SemanticsNodeInteraction =
        compose.onAllNodes(hasContentDescription("$model: ", substring = true))[card]

    private fun state(node: SemanticsNodeInteraction): String =
        node.fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun save(name: String, bitmap: Bitmap) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "insights") else File(context.getExternalFilesDir(null), "insights")
        check(directory.isDirectory || directory.mkdirs())
        // A picture from a layer can live in graphics memory, which PNG cannot read on Android 8.
        val readable = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        File(directory, "$name.png").outputStream().use { check(readable.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private companion object {
        const val PICTURE = """[{"uri":"file:///images/cat.png","mimeType":"image/png"}]"""
    }
}
