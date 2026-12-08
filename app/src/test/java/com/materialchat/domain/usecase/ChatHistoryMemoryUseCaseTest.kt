package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.ChatDigest
import com.materialchat.domain.model.Memory
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.MemoryRepository
import com.materialchat.domain.repository.ProviderRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ChatHistoryMemoryUseCaseTest {

    private val conversations = mockk<ConversationRepository>(relaxed = true)
    private val memories = mockk<MemoryRepository>(relaxed = true)
    private val chat = mockk<ChatRepository>(relaxed = true)
    private val providers = mockk<ProviderRepository>(relaxed = true)
    private val preferences = mockk<AppPreferences>(relaxed = true)
    private lateinit var useCase: ChatHistoryMemoryUseCase

    private val cloud = Provider(id = "cloud", name = "Cloud", type = ProviderType.OPENAI_COMPATIBLE, baseUrl = "https://x", defaultModel = "m", requiresApiKey = true)
    private val local = cloud.copy(id = "local", type = ProviderType.LITERT_LM_LOCAL)
    private val day = 24L * 60 * 60 * 1000

    @Before
    fun setUp() {
        every { preferences.referenceChatHistory } returns flowOf(true)
        every { preferences.userProfileText } returns flowOf("")
        every { preferences.userProfileBuiltAt } returns flowOf(0L)
        every { preferences.memoryExtractionModel } returns flowOf("")
        every { memories.observeActiveMemories() } returns flowOf(emptyList<Memory>())
        every { preferences.userProfileRevision } returns flowOf(0L)
        every { preferences.userProfileLastAttemptAt } returns flowOf(0L)
        coEvery { preferences.replaceUserProfileFromRebuild(any(), any(), any()) } returns true
        coEvery { providers.getProviders() } returns listOf(cloud, local)
        useCase = ChatHistoryMemoryUseCase(conversations, memories, chat, providers, preferences)
    }

    @Test
    fun `prompt section carries profile and recent chats, excluding the current chat`() = runTest {
        every { preferences.userProfileText } returns flowOf("## Preferences\n- Likes short answers (2026-11-01)")
        coEvery { conversations.getRecentChatDigests("current", any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon in March"))

        val section = useCase.buildPromptSection("current", cloud)

        assertNotNull(section)
        val prompt = section!!.appendTo("Base")
        assertTrue(prompt.contains("Likes short answers"))
        assertTrue(prompt.contains("Trip: plan Lisbon in March"))
        coVerify { conversations.getRecentChatDigests("current", any(), 0L, false) }
    }

    @Test
    fun `older chats matching the message are added with their own labels`() = runTest {
        coEvery { conversations.getRecentChatDigests("current", any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon in March"))
        coEvery { conversations.searchPastChats(any(), "current", any()) } returns listOf(
            excerpt("old", "Sourdough help", "my sourdough starter smells like acetone", providerId = "cloud"),
            excerpt("a", "Trip", "Lisbon sourdough bakeries list", providerId = "cloud"),
            excerpt("private", "Local chat", "sourdough starter on device", providerId = "local")
        )

        val section = useCase.buildPromptSection("current", cloud, userMessage = "Why does my sourdough starter smell weird?")!!

        val prompt = section.appendTo("Base")
        assertTrue(prompt.contains("[c2]") && prompt.contains("Sourdough help"))
        assertTrue("on-device chats never reach a cloud model", !prompt.contains("on device"))
        assertEquals(listOf("a", "old"), section.chats.map { it.conversationId })
        val (refs, _) = section.referencesFor(ChatHistoryCitation.parse("x [[history: c2]]"))
        assertEquals("old", refs.single().id)
    }

    @Test
    fun `no prompt section when disabled, on-device, or empty`() = runTest {
        coEvery { conversations.getRecentChatDigests(any(), any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        assertNull(useCase.buildPromptSection("c", local))

        every { preferences.referenceChatHistory } returns flowOf(false)
        assertNull(useCase.buildPromptSection("c", cloud))

        every { preferences.referenceChatHistory } returns flowOf(true)
        coEvery { conversations.getRecentChatDigests(any(), any(), any(), any()) } returns emptyList()
        assertNull(useCase.buildPromptSection("c", cloud))
    }

    @Test
    fun `profile refresh waits for enough real chats and backs off between attempts`() = runTest {
        // Two real chats and check-ins only: not enough.
        coEvery { conversations.getRecentChatDigests(null, any(), any(), any()) } returns listOf(
            digest("a", "A", "one real question"), digest("b", "B", "another real one"),
            digest("c", "C", "u up?"), digest("d", "D", "hello?")
        )
        assertFalse(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day))

        // An attempt less than the interval ago: skip without touching the model.
        coEvery { conversations.getRecentChatDigests(null, any(), any(), any()) } returns List(5) { digest("c$it", "T$it", "real question $it") }
        every { preferences.userProfileLastAttemptAt } returns flowOf(10 * day - 60_000)
        assertFalse(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day))
        coVerify(exactly = 0) { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `due refresh records the attempt and rebuilds, and a failure is not retried immediately`() = runTest {
        coEvery { conversations.getRecentChatDigests(null, any(), any(), any()) } returns List(5) { digest("c$it", "T$it", "real question $it") }
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.failure(RuntimeException("429"))

        assertFalse(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day))
        coVerify(exactly = 1) { preferences.setUserProfileLastAttemptAt(10 * day) }
        coVerify(exactly = 1) { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) }

        every { preferences.userProfileLastAttemptAt } returns flowOf(10 * day)
        assertFalse(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day + 60 * 60 * 1000))
        coVerify(exactly = 1) { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) }

        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("- Asks real questions (2026-12-01)")
        assertTrue(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day + ChatHistoryMemoryUseCase.MIN_REBUILD_INTERVAL_MS))
    }

    @Test
    fun `rebuild merges new chats into the existing profile and stores it`() = runTest {
        every { preferences.userProfileText } returns flowOf("- Prefers Kotlin")
        every { preferences.userProfileBuiltAt } returns flowOf(5 * day)
        coEvery { conversations.getRecentChatDigests(null, any(), 5 * day, true) } returns listOf(
            digest("a", "Trip", "plan Lisbon in March", updatedAt = 5 * day + 10),
            digest("b", "Code", "fix my Room query", updatedAt = 5 * day + 20)
        )
        val prompt = slot<String>()
        coEvery { chat.generateSimpleCompletion(cloud, capture(prompt), "m", any(), any()) } returns
            Result.success("```\n## Preferences\n- Prefers Kotlin\n## Projects and interests\n- Planning a Lisbon trip (2026-12-01)\n```")

        val result = useCase.rebuildProfile(cloud, "m", now = 6 * day)

        assertTrue(result.isSuccess)
        assertTrue(prompt.captured.contains("- Prefers Kotlin"))
        assertTrue(prompt.captured.contains("Trip: plan Lisbon in March"))
        assertTrue(prompt.captured.indexOf("Code: fix my Room query") < prompt.captured.indexOf("Trip: plan Lisbon"))
        val saved = "## Preferences\n- Prefers Kotlin\n## Projects and interests\n- Planning a Lisbon trip (2026-12-01)"
        // Cursor advances to the newest chat actually read, not to "now".
        coVerify { preferences.replaceUserProfileFromRebuild(saved, 5 * day + 20, 0L) }
    }

    @Test
    fun `rebuild uses the assigned memory model and never an on-device model`() = runTest {
        every { preferences.memoryExtractionModel } returns flowOf(com.materialchat.domain.util.TaskModelAssignmentCodec.encode("cloud", "cheap-model"))
        coEvery { providers.getProvider("cloud") } returns cloud
        coEvery { conversations.getRecentChatDigests(null, any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("- Planning a trip (2026-12-01)")

        assertTrue(useCase.rebuildProfile(local, "gemma").isSuccess)
        coVerify { chat.generateSimpleCompletion(cloud, any(), "cheap-model", any(), any()) }

        every { preferences.memoryExtractionModel } returns flowOf("")
        coEvery { conversations.getConversation("a") } returns null
        assertTrue(useCase.rebuildProfile(local, "gemma").isFailure)
    }

    @Test
    fun `failed or empty model output leaves the profile untouched`() = runTest {
        coEvery { conversations.getRecentChatDigests(null, any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("  ```  ```  ")
        assertTrue(useCase.rebuildProfile(cloud, "m").isFailure)
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.failure(RuntimeException("429"))
        assertTrue(useCase.rebuildProfile(cloud, "m").isFailure)
        coVerify(exactly = 0) { preferences.replaceUserProfileFromRebuild(any(), any(), any()) }
    }

    @Test
    fun `an edit during a rebuild wins over the rebuilt text`() = runTest {
        coEvery { conversations.getRecentChatDigests(null, any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("- Planning a trip (2026-12-01)")
        coEvery { preferences.replaceUserProfileFromRebuild(any(), any(), any()) } returns false

        val result = useCase.rebuildProfile(cloud, "m")
        assertEquals(
            ProfileRebuildException.Reason.EDITED_MEANWHILE,
            (result.exceptionOrNull() as ProfileRebuildException).reason
        )
    }

    @Test
    fun `backlog beyond one rebuild advances the cursor only past what was read`() = runTest {
        every { preferences.userProfileText } returns flowOf("- old")
        every { preferences.userProfileBuiltAt } returns flowOf(day)
        // More changed chats than one rebuild reads.
        val backlog = List(80) { n -> digest("c$n", "Chat $n", "real question number $n", updatedAt = day + n + 1L) }
        coEvery { conversations.getRecentChatDigests(null, any(), day, true) } returns backlog
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("- new (2026-12-01)")
        val cursor = slot<Long>()
        coEvery { preferences.replaceUserProfileFromRebuild(any(), capture(cursor), any()) } returns true

        assertTrue(useCase.rebuildProfile(cloud, "m").isSuccess)
        assertEquals(day + ChatHistoryMemoryUseCase.MAX_CHATS_PER_REBUILD, cursor.captured)
    }

    @Test
    fun `check-in-only backlog moves the cursor without a model call`() = runTest {
        every { preferences.userProfileText } returns flowOf("- old")
        every { preferences.userProfileBuiltAt } returns flowOf(day)
        coEvery { conversations.getRecentChatDigests(null, any(), day, true) } returns listOf(digest("a", "A", "u up?", updatedAt = day + 5))
        assertTrue(useCase.rebuildProfile(cloud, "m").isFailure)
        coVerify { preferences.replaceUserProfileFromRebuild("- old", day + 5, 0L) }
        coVerify(exactly = 0) { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `chats from on-device providers never reach the prompt`() = runTest {
        coEvery { conversations.getRecentChatDigests("current", any(), any(), any()) } returns listOf(
            digest("p", "Private", "my local-only secret plan", providerId = "local"),
            digest("q", "Public", "plan Lisbon", providerId = "cloud")
        )
        val prompt = useCase.buildPromptSection("current", cloud)!!.appendTo("Base")
        assertFalse(prompt.contains("local-only"))
        assertTrue(prompt.contains("plan Lisbon"))
    }

    @Test
    fun `recent chats block keeps user messages, drops check-ins, and respects the budget`() {
        val block = ChatHistoryPrompt.recentChatsBlock(
            listOf(
                digest("a", "Trip", "u up?", "plan Lisbon in March", "thanks"),
                digest("b", "Check", "hello?", "ok"),
                digest("c", "Code", "why does my   Room\nmigration fail")
            )
        )!!
        val lines = block.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].endsWith("Trip: plan Lisbon in March"))
        assertTrue(lines[1].endsWith("Code: why does my Room migration fail"))

        val many = List(100) { digest("x$it", "Chat $it", "a".repeat(400)) }
        val capped = ChatHistoryPrompt.recentChatsBlock(many)!!
        assertTrue(capped.length <= ChatHistoryPrompt.RECENT_BLOCK_CHARS)
        assertTrue(capped.lines().size <= ChatHistoryPrompt.MAX_RECENT_CHATS)
        assertTrue(capped.lines().all { it.length <= ChatHistoryPrompt.PER_CHAT_CHARS })
    }

    @Test
    fun `long chats show their most recent messages and secrets are dropped`() {
        val line = ChatHistoryPrompt.chatLine(
            digest("a", "Long", *Array(20) { "message number $it about the project" }),
            ChatHistoryPrompt.PER_CHAT_CHARS
        )!!
        assertTrue(line.contains("message number 19"))
        assertFalse(line.contains("message number 0 "))
        assertNull(ChatHistoryPrompt.chatLine(digest("s", "Keys", "my key is sk-abcdefghijklmnopqrstuvwx"), 300))
        assertNull(ChatHistoryPrompt.chatLine(digest("s", "Pw", "password: hunter22"), 300))
        assertNotNull(ChatHistoryPrompt.chatLine(digest("ok", "Pw", "recommend a password manager"), 300))
    }

    @Test
    fun `history is delimited as data`() {
        val prompt = ChatHistoryPrompt.append("Base", "- Likes tea (2026-01-01)", "- 2026-01-02 · T: hi there friend")
        assertTrue(prompt.contains("<chat_history>"))
        assertTrue(prompt.trimEnd().endsWith("</chat_history>"))
    }

    @Test
    fun `append is a no-op without content`() {
        assertEquals("Base", ChatHistoryPrompt.append("Base", null, null))
        assertEquals("Base", ChatHistoryPrompt.append("Base", "   ", ""))
    }

    private fun digest(
        id: String,
        title: String,
        vararg messages: String,
        updatedAt: Long = 1_764_547_200_000L,
        providerId: String? = null
    ) = ChatDigest(conversationId = id, title = title, updatedAt = updatedAt, userMessages = messages.toList(), providerId = providerId)

    private fun excerpt(id: String, title: String, text: String, providerId: String?) =
        com.materialchat.domain.model.PastChatExcerpt(id, title, providerId, com.materialchat.domain.model.MessageRole.USER, 5 * day, text)
}
