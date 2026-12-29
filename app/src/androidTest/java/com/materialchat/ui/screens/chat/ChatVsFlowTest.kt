package com.materialchat.ui.screens.chat

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipe
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.local.preferences.EncryptedPreferences
import com.materialchat.data.repository.ConversationRepositoryImpl
import com.materialchat.data.repository.ProviderRepositoryImpl
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.ui.theme.MaterialChatTheme
import io.mockk.mockk
import java.io.File
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The model card and a vs, on the real chat screen with a real database and made-up models. */
@RunWith(AndroidJUnit4::class)
class ChatVsFlowTest {
    /** The v2 rule queues what the screen starts, as the app does. The old one runs it at once, even in the middle of a layout. */
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val chat = MadeUpModels()
    private lateinit var database: MaterialChatDatabase
    private lateinit var conversations: ConversationRepositoryImpl
    private lateinit var preferences: AppPreferences
    private lateinit var app: RealChat
    private lateinit var viewModel: ChatViewModel

    /** Models answer only once this is open. */
    private var gate = CompletableDeferred(Unit)
    private var answers = mapOf<String, String>()
    private val failing = mutableSetOf<String>()
    private val asked = Collections.synchronizedList(mutableListOf<Pair<String, List<String>>>())
    private var remembersModel = true
    private var searchesWeb = false
    private var screen by mutableStateOf<ChatViewModel?>(null)
    private var redoneWith: String? = null

