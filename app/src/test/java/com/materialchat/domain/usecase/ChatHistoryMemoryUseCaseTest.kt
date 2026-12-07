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
        useCase = ChatHistoryMemoryUseCase(conversations, memories, chat, providers, preferences)
    }

    @Test
    fun `prompt section carries profile and recent chats, excluding the current chat`() = runTest {
        every { preferences.userProfileText } returns flowOf("## Preferences\n- Likes short answers (2026-11-01)")
        coEvery { conversations.getRecentChatDigests("current", any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon in March"))

        val section = useCase.buildPromptSection("current", cloud)

        assertNotNull(section)
        val prompt = section!!.appendTo("Base")
        assertTrue(prompt.contains("Likes short answers"))
        assertTrue(prompt.contains("Trip: plan Lisbon in March"))
        coVerify { conversations.getRecentChatDigests("current", ChatHistoryPrompt.MAX_RECENT_CHATS, 0L) }
    }

    @Test
    fun `no prompt section when disabled, on-device, or empty`() = runTest {
        coEvery { conversations.getRecentChatDigests(any(), any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        assertNull(useCase.buildPromptSection("c", local))

        every { preferences.referenceChatHistory } returns flowOf(false)
        assertNull(useCase.buildPromptSection("c", cloud))

        every { preferences.referenceChatHistory } returns flowOf(true)
        coEvery { conversations.getRecentChatDigests(any(), any(), any()) } returns emptyList()
        assertNull(useCase.buildPromptSection("c", cloud))
    }

    @Test
    fun `profile refresh waits for enough chats and the rebuild interval`() = runTest {
        coEvery { conversations.getRecentChatDigests(null, any(), any()) } returns listOf(digest("a", "A", "one real question"))
        assertFalse(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day))

        every { preferences.userProfileText } returns flowOf("- old")
        every { preferences.userProfileBuiltAt } returns flowOf(10 * day)
        coEvery { conversations.getRecentChatDigests(null, any(), any()) } returns List(5) { digest("c$it", "T$it", "real question $it") }
        assertFalse(useCase.refreshProfileIfDue(cloud, "m", now = 10 * day + 60_000))
        coVerify(exactly = 0) { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `rebuild merges new chats into the existing profile and stores it`() = runTest {
        every { preferences.userProfileText } returns flowOf("- Prefers Kotlin")
        every { preferences.userProfileBuiltAt } returns flowOf(5 * day)
        coEvery { conversations.getRecentChatDigests(null, any(), 5 * day) } returns listOf(digest("a", "Trip", "plan Lisbon in March"))
        val prompt = slot<String>()
        coEvery { chat.generateSimpleCompletion(cloud, capture(prompt), "m", any(), any()) } returns
            Result.success("```\n## Preferences\n- Prefers Kotlin\n## Projects and interests\n- Planning a Lisbon trip (2026-12-01)\n```")

        val result = useCase.rebuildProfile(cloud, "m", now = 6 * day)

        assertTrue(result.isSuccess)
        assertTrue(prompt.captured.contains("- Prefers Kotlin"))
        assertTrue(prompt.captured.contains("Trip: plan Lisbon in March"))
        val saved = "## Preferences\n- Prefers Kotlin\n## Projects and interests\n- Planning a Lisbon trip (2026-12-01)"
        coVerify { preferences.setUserProfile(saved, 6 * day) }
    }

    @Test
    fun `rebuild uses the assigned memory model and never an on-device model`() = runTest {
        every { preferences.memoryExtractionModel } returns flowOf(com.materialchat.domain.util.TaskModelAssignmentCodec.encode("cloud", "cheap-model"))
        coEvery { providers.getProvider("cloud") } returns cloud
        coEvery { conversations.getRecentChatDigests(null, any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("- Planning a trip (2026-12-01)")

        assertTrue(useCase.rebuildProfile(local, "gemma").isSuccess)
        coVerify { chat.generateSimpleCompletion(cloud, any(), "cheap-model", any(), any()) }

        every { preferences.memoryExtractionModel } returns flowOf("")
        coEvery { conversations.getConversation("a") } returns null
        assertTrue(useCase.rebuildProfile(local, "gemma").isFailure)
    }

    @Test
    fun `failed or empty model output leaves the profile untouched`() = runTest {
        coEvery { conversations.getRecentChatDigests(null, any(), any()) } returns listOf(digest("a", "Trip", "plan Lisbon"))
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.success("  ```  ```  ")
        assertTrue(useCase.rebuildProfile(cloud, "m").isFailure)
        coEvery { chat.generateSimpleCompletion(any(), any(), any(), any(), any()) } returns Result.failure(RuntimeException("429"))
        assertTrue(useCase.rebuildProfile(cloud, "m").isFailure)
        coVerify(exactly = 0) { preferences.setUserProfile(any(), any()) }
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
    fun `append is a no-op without content`() {
        assertEquals("Base", ChatHistoryPrompt.append("Base", null, null))
        assertEquals("Base", ChatHistoryPrompt.append("Base", "   ", ""))
    }

    private fun digest(id: String, title: String, vararg messages: String) =
        ChatDigest(conversationId = id, title = title, updatedAt = 1_764_547_200_000L, userMessages = messages.toList())
}
