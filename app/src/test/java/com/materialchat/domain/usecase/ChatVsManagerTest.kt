package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.ArenaBattle
import com.materialchat.domain.model.ChatVs
import com.materialchat.domain.model.ChatVsOutcome
import com.materialchat.domain.model.ChatVsPhase
import com.materialchat.domain.model.ChatVsState
import com.materialchat.domain.model.ContenderResult
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.ModelRating
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.repository.ArenaRepository
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.ProviderRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of a vs in a chat, with every store kept in memory. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatVsManagerTest {
    private val provider = Provider(
        id = "provider", name = "Test", type = ProviderType.OPENAI_COMPATIBLE,
        baseUrl = "https://unused.invalid", defaultModel = ONE, requiresApiKey = false, isActive = true
    )
    private val conversations = linkedMapOf<String, Conversation>()
    private val messages = mutableListOf<Message>()
    private val names = mutableListOf<String>()
    private val arena = FakeArena()

    /** What each model answers, and what it was asked with. */
    private val answers = mutableMapOf<String, Flow<StreamingState>>()
    private val prompts = mutableMapOf<String, String?>()
    private val histories = mutableMapOf<String, List<Message>>()

    private val repository = mockk<ConversationRepository>(relaxed = true) {
        coEvery { getConversation(any()) } answers { conversations[firstArg<String>()] }
        coEvery { createConversation(any()) } answers {
            firstArg<Conversation>().let { conversations[it.id] = it; it.id }
        }
        coEvery { updateConversationModel(any(), any()) } answers {
            val id = firstArg<String>()
            conversations[id]?.let { conversations[id] = it.copy(modelName = secondArg()) }
        }
        coEvery { nameUntitledConversation(any(), any(), any()) } answers { names += secondArg<String>(); true }
        coEvery { getMessages(any()) } answers { messages.filter { it.conversationId == firstArg<String>() } }
        coEvery { getMessage(any()) } answers { messages.find { it.id == firstArg<String>() } }
        coEvery { addMessage(any()) } answers { firstArg<Message>().let { messages += it; it.id } }
        coEvery { deleteMessage(any()) } answers { messages.removeAll { it.id == firstArg<String>() } }
    }
    private val providers = mockk<ProviderRepository> { coEvery { getProvider(any()) } returns provider }
    private val chats = mockk<ChatRepository> {
        every { sendMessage(any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            val model = thirdArg<String>()
            histories[model] = secondArg()
            prompts[model] = arg(4)
            answers.getValue(model)
        }
    }
    private val preferences = mockk<AppPreferences> {
        every { aiGeneratedTitlesEnabled } returns flowOf(true)
        every { titlesFromReply } returns flowOf(true)
        every { referenceSavedMemories } returns flowOf(true)
    }
    private val recall = mockk<RecallMemoriesUseCase> { coEvery { this@mockk.invoke(any(), any(), any()) } returns emptyList() }
    private val history = mockk<ChatHistoryMemoryUseCase>(relaxed = true) {
        coEvery { buildPromptSection(any(), any(), any(), any()) } returns null
    }

    init {
        startChat()
        answers[ONE] = answer("One says hello")
        answers[TWO] = answer("Two says hello")
    }

    @Test
    fun `both answers stay hidden until both are there, and nothing says who is who`() = runTest {
        val slow = CompletableDeferred<Unit>()
        answers[TWO] = flow {
            emit(StreamingState.Streaming("Two", messageId = "x"))
            slow.await()
            emit(StreamingState.Completed("Two says hello", messageId = "x"))
        }
        val vs = manager()
        val run = backgroundScope.launch { vs.run(request("Hi, who are you?")) }
        runCurrent()

        val waiting = vs.now()!!.open!!
        assertEquals(ChatVsPhase.WAITING, waiting.phase)
        assertEquals(emptyList<String>(), waiting.answers)
        assertEquals("nothing but the question is stored", listOf("Hi, who are you?"), messages.map { it.content })

        slow.complete(Unit)
        run.join()
        val ready = vs.now()!!
        assertEquals(ChatVsPhase.READY, ready.open!!.phase)
        assertEquals(setOf("One says hello", "Two says hello"), ready.open!!.answers.toSet())
        assertNull(ready.result)
        listOf(ONE, TWO).forEach { assertFalse("$it shows before the vote", ready.toString().contains(it)) }
    }

    @Test
    fun `chance decides which model is A`() = runTest {
        val first = (1..40).map {
            messages.clear()
            manager().also { it.run(request("Question")) }.now()!!.open!!.answers.first()
        }
        assertEquals(setOf("One says hello", "Two says hello"), first.toSet())
    }

    @Test
    fun `both models get the chat, its prompt and the question`() = runTest {
        messages += message("Earlier", MessageRole.USER)
        messages += message("Earlier answer", MessageRole.ASSISTANT)
        manager().run(request("And now?"))

        listOf(ONE, TWO).forEach { model ->
            assertEquals(listOf("Earlier", "Earlier answer", "And now?"), histories.getValue(model).map { it.content })
            assertTrue(prompts.getValue(model)!!.startsWith("Be helpful."))
        }
    }

    @Test
    fun `the winner becomes the reply, the other one a version of it, and the vote counts`() = runTest {
        val vs = manager()
        vs.run(request("Hi, who are you?"))
        val slot = vs.now()!!.open!!.answers.indexOf("Two says hello")
        val replyId = vs.now()!!.open!!.replyId

        assertEquals(TWO, vs.vote(CHAT, slot))

        val reply = messages.last { it.conversationId == CHAT }
        assertEquals(replyId, reply.id)
        assertEquals("Two says hello", reply.content)
        assertEquals(TWO, reply.modelName)
        assertFalse(reply.isStreaming)
        assertNotNull("time to the first token", reply.firstTokenLatencyMs)
        assertNotNull("total time", reply.totalDurationMs)
        assertTrue("token count", reply.generatedTokenCount!! > 0)

        assertEquals("the chat goes on with the winner", TWO, conversations.getValue(CHAT).modelName)

        val version = conversations.values.single { it.id != CHAT }
        assertEquals(CHAT, version.parentId)
        assertEquals(messages.first { it.conversationId == CHAT }.id, version.branchSourceMessageId)
        assertEquals(ONE, version.modelName)
        assertEquals("One says hello", messages.last { it.conversationId == version.id }.content)

        val result = vs.now()!!.result!!
        assertNull(vs.now()!!.open)
        assertEquals(ChatVsOutcome.WON, result.outcome)
        assertEquals(TWO, result.models[slot])
        assertEquals(slot, result.keptSlot)
        assertEquals(1, arena.ratings.getValue(TWO).wins)
        assertEquals(1, arena.ratings.getValue(ONE).losses)
        assertEquals("the battle is over", emptyMap<String, ArenaBattle>(), arena.battles)

        // A second tap on the button finds nothing left to vote on.
        assertNull(vs.vote(CHAT, slot))
        assertEquals(1, arena.ratings.getValue(TWO).totalBattles)
    }

    @Test
    fun `a tie counts as one and keeps the answer of the chat's own model`() = runTest {
        val vs = manager()
        vs.run(request("Hi, who are you?"))

        assertNull(vs.vote(CHAT, null))

        assertEquals(ONE, messages.last { it.conversationId == CHAT }.modelName)
        assertEquals(ChatVsOutcome.TIE, vs.now()!!.result!!.outcome)
        assertEquals(listOf(1, 1), listOf(ONE, TWO).map { arena.ratings.getValue(it).ties })
    }

    @Test
    fun `when one model fails the other answer stays and no vote is counted`() = runTest {
        answers[ONE] = flowOf(StreamingState.Error(IllegalStateException("Model is down")))
        val vs = manager()
        vs.run(request("Hi, who are you?"))

        val result = vs.now()!!.result!!
        assertEquals(ChatVsOutcome.ONE_FAILED, result.outcome)
        assertEquals(TWO, result.models[result.keptSlot])
        assertEquals("Two says hello", messages.last().content)
        assertEquals("no empty version of the failed answer", setOf(CHAT), conversations.keys)
        assertTrue(arena.ratings.isEmpty())
        assertTrue(arena.battles.isEmpty())
    }

    @Test
    fun `an empty answer is a failed one`() = runTest {
        answers[TWO] = answer("  ")
        val vs = manager()
        vs.run(request("Hi, who are you?"))

        assertEquals(ChatVsOutcome.ONE_FAILED, vs.now()!!.result!!.outcome)
        assertEquals("One says hello", messages.last().content)
    }

    @Test
    fun `when both fail the reason shows and nothing is stored as a reply`() = runTest {
        listOf(ONE, TWO).forEach { answers[it] = flowOf(StreamingState.Error(IllegalStateException("Down"), httpStatus = 503)) }
        val vs = manager()
        assertFalse(vs.run(request("Hi, who are you?")))

        val open = vs.now()!!.open!!
        assertEquals(ChatVsPhase.FAILED, open.phase)
        assertEquals(503, open.error!!.httpStatus)
        assertEquals(1, messages.size)
        assertEquals(setOf(ONE, TWO), vs.modelsOf(CHAT).toSet())
    }

    @Test
    fun `Stop leaves the question and no answer`() = runTest {
        answers[TWO] = flow { CompletableDeferred<Unit>().await() }
        val vs = manager()
        val run = backgroundScope.launch { vs.run(request("Hi, who are you?")) }
        runCurrent()
        run.cancelAndJoin()

        assertEquals(ChatVsPhase.STOPPED, vs.now()!!.open!!.phase)
        assertEquals(listOf("Hi, who are you?"), messages.map { it.content })
        assertTrue(arena.ratings.isEmpty())
    }

    @Test
    fun `Stop brings back the answer that was asked for again`() = runTest {
        messages += message("Question", MessageRole.USER)
        val old = message("Old answer", MessageRole.ASSISTANT).also { messages += it }
        answers[TWO] = flow { CompletableDeferred<Unit>().await() }
        val vs = manager()
        val run = backgroundScope.launch { vs.run(request(null)) }
        runCurrent()
        assertEquals(old.id, vs.now()!!.hiddenMessageId)
        assertEquals("both are asked without the old answer", listOf("Question"), histories.getValue(ONE).map { it.content })

        run.cancelAndJoin()
        assertNull(vs.now())
        assertEquals(listOf(old), messages.filter { it.role == MessageRole.ASSISTANT })
    }

    @Test
    fun `asking the last question again keeps the old answer as a version`() = runTest {
        messages += message("Question", MessageRole.USER)
        messages += message("Old answer", MessageRole.ASSISTANT)
        val vs = manager()
        vs.run(request(null))
        vs.vote(CHAT, 0)

        assertEquals(2, messages.count { it.conversationId == CHAT })
        val versions = conversations.keys.filter { it != CHAT }.map { chat -> messages.last { it.conversationId == chat }.content }
        assertEquals(2, versions.size)
        assertTrue("Old answer" in versions)
    }

    @Test
    fun `going on without a vote keeps the answer on screen and counts nothing`() = runTest {
        val vs = manager()
        vs.run(request("Hi, who are you?"))
        val second = vs.now()!!.open!!.answers[1]
        vs.onShown(CHAT, 1)

        vs.settle(CHAT)

        assertEquals(second, messages.last { it.conversationId == CHAT }.content)
        assertEquals(ChatVsOutcome.NOT_VOTED, vs.now()!!.result!!.outcome)
        assertTrue(arena.ratings.isEmpty())
        // The next message takes the line below the answer away.
        vs.settle(CHAT)
        assertNull(vs.now())
    }

    @Test
    fun `two answers waiting for a vote survive the end of the app`() = runTest {
        val before = manager()
        before.run(request("Hi, who are you?"))
        val shown: ChatVs = before.now()!!.open!!

        val after = manager()
        assertEquals(shown, after.now()!!.open)
        val slot = shown.answers.indexOf("Two says hello")
        assertEquals(TWO, after.vote(CHAT, slot))
        assertNotNull(messages.last { it.conversationId == CHAT }.firstTokenLatencyMs)
    }

    @Test
    fun `a vs cut off by the end of the app can be asked again`() = runTest {
        answers[TWO] = flow { CompletableDeferred<Unit>().await() }
        val before = manager()
        backgroundScope.launch { before.run(request("Hi, who are you?")) }
        runCurrent()

        val after = manager()
        assertEquals(ChatVsPhase.INTERRUPTED, after.now()!!.open!!.phase)
        assertEquals(setOf(ONE, TWO), after.modelsOf(CHAT).toSet())
        answers[TWO] = answer("Two says hello")
        after.run(request(null))
        assertEquals(ChatVsPhase.READY, after.now()!!.open!!.phase)
        assertEquals("the question is not asked twice", 1, messages.size)
    }

    @Test
    fun `the hidden title line names the chat and never shows in an answer`() = runTest {
        startChat(title = Conversation.generateDefaultTitle())
        answers[ONE] = answer("One says hello\n\n[[chat: 👋 | Saying hello | Wants to know who answers]]")
        answers[TWO] = answer("Two says hello\n\n[[chat: 👋 | Saying hello | Wants to know who answers]]")
        val vs = manager()
        vs.run(request("Hi, who are you?"))

        assertEquals(setOf("One says hello", "Two says hello"), vs.now()!!.open!!.answers.toSet())
        assertEquals(listOf("Saying hello"), names)
        coVerify(exactly = 0) { repository.updateConversationTitleGenerationMetadata(any(), any(), any(), any()) }
    }

    @Test
    fun `temporary chats and chats without memory ask without memory`() = runTest {
        listOf(chat().copy(isEphemeral = true), chat().copy(memoryDisabled = true)).forEach { chat ->
            conversations[CHAT] = chat
            messages.clear()
            val vs = manager()
            vs.run(request("What do you know about me?"))
            vs.vote(CHAT, 0)
            val version = conversations.values.last { it.id != CHAT }
            assertEquals(chat.isEphemeral, version.isEphemeral)
            assertEquals(chat.memoryDisabled, version.memoryDisabled)
        }
        coVerify(exactly = 0) { recall(any(), any(), any()) }
        coVerify(exactly = 0) { history.buildPromptSection(any(), any(), any(), any()) }
    }

    @Test
    fun `a chat deleted meanwhile leaves nothing behind`() = runTest {
        val slow = CompletableDeferred<Unit>()
        answers[TWO] = flow { slow.await(); emit(StreamingState.Completed("Two", messageId = "x")) }
        val vs = manager()
        val run = backgroundScope.launch { vs.run(request("Hi, who are you?")) }
        runCurrent()
        conversations.clear()
        slow.complete(Unit)
        run.join()

        assertNull(vs.now())
        assertTrue(arena.battles.isEmpty())
    }

    private suspend fun ChatVsManager.now(): ChatVsState? = observe(CHAT).first()

    private fun TestScope.manager() = ChatVsManager(
        conversationRepository = repository,
        providerRepository = providers,
        webSearchRepository = mockk(relaxed = true),
        chatRepository = chats,
        localModelRepository = mockk(relaxed = true),
        arenaRepository = arena,
        appPreferences = preferences,
        runBattle = RunArenaBattleUseCase(chats, providers, arena),
        voteBattle = VoteArenaBattleUseCase(arena),
        redoWithModel = RedoWithModelUseCase(repository, BranchConversationUseCase(repository)),
        recallMemories = recall,
        extractMemories = mockk { coEvery { this@mockk.invoke(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns emptyList() },
        chatHistoryMemory = history,
        generateTitle = mockk(relaxed = true),
        autoArchiveConnectionChecks = mockk(relaxed = true),
        applicationScope = backgroundScope,
        context = mockk(relaxed = true)
    )

    private fun request(question: String?) = ChatVsRequest(
        conversationId = CHAT,
        models = listOf(ONE, TWO),
        question = question,
        systemPrompt = "Be helpful.",
        reasoningEffort = ReasoningEffort.HIGH
    )

    private fun chat(title: String = "Saved chat") =
        Conversation(id = CHAT, title = title, providerId = provider.id, modelName = ONE)

    private fun startChat(title: String = "Saved chat") {
        conversations.clear()
        conversations[CHAT] = chat(title)
    }

    private fun message(content: String, role: MessageRole) = Message(conversationId = CHAT, role = role, content = content)

    private fun answer(text: String): Flow<StreamingState> = flowOf(
        StreamingState.Starting,
        StreamingState.Streaming(text.take(3), messageId = "x"),
        StreamingState.Completed(text, messageId = "x")
    )

    private class FakeArena : ArenaRepository {
        val battles = mutableMapOf<String, ArenaBattle>()
        val contenders = mutableMapOf<String, List<ContenderResult>>()
        val ratings = mutableMapOf<String, ModelRating>()

        override suspend fun insertBattle(battle: ArenaBattle) { battles[battle.id] = battle }
        override suspend fun updateBattle(battle: ArenaBattle) { battles[battle.id] = battle }
        override suspend fun getBattle(battleId: String) = battles[battleId]
        override fun getAllBattles() = flowOf(battles.values.toList())
        override fun getCompletedBattles() = flowOf(battles.values.filter { it.winner != null })
        override suspend fun deleteBattle(battleId: String) { battles -= battleId; contenders -= battleId }
        override suspend fun deleteBattlesOfDeletedChats() = Unit
        override suspend fun replaceContenders(battleId: String, contenders: List<ContenderResult>) {
            this.contenders[battleId] = contenders
        }
        override suspend fun updateContenderResult(
            battleId: String, slot: Int, response: String, thinkingContent: String?, durationMs: Long?
        ) {
            contenders[battleId] = contenders.getValue(battleId).map {
                if (it.slot != slot) it else it.copy(response = response, thinkingContent = thinkingContent, durationMs = durationMs)
            }
        }
        override suspend fun getContenders(battleId: String) = contenders[battleId].orEmpty()
        override suspend fun getOrCreateRating(modelName: String) = ratings.getOrPut(modelName) { ModelRating(modelName) }
        override suspend fun updateRating(rating: ModelRating) { ratings[rating.modelName] = rating }
        override fun getAllRatings() = flowOf(ratings.values.toList())
        override suspend fun getAllRatingsOnce() = ratings.values.toList()
        override suspend fun getRating(modelName: String) = ratings[modelName]
    }

    private companion object {
        const val CHAT = "chat-1"
        const val ONE = "model-one"
        const val TWO = "model-two"
    }
}