    @Before
    fun setUp(): Unit = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, MaterialChatDatabase::class.java).build()
        conversations = ConversationRepositoryImpl(database.conversationDao(), database.messageDao(), context)
        preferences = AppPreferences(context)
        remembersModel = preferences.rememberLastModel.first()
        searchesWeb = preferences.webSearchEnabled.first()
        preferences.setRememberLastModel(false)
        preferences.setWebSearchEnabled(false)

        startApp()
        ProviderRepositoryImpl(database.providerDao(), EncryptedPreferences(context)).addProvider(PROVIDER)

        // Used before, in this order: Gemini, then Claude. The chat itself has not been answered yet.
        fill("older", GEMINI, answeredAt = 1_000)
        fill("newer", CLAUDE, answeredAt = 2_000)
        conversations.createConversation(
            Conversation(id = CHAT, title = "Weekend plans", providerId = PROVIDER.id, modelName = GPT)
        )
        answers = mapOf(GPT to LISBON, CLAUDE to PORTO)
    }

    @After
    fun tearDown(): Unit = runBlocking {
        gate.complete(Unit)
        // The next test starts only once the phone is back to normal.
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        shell("settings put system font_scale 1.0")
        withTimeout(TIMEOUT) {
            while (context.resources.configuration.run { fontScale > 1f || screenWidthDp > screenHeightDp }) delay(50)
        }
        val job = applicationScope.coroutineContext[Job]!!
        applicationScope.cancel()
        withTimeout(TIMEOUT) { job.join() }
        database.close()
        preferences.setRememberLastModel(remembersModel)
        preferences.setWebSearchEnabled(searchesWeb)
    }

    @Test
    fun switchPageShowsTheModelsUsedLastFirstAndSwitches() {
        openChat()
        openCard()
        val rows = listOf("Recent", "Claude Sonnet 4.5", "Gemini 2.5 Pro", "Other models").map { top(it) }
        assertEquals("newest first, then the rest: $rows", rows.sorted(), rows)
        row("GPT 5").assertIsDisplayed().assertIsSelected()

        compose.onNode(hasSetTextAction() and hasText("Search models")).performTextInput("mini")
        compose.waitForIdle()
        row("Claude Sonnet 4.5").assertDoesNotExist()
        rest(500)
        save("light-switch-search")
        row("Gemini 2.5 Pro").assertIsDisplayed().performTouchInput { click() }

        until("the chat uses the picked model") { runBlocking { conversations.getConversation(CHAT) }!!.modelName == GEMINI }
        until("the card is gone") { !exists("Switch") }
    }

    @Test
    fun aCardOpenedWhileTypingTakesTheWholeScreen() {
        openChat()
        compose.onNode(hasSetTextAction()).performTextInput(QUESTION)
        until("the keyboard is up") { "mIsInputViewShown=true" in shell("dumpsys input_method") }
        openVsPage()
        val screen = context.resources.displayMetrics.heightPixels
        try {
            until("the card reaches the bottom") {
                compose.onNodeWithText("Ask both").fetchSemanticsNode().boundsInWindow.bottom > screen * 0.85f
            }
        } catch (e: AssertionError) {
            val keyboard = shell("dumpsys input_method").lines().filter { "mInputShown" in it || "mIsInputViewShown" in it }
            val window = shell("dumpsys window InputMethod").lines()
                .filter { line -> listOf("mViewVisibility", "mHasSurface", "mGivenContentInsets", "mFrame").any { it in line } }
            throw AssertionError((keyboard + window).joinToString(" / ") { it.trim() }.take(1_500), e)
        }
    }

    @Test
    fun wholeVsInLight() = wholeVs(dark = false, glass = false)

    @Test
    fun wholeVsInDarkWithGlass() = wholeVs(dark = true, glass = true)

    /** From the chip in the header to the next message after the vote. */
    private fun wholeVs(dark: Boolean, glass: Boolean) {
        val look = if (dark) "dark-glass" else "light"
        gate = CompletableDeferred()
        openChat(dark, glass)
        compose.onNode(hasSetTextAction()).performTextInput(QUESTION)
        openCard()
        save("$look-1-switch")

        dragLeft("$look-swipe-pages", compose.onAllNodes(hasText("Claude Sonnet 4.5") and isSelectable()).onFirst(), before = "Search models", after = "Ask both")
        until("the vs page is open") { shows("Ask both") }
        compose.onNodeWithText("Both answer the message you just wrote.", substring = true).assertIsDisplayed()
        // The chat's own model against the one used last.
        assertTrue(exists("GPT 5"))
        assertEquals("above and in the list", 2, compose.onAllNodes(hasText("Claude Sonnet 4.5") and isSelectable()).fetchSemanticsNodes().size)
        save("$look-2-vs")

        compose.onNodeWithText("Ask both").assertIsEnabled()
        askBoth()
        until("both are being asked") { shows("Two models are answering") && asked.size >= 2 }
        until("the card is gone") { !exists("Ask both") }
        assertFalse("a first word shows", exists("Two days in", substring = true))
        listOf(GPT, CLAUDE).forEach { model -> assertEquals(listOf(QUESTION), asked.first { it.first == model }.second) }
        rest(1_500)
        save("$look-3-waiting")

        letThemAnswer()
        until("both answers are there") { shows("Which answer is better?") }
        compose.waitForIdle()
        val order = success().messages.last().vs!!.answers
        assertEquals(setOf(LISBON, PORTO), order.toSet())
        val names = listOf("Lisbon", "Porto").let { if (order[0] == LISBON) it else it.reversed() }
        compose.onNodeWithContentDescription("Answer A").assertIsSelected()
        compose.onNodeWithText("Two days in ${names[0]}", substring = true).assertIsDisplayed()
        save("$look-4-answer-a")

        dragLeft(
            "$look-swipe-answers", compose.onNodeWithText("Two days in ${names[0]}", substring = true),
            before = "Two days in ${names[0]}", after = "Two days in ${names[1]}"
        )
        until("answer B is on screen") { selected("Answer B") && shows("Two days in ${names[1]}", substring = true) }
        save("$look-5-answer-b")
        // The switch leads back and forth as well.
        compose.onNodeWithContentDescription("Answer A").performClick()
        until("answer A is back") { shows("Two days in ${names[0]}", substring = true) }
        compose.onNodeWithContentDescription("Answer B").performClick()
        until("answer B is back") { shows("Two days in ${names[1]}", substring = true) }

        val winner = if (order[1] == LISBON) GPT else CLAUDE
        val loser = if (winner == GPT) CLAUDE else GPT
        vote("B is better")
        until("the vote is in") { shows("You picked B.", substring = true) && !exists("Which answer is better?") }
        until("the chat goes on with the winner") { runBlocking { conversations.getConversation(CHAT) }!!.modelName == winner }
        val reply = runBlocking { conversations.getMessages(CHAT) }.last()
        assertEquals(order[1], reply.content)
        assertEquals(winner, reply.modelName)
        assertTrue("a normal reply has its numbers", reply.firstTokenLatencyMs != null && reply.generatedTokenCount!! > 0)
        runBlocking {
            assertEquals(1, app.arena.getRating(winner)!!.wins)
            assertEquals(1, app.arena.getRating(loser)!!.losses)
        }
        until("the other answer is behind the switcher") { success().messages.last().siblingInfo?.totalCount == 2 }
        compose.waitForIdle()
        save("$look-6-after-the-vote")

        asked.clear()
        send("And the way there?")
        until("the winner answers the next message") { asked.any { it.first == winner && it.second.last() == "And the way there?" } }
        assertEquals(listOf(QUESTION, order[1], "And the way there?"), asked.first { it.second.last() == "And the way there?" }.second)
        until("the line about the vote is gone") { !exists("You picked B.", substring = true) }
    }

    @Test
    fun askingTheLastQuestionAgainAndStopBringsTheAnswerBack() {
        answerOnce()
        gate = CompletableDeferred()
        openChat()
        openCardOfReply()
        openVsTab()
        compose.onNodeWithText("Both answer your last question again.", substring = true).assertIsDisplayed()
        save("light-again")
        askBoth()
        until("the vs stands where the answer was") { shows("Two models are answering") && !exists("The first answer.") }

        instrumentation.runOnMainSync { viewModel.cancelStreaming() }
        compose.mainClock.autoAdvance = true
        until("the answer is back") { shows("The first answer.") && !exists("Two models are answering") }
        assertEquals(2, runBlocking { conversations.getMessages(CHAT) }.size)
        assertFalse(success().isStreaming)
    }

    /** The redo button of a reply leads to the same card, and there to another model for this reply only. */
    @Test
    fun theRedoButtonOfAReplyOpensTheCard() {
        answerOnce()
        openChat()
        openCardOfReply()
        compose.onNodeWithText("Pick a model to answer your question again.").assertIsDisplayed()
        save("light-redo")
        row("Gemini 2.5 Pro").performTouchInput { click() }
        until("the question goes to the picked model") { redoneWith == GEMINI }
        assertEquals("the chat keeps its model", GPT, runBlocking { conversations.getConversation(CHAT) }!!.modelName)
    }

    @Test
    fun comparingFromThePlusMenuInLight() = comparingFromThePlusMenu(dark = false, glass = false)

    @Test
    fun comparingFromThePlusMenuInDarkWithGlass() = comparingFromThePlusMenu(dark = true, glass = true)

    /** In a chat with nothing written yet: pick two models, then write. The next message goes to both. */
    private fun comparingFromThePlusMenu(dark: Boolean, glass: Boolean) {
        val look = if (dark) "dark-glass" else "light"
        openChat(dark, glass)
        pickTwoFromThePlusMenu(glass) { step -> save("$look-plus-$step") }
        assertTrue("nothing is asked yet", asked.isEmpty())
        compose.onNodeWithText("Ask both").assertIsDisplayed()
        until("the keyboard is up") { "mIsInputViewShown=true" in shell("dumpsys input_method") }
        rest(500)
        save("$look-plus-3-pair")

        compose.onNodeWithContentDescription("Stop comparing").performClick()
        until("the pair is gone") { !exists("GPT 5 vs Claude Sonnet 4.5") && shows("Ask anything") }

        pickTwoFromThePlusMenu(glass)
        send(QUESTION)
        until("both answers are there") { shows("Which answer is better?") }
        listOf(GPT, CLAUDE).forEach { model -> assertEquals(listOf(QUESTION), asked.first { it.first == model }.second) }
        assertFalse("only one message goes to both", exists("GPT 5 vs Claude Sonnet 4.5"))
    }

    private fun pickTwoFromThePlusMenu(glass: Boolean, onStep: (String) -> Unit = {}) {
        compose.onNodeWithContentDescription("Photos and models").performClick()
        until("the + menu is open") { shows("Compare models") }
        if (glass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            until("the menu stands right above its button") { gapUnder("Compare models", "Photos and models") in 0f..40f }
        }
        rest(300)
        onStep("1-menu")
        compose.onNodeWithText("Compare models").performTouchInput { click() }
        until("the card is open on its second page") { shows("Use these two") }
        compose.waitForIdle()
        compose.onNodeWithText("Both answer the next message you write.", substring = true).assertIsDisplayed()
        onStep("2-card")
        compose.onNodeWithText("Use these two").performClick()
        until("the two wait above the message box") { shows("GPT 5 vs Claude Sonnet 4.5") && !exists("Use these two") }
    }

    /**
     * A new chat opens the keyboard, and a menu closes it again. Whenever the tap comes, the menu ends up at
     * its button. Without glass a menu is a window, and that could stop halfway.
     */
    @Test
    fun theMenusStayAtTheirButtonsWhileTheKeyboardMoves() {
        // Before Android 11 the window of this test resizes for the keyboard; the app's own never does.
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        showChat()
        val astray = mutableListOf<String>()
        fun frames(count: Int) = repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(16)
        }
        for (round in 0 until 12) {
            compose.runOnIdle { screen = null }
            openAgain()
            val (button, item) =
                if (round % 2 == 0) "Photos and models" to "Compare models"
                else "Reasoning: ${success().reasoningEffort.displayName}" to ReasoningEffort.MAX.displayName
            frames(round / 2 * 8)
            compose.onNodeWithContentDescription(button).performClick()
            // Time for the keyboard to come and go.
            frames(120)
            val end = SystemClock.uptimeMillis() + 3_000
            var gap = gapUnder(item, button)
            while (gap !in 0f..40f && SystemClock.uptimeMillis() < end) {
                frames(5)
                gap = gapUnder(item, button)
            }
            if (gap !in 0f..40f) {
                save("astray-$round")
                astray += "round $round: $item is $gap dp above its button"
            }
        }
        assertTrue(astray.joinToString("; "), astray.isEmpty())
    }

    /** Room between an [item] of a menu and the button below it, in dp. */
    private fun gapUnder(item: String, button: String): Float {
        val above = compose.onNodeWithText(item).fetchSemanticsNode()
        val below = compose.onNodeWithContentDescription(button).fetchSemanticsNode()
        return (below.positionOnScreen.y - above.positionOnScreen.y - above.size.height) / compose.density.density
    }

    @Test
    fun oneFailedModelLeavesTheOtherAnswerWithoutAVote() {
        failing += CLAUDE
        openChat()
        startVs()
        until("it says so") { exists("claude-sonnet-4.5 did not answer, so there is no vote.", substring = true) }
        assertFalse(exists("A is better"))
        val reply = runBlocking { conversations.getMessages(CHAT) }.last()
        assertEquals(LISBON, reply.content)
        assertTrue(runBlocking { app.arena.getAllRatingsOnce() }.isEmpty())
        save("light-one-failed")
    }

    @Test
    fun bothFailedCanBeAskedAgain() {
        failing += listOf(GPT, CLAUDE)
        openChat()
        startVs()
        until("it says so") { exists("Neither model answered.", substring = true) }
        save("light-both-failed")
        failing.clear()
        compose.onNodeWithText("Try again").performClick()
        until("both answers are there") { shows("Which answer is better?") }
        assertEquals("the question is there once", 1, runBlocking { conversations.getMessages(CHAT) }.size)
    }

    @Test
    fun goingOnWithoutAVoteKeepsTheAnswerOnScreen() {
        openChat()
        startVs()
        until("both answers are there") { shows("Which answer is better?") }
        val order = success().messages.last().vs!!.answers
        compose.onNodeWithContentDescription("Answer B").performClick()
        compose.waitForIdle()

        send("Thanks")
        until("the next message is answered") { asked.any { it.second.last() == "Thanks" } }
        assertEquals(listOf(QUESTION, order[1], "Thanks"), asked.first { it.second.last() == "Thanks" }.second)
        assertTrue("nothing is counted", runBlocking { app.arena.getAllRatingsOnce() }.isEmpty())
    }

    /** Leaving the chat, and even the end of the app, must not lose two answers. */
    @Test
    fun twoAnswersWaitForTheUserToComeBack() {
        gate = CompletableDeferred()
        openChat()
        startVs()
        until("both are being asked") { shows("Two models are answering") }
        compose.runOnIdle { screen = null }
        letThemAnswer()
        until("both answers are stored") {
            runBlocking { app.arena.getContenders("chat-$CHAT") }.count { it.response in answers.values } == 2
        }

        // The same app run, a new screen.
        openAgain()
        until("both answers are there") { shows("Which answer is better?") }
        val order = success().messages.last().vs!!.answers

        // A new run of the app.
        compose.runOnIdle { screen = null }
        startApp()
        openAgain()
        until("both answers are there again") { shows("Which answer is better?") }
        assertEquals(order, success().messages.last().vs!!.answers)
        vote("Tie")
        until("the vote is in") { exists("A tie.", substring = true) }
        assertEquals(listOf(1, 1), runBlocking { app.arena.getAllRatingsOnce() }.map { it.ties })
    }

    @Test
    fun turningThePhoneKeepsTheCardAndTheChoice() {
        fun aboveAndInTheList(name: String) =
            compose.onAllNodes(hasText(name) and isSelectable()).fetchSemanticsNodes().size == 2
        openChat()
        openVsPage()
        row("Gemini 2.5 Pro").performTouchInput { click() }
        until("the opponent is picked") { aboveAndInTheList("Gemini 2.5 Pro") }

        // What turning the phone does. A tester that only imitates it does not reach into the sheet.
        compose.activityRule.scenario.recreate()
        showChat()
        until("the vs page is still open") { shows("Use these two") }
        until("the picked opponent is still there") { aboveAndInTheList("Gemini 2.5 Pro") }
        compose.onNodeWithText("Use these two").assertIsEnabled()
    }

    /** Answers taller than a layer: tables still scroll sideways, and the buttons below still work. */
    @Test
    fun veryLongAnswersStillTakeEveryTouch() {
        fun longAnswer(word: String) = (1..260).joinToString("\n\n") { "Paragraph $it. " + "Some more words to fill the line. ".repeat(3) } +
            "\n\n| Day | " + (1..12).joinToString(" | ") { "$word number $it" } + " |\n|" + "---|".repeat(13) +
            "\n| Sat | " + (1..12).joinToString(" | ") { "Visit $it" } + " |"
        answers = mapOf(GPT to longAnswer("Place"), CLAUDE to longAnswer("Stop"))
        openChat()
        startVs()
        until("both answers are there") { shows("Which answer is better?") }
        val word = if ("Place number" in success().messages.last().vs!!.answers[0]) "Place" else "Stop"
        scrollToTheEnd()
        save("light-long-answer")

        val cell = compose.onNodeWithText("$word number 2")
        val before = cell.fetchSemanticsNode().positionInRoot.x
        compose.onNodeWithText("$word number 1").performTouchInput { swipeLeft(startX = centerX, endX = left) }
        compose.waitForIdle()
        assertTrue("the table moves, not the page", cell.fetchSemanticsNode().positionInRoot.x < before - 20f)
        compose.onNodeWithContentDescription("Answer A").assertIsSelected()

        compose.onNodeWithText("A is better").performTouchInput { click() }
        until("the vote is in") { shows("You picked A.", substring = true) }
    }

    @Test
    fun theCardFitsALowScreenWithLargeText() {
        shell("settings put system font_scale 1.5")
        until("the text is large") { compose.activity.resources.configuration.fontScale > 1.4f }
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
        until("the phone lies on its side") { compose.activity.resources.configuration.let { it.screenWidthDp > it.screenHeightDp } }
        // Not an empty chat: that opens the keyboard, which leaves no room for the header on its side.
        answerOnce()
        openChat()
        compose.runOnIdle { viewModel.updateInputText(QUESTION) }
        openCard()
        save("light-landscape-large-switch")
        row("Claude Sonnet 4.5").assertIsDisplayed()
        compose.onNodeWithContentDescription("Compare two models").performClick()
        until("the vs page is open") { shows("Ask both") }
        save("light-landscape-large-vs")
        assertTrue("a model to pick", compose.onAllNodes(hasText("Claude Sonnet 4.5") and isSelectable()).fetchSemanticsNodes().size == 2)
        assertTrue(exists("Both answer the message you just wrote.", substring = true))
        askBoth()
        until("both answers are there") { exists("Which answer is better?") }
        compose.waitForIdle()
        save("light-landscape-large-answers")
        vote("B is better")
        until("the vote is in") { shows("You picked B.", substring = true) }
    }

    /**
     * Written by hand: a mocked suspend function hands a [Result] inside another one to its caller on a
     * phone, and the list of models then stayed empty.
     */
    private inner class MadeUpModels : ChatRepository by mockk<ChatRepository>(relaxUnitFun = true) {
        override suspend fun fetchModels(provider: Provider, apiKeyOverride: String?): Result<List<AiModel>> =
            Result.success(MODELS.map { AiModel(id = it, providerId = provider.id) })

        override fun sendMessage(
            provider: Provider,
            messages: List<Message>,
            model: String,
            reasoningEffort: ReasoningEffort,
            systemPrompt: String?,
            disableTools: Boolean,
            nativeWebSearch: Boolean,
            ownerId: String?
        ): Flow<StreamingState> {
            asked += model to messages.map { it.content }
            return flow {
                emit(StreamingState.Starting)
                val answer = answers[model] ?: "Noted by $model."
                // The first words arrive long before the rest: nothing of them may show.
                emit(StreamingState.Streaming(answer.take(20), messageId = "x"))
                gate.await()
                if (model in failing) emit(StreamingState.Error(IllegalStateException("Down"), httpStatus = 503))
                else emit(StreamingState.Completed(answer, messageId = "x"))
            }
        }
    }

    @Test
    fun largeTextInDarkWithGlass() {
        shell("settings put system font_scale 1.5")
        until("the text is large") { compose.activity.resources.configuration.fontScale > 1.4f }
        openChat(dark = true, glass = true)
        startVs { save("dark-glass-large-vs") }
        until("both answers are there") { exists("Which answer is better?") }
        compose.waitForIdle()
        save("dark-glass-large-answers")
        scrollToTheEnd()
        save("dark-glass-large-buttons")
        vote("A is better")
        until("the vote is in") { shows("You picked A.", substring = true) }
    }

    private fun startApp() {
        app = RealChat(
            context, database, conversations, ProviderRepositoryImpl(database.providerDao(), EncryptedPreferences(context)),
            chat, mockk(relaxUnitFun = true), mockk(), preferences, EncryptedPreferences(context), applicationScope
        )
    }

    private suspend fun fill(id: String, model: String, answeredAt: Long) {
        conversations.createConversation(
            Conversation(id = id, title = id, providerId = PROVIDER.id, modelName = model, createdAt = answeredAt, updatedAt = answeredAt)
        )
        conversations.addMessage(Message(conversationId = id, role = MessageRole.USER, content = "Hello", createdAt = answeredAt - 1))
        conversations.addMessage(
            Message(conversationId = id, role = MessageRole.ASSISTANT, content = "Hi", modelName = model, createdAt = answeredAt)
        )
    }

    @androidx.compose.runtime.Composable
    private fun Themed(dark: Boolean, glass: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) = MaterialChatTheme(
        themeMode = if (dark) AppPreferences.ThemeMode.DARK else AppPreferences.ThemeMode.LIGHT,
        dynamicColor = false,
        glassControls = glass,
        hapticsEnabled = false,
        content = content
    )

    private fun openChat(dark: Boolean = false, glass: Boolean = false) {
        showChat(dark, glass)
        openAgain()
    }

    private fun showChat(dark: Boolean = false, glass: Boolean = false) = compose.setContent {
        Themed(dark, glass) {
            screen?.let {
                ChatScreen(onNavigateBack = {}, onNavigateToBranch = { _, _, model -> redoneWith = model }, viewModel = it)
            }
        }
    }

    private fun openAgain() {
        viewModel = app.viewModel(CHAT)
        compose.runOnIdle { screen = viewModel }
        until("the chat is open") { viewModel.uiState.value is ChatUiState.Success && exists("Weekend plans") }
    }

    private fun openCard() {
        // On a low screen the header starts folded, with the chip inside.
        if (!exists("GPT 5")) {
            compose.onNodeWithContentDescription("Weekend plans. Tap to expand header").performClick()
            until("the header is open") { shows("GPT 5") }
        }
        compose.onNodeWithText("GPT 5").performClick()
        until("the card is open") { shows("Search models") && shows("Recent") }
        compose.waitForIdle()
    }

    private fun answerOnce() = runBlocking {
        conversations.addMessage(Message(conversationId = CHAT, role = MessageRole.USER, content = QUESTION, createdAt = 10))
        conversations.addMessage(
            Message(conversationId = CHAT, role = MessageRole.ASSISTANT, content = "The first answer.", modelName = GPT, createdAt = 11)
        )
    }

    private fun openCardOfReply() {
        until("the reply has its buttons") { exists("The first answer.") }
        compose.onNodeWithContentDescription("Redo or compare models").performTouchInput { click() }
        until("the card is open") { shows("Search models") && shows("Recent") }
        compose.waitForIdle()
    }

    private fun openVsPage() {
        openCard()
        openVsTab()
    }

    private fun openVsTab() {
        compose.onNodeWithContentDescription("Compare two models").performClick()
        until("the vs page is open") { shows("Ask both") || shows("Use these two") }
        compose.waitForIdle()
    }

    private fun startVs(onCard: () -> Unit = {}) {
        compose.onNode(hasSetTextAction()).performTextInput(QUESTION)
        openVsPage()
        onCard()
        askBoth()
    }

    private fun send(text: String) {
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.onNodeWithContentDescription("Send message").performClick()
    }

    private fun row(name: String) = compose.onNode(hasText(name) and isSelectable())

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun success() = viewModel.uiState.value as ChatUiState.Success

    private fun hasScrollDown() = SemanticsMatcher("scrolls up and down") {
        it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null &&
            it.config.getOrNull(SemanticsActions.ScrollToIndex) != null
    }

    private fun exists(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun shows(text: String, substring: Boolean = false): Boolean {
        val nodes = compose.onAllNodes(hasText(text, substring = substring))
        return nodes.fetchSemanticsNodes().indices.any { runCatching { nodes[it].assertIsDisplayed() }.isSuccess }
    }

    private fun selected(description: String) = compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
        .any { it.config.getOrNull(SemanticsProperties.Selected) == true }

    /**
     * A finger moves left over [target] in steps and lets go. Each step is saved, and both what goes and what
     * comes must have moved as far as the finger.
     */
    private fun dragLeft(name: String, target: SemanticsNodeInteraction, before: String, after: String) {
        fun x(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.x
        target.performTouchInput {
            down(Offset(width * 0.95f, height / 2f))
            moveBy(Offset(-viewConfiguration.touchSlop - 1f, 0f))
        }
        compose.waitForIdle()
        var goes = x(before)!!
        var comes = x(after)
        repeat(3) { step ->
            var moved = 0f
            target.performTouchInput {
                moved = width * 0.22f
                moveBy(Offset(-moved, 0f))
            }
            compose.waitForIdle()
            assertEquals("what goes, step $step", goes - moved, x(before)!!, 3f)
            comes?.let { assertEquals("what comes, step $step", it - moved, x(after)!!, 3f) }
            goes = x(before)!!
            comes = x(after)
            save("$name-${step + 1}")
        }
        assertTrue("the next page is in view", comes!! < compose.activity.window.decorView.width)
        target.performTouchInput { up() }
    }

    /** The buttons stand below the answer, which may be taller than the screen. */
    private fun vote(button: String) {
        scrollToTheEnd()
        compose.onNodeWithText(button).performScrollTo().performTouchInput { click() }
    }

    private fun scrollToTheEnd() {
        val list = compose.onNode(hasScrollDown())
        repeat(80) {
            val range = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            if (range.value() >= range.maxValue()) return
            // Not in the middle: there the button that leads to the end lies on top of the list.
            list.performTouchInput { swipe(Offset(width * 0.2f, height * 0.6f), Offset(width * 0.2f, height * 0.1f), durationMillis = 80) }
            compose.waitForIdle()
        }
        throw AssertionError("The chat has no end")
    }

    private fun askBoth() {
        // The progress shape never rests, so waiting for it would never end: until() moves the clock instead.
        compose.mainClock.autoAdvance = gate.isCompleted
        compose.onNodeWithText("Ask both").performClick()
    }

    private fun letThemAnswer() {
        gate.complete(Unit)
        compose.mainClock.autoAdvance = true
    }

    private fun until(what: String, isTrue: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + TIMEOUT
        while (!runCatching(isTrue).getOrDefault(false)) {
            if (SystemClock.uptimeMillis() > end) {
                runCatching { save("failed-${what.replace(' ', '-')}") }
                val state = (viewModel.uiState.value as? ChatUiState.Success)?.let {
                    "${it.messages.size} messages, ${it.availableModels.size} models, ${it.usedModels.size} used, loading=${it.isLoadingModels}"
                }
                throw AssertionError("Never happened: $what ($state)")
            }
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(10)
        }
    }

    /** Lets the screen move and draw for [millis] while something on it never comes to rest. */
    private fun rest(millis: Long) {
        repeat((millis / 16).toInt()) {
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(16)
        }
        // A hosted phone draws well behind the clock.
        Thread.sleep(2_000)
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { String(it.readBytes()) }

    private fun save(name: String) {
        compose.waitForIdle()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = File(output?.let(::File) ?: context.getExternalFilesDir(null), "chat-vs")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val TIMEOUT = 20_000L
        const val CHAT = "chat"
        const val GPT = "openai/gpt-5"
        const val CLAUDE = "anthropic/claude-sonnet-4.5"
        const val GEMINI = "google/gemini-2.5-pro"
        val MODELS = listOf(
            GPT, "deepseek/deepseek-v3.2", GEMINI, "mistralai/mistral-large", "qwen/qwen3-max", CLAUDE, "z-ai/glm-5.3-flash"
        )
        val PROVIDER = Provider(
            id = "provider", name = "Test provider", type = ProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://unused.invalid", defaultModel = GPT, requiresApiKey = false, isActive = true
        )
        const val QUESTION = "Where should we go for two days?"
        const val LISBON = "Two days in Lisbon is the easy choice.\n\n" +
            "- **Saturday:** Alfama, tram 28 and dinner by the river.\n" +
            "- **Sunday:** Belém, then the train to Sintra.\n\n" +
            "Take good shoes: the hills are steep."
        const val PORTO = "Two days in Porto suit you better.\n\n" +
            "| Day | Plan |\n|---|---|\n| Saturday | Ribeira and the bridge |\n| Sunday | Port cellars and Foz |\n\n" +
            "It is smaller than Lisbon, so you can walk nearly everywhere. Book the cellar tour a day ahead, and " +
            "leave the late afternoon free for the beach.\n\n" +
            "1. Stay near São Bento.\n2. Eat lunch at the market.\n3. See the sunset from the Jardim do Morro."
    }
}
