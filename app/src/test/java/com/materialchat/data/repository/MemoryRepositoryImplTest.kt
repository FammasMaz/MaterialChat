package com.materialchat.data.repository

import com.materialchat.data.local.database.dao.MemoryDao
import com.materialchat.data.mapper.toEntity
import com.materialchat.domain.model.Memory
import com.materialchat.domain.model.MemoryKind
import com.materialchat.domain.model.MemorySnippet
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.RecalledMemorySource
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MemoryRepositoryImplTest {

    private lateinit var memoryDao: MemoryDao
    private lateinit var repository: MemoryRepositoryImpl

    @Before
    fun setup() {
        memoryDao = mockk(relaxUnitFun = true)
        coEvery { memoryDao.searchActiveMemories(any(), any(), any(), any(), any()) } returns emptyList()
        coEvery { memoryDao.getActiveSnippets(any()) } returns emptyList()
        coEvery { memoryDao.searchActiveSnippets(any(), any(), any(), any(), any()) } returns emptyList()
    }

    @Test
    fun `recall - general memory question returns memories without token overlap`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(content = "User prefers compact Kotlin examples", kind = MemoryKind.USER_PREFERENCE).toEntity(),
            memory(content = "User lives in Berlin", kind = MemoryKind.PERSONAL_FACT).toEntity()
        )

        val recalled = repository.recall(query = "What do you remember about me?", limit = 3)

        assertEquals(2, recalled.size)
    }

    @Test
    fun `recall - passive distinctive token recalls high confidence preference`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User prefers dark mode for UI work",
                kind = MemoryKind.USER_PREFERENCE,
                confidence = 0.84f
            ).toEntity()
        )

        val recalled = repository.recall(query = "Make the background dark", limit = 3)

        assertEquals("User prefers dark mode for UI work", recalled.single().memory.content)
    }

    @Test
    fun `recall - project intent returns project memory without token overlap`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "MaterialChat is built with Kotlin and Jetpack Compose",
                kind = MemoryKind.PROJECT_FACT,
                confidence = 0.82f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What stack is my app using?", limit = 3)

        assertEquals("MaterialChat is built with Kotlin and Jetpack Compose", recalled.single().memory.content)
    }

    @Test
    fun `recall - personal possession question can recall paraphrased personal memory`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User owns a Pixel 9 Pro",
                kind = MemoryKind.PERSONAL_FACT,
                confidence = 0.82f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What phone do I have?", limit = 3)

        assertEquals("User owns a Pixel 9 Pro", recalled.single().memory.content)
    }

    @Test
    fun `recall - favorite question can recall paraphrased preference memory`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User prefers blue accent colors",
                kind = MemoryKind.USER_PREFERENCE,
                confidence = 0.82f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What is my favorite color?", limit = 3)

        assertEquals("User prefers blue accent colors", recalled.single().memory.content)
    }

    @Test
    fun `recall - girlfriend name question recalls relationship memory`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User's girlfriend is Maya",
                kind = MemoryKind.RELATIONSHIP,
                confidence = 0.86f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What is my girlfriend's name?", limit = 3)

        assertEquals("User's girlfriend is Maya", recalled.single().memory.content)
    }

    @Test
    fun `recall - gf occupation question recalls relationship memory`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User's girlfriend Maya works as a nurse",
                kind = MemoryKind.RELATIONSHIP,
                confidence = 0.86f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What does my gf do for work?", limit = 3)

        assertEquals("User's girlfriend Maya works as a nurse", recalled.single().memory.content)
    }

    @Test
    fun `recall - partner wording recalls girlfriend memory`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User's girlfriend Maya works as a nurse",
                kind = MemoryKind.RELATIONSHIP,
                confidence = 0.86f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What is my partner's occupation?", limit = 3)

        assertEquals("User's girlfriend Maya works as a nurse", recalled.single().memory.content)
    }

    @Test
    fun `recall - memory search finds relevant older memory outside recent pool`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns emptyList()
        coEvery { memoryDao.searchActiveMemories(any(), any(), any(), any(), any()) } returns listOf(
            memory(
                content = "User's girlfriend Maya works as a nurse",
                kind = MemoryKind.RELATIONSHIP,
                confidence = 0.86f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What does my girlfriend do for work?", limit = 3)

        assertEquals("User's girlfriend Maya works as a nurse", recalled.single().memory.content)
    }

    @Test
    fun `recall - bm25 ranks specific relationship attribute above generic relationship fact`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User's girlfriend is Maya",
                kind = MemoryKind.RELATIONSHIP,
                confidence = 0.90f
            ).toEntity(),
            memory(
                content = "User's girlfriend Maya works as a nurse",
                kind = MemoryKind.RELATIONSHIP,
                confidence = 0.82f
            ).toEntity()
        )

        val recalled = repository.recall(query = "What does my gf do for work?", limit = 1)

        assertEquals("User's girlfriend Maya works as a nurse", recalled.single().memory.content)
    }

    @Test
    fun `recall - random query does not recall old chat snippets`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns emptyList()
        coEvery { memoryDao.getActiveSnippets(any()) } returns listOf(
            snippet("We debugged a Room migration crash while working on an unrelated feature").toEntity()
        )

        val recalled = repository.recall(query = "How do I fix a Room migration crash?", limit = 3)

        assertTrue(recalled.isEmpty())
    }

    @Test
    fun `recall - saved memory wins over old chat snippets for personal query`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User owns a Pixel 9 Pro",
                kind = MemoryKind.PERSONAL_FACT,
                confidence = 0.82f
            ).toEntity()
        )
        coEvery { memoryDao.getActiveSnippets(any()) } returns listOf(
            snippet("We discussed building phone mockups for an old design idea").toEntity()
        )

        val recalled = repository.recall(query = "What phone do I have?", limit = 3)

        assertEquals(1, recalled.size)
        assertEquals(RecalledMemorySource.EXTRACTED_MEMORY, recalled.single().source)
        assertEquals("User owns a Pixel 9 Pro", recalled.single().memory.content)
    }

    @Test
    fun `recall - snippet drawer helps explicit discussion recall`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns emptyList()
        coEvery { memoryDao.getActiveSnippets(any()) } returns listOf(
            snippet("We decided the release strategy should use patch releases for memory fixes").toEntity()
        )

        val recalled = repository.recall(query = "What did we decide about release strategy?", limit = 3)

        assertEquals(RecalledMemorySource.VERBATIM_SNIPPET, recalled.single().source)
        assertTrue(recalled.single().memory.content.contains("patch releases"))
    }

    @Test
    fun `recall - generic do you know query stays quiet`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User lives in Berlin",
                kind = MemoryKind.PERSONAL_FACT,
                confidence = 0.84f
            ).toEntity()
        )

        val recalled = repository.recall(query = "Do you know how to fix this crash?", limit = 3)

        assertTrue(recalled.isEmpty())
    }

    @Test
    fun `recall - unrelated casual query stays quiet`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns listOf(
            memory(
                content = "User prefers dark mode for UI work",
                kind = MemoryKind.USER_PREFERENCE,
                confidence = 0.84f
            ).toEntity()
        )

        val recalled = repository.recall(query = "How do I fix this Room migration crash?", limit = 3)

        assertTrue(recalled.isEmpty())
    }

    private fun candidate(content: String, kind: MemoryKind = MemoryKind.USER_PREFERENCE) =
        com.materialchat.domain.model.MemoryCandidate(content = content, kind = kind, confidence = 0.8f)

    private fun stubExisting(vararg existing: Memory) {
        val entities = existing.map { it.toEntity() }
        coEvery { memoryDao.getActiveMemories(any()) } returns entities
        coEvery { memoryDao.getByNormalizedContent(any()) } answers { entities.firstOrNull { it.normalizedContent == firstArg<String>() } }
        coEvery { memoryDao.getById(any()) } answers { entities.firstOrNull { it.id == firstArg<String>() } }
        coEvery { memoryDao.insert(any()) } returns 1L
    }

    @Test
    fun `save - an exact repeat is refreshed but not reported as saved`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        stubExisting(memory("User prefers dark mode for UI work", MemoryKind.USER_PREFERENCE))
        assertTrue(repository.saveCandidates(listOf(candidate("User prefers dark mode for UI work"))).isEmpty())
        io.mockk.coVerify(exactly = 0) { memoryDao.insert(any()) }
        io.mockk.coVerify(exactly = 1) { memoryDao.update(any()) }
    }

    @Test
    fun `save - reworded same fact is not saved again`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        stubExisting(
            memory("User prefers dark mode for UI work", MemoryKind.USER_PREFERENCE),
            memory("User owns a Pixel 9 Pro", MemoryKind.PERSONAL_FACT)
        )
        listOf(
            "Prefers dark mode for UI work",
            "The user prefers a dark mode for their UI work",
            "User owns a Pixel 9 Pro phone",
            "Owns a Pixel 9 Pro"
        ).forEach { reworded ->
            assertTrue("'$reworded' was saved as new", repository.saveCandidates(listOf(candidate(reworded))).isEmpty())
        }
        io.mockk.coVerify(exactly = 0) { memoryDao.insert(any()) }
    }

    @Test
    fun `save - a more detailed restatement replaces the old wording`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        stubExisting(memory("User owns a Pixel 9 Pro", MemoryKind.PERSONAL_FACT))
        val updated = io.mockk.slot<com.materialchat.data.local.database.entity.MemoryEntity>()
        coEvery { memoryDao.update(capture(updated)) } returns Unit
        assertTrue(repository.saveCandidates(listOf(candidate("User owns a Pixel 9 Pro in obsidian black"))).isEmpty())
        assertEquals("User owns a Pixel 9 Pro in obsidian black", updated.captured.content)
    }

    @Test
    fun `save - genuinely different facts are still saved`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        stubExisting(
            memory("User lives in Berlin", MemoryKind.PERSONAL_FACT),
            memory("User prefers dark mode for UI work", MemoryKind.USER_PREFERENCE)
        )
        listOf(
            "User works in Munich",
            "User prefers light mode when reading",
            "User's girlfriend Maya works as a nurse"
        ).forEach { fresh ->
            assertEquals("'$fresh' was not saved", 1, repository.saveCandidates(listOf(candidate(fresh))).size)
        }
    }

    private val everydayMemories = listOf(
        memory("MaterialChat is built with Kotlin and Jetpack Compose", MemoryKind.PROJECT_FACT, 0.86f),
        memory("User lives in Berlin", MemoryKind.PERSONAL_FACT, 0.86f),
        memory("User owns a Pixel 9 Pro", MemoryKind.PERSONAL_FACT, 0.86f),
        memory("User's girlfriend Maya works as a nurse", MemoryKind.RELATIONSHIP, 0.86f),
        memory("User prefers concise answers with code first", MemoryKind.USER_PREFERENCE, 0.86f),
        memory("User works as an Android developer", MemoryKind.PERSONAL_FACT, 0.86f)
    )

    @Test
    fun `recall - everyday messages do not pull in unrelated memories`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns everydayMemories.map { it.toEntity() }
        listOf(
            "I need to finish the report before Friday",
            "How much memory does a Raspberry Pi 5 have?",
            "Remember to add tests to the PR description",
            "My business partner wants the API spec by Monday",
            "Family friendly restaurants in Lyon",
            "Why does android battery drain so fast",
            "What do you know about Rust lifetimes?",
            "Previously the build took 3 minutes, now 10",
            "Write a cover letter for a nurse position",
            "Explain how a phone camera sensor works",
            "My job interview is tomorrow, any tips",
            "Compose a short poem about autumn"
        ).forEach { query ->
            val recalled = repository.recall(query = query, limit = 3)
            assertTrue("'$query' recalled ${recalled.map { it.memory.content }}", recalled.isEmpty())
        }
    }

    @Test
    fun `recall - relevant messages still recall the right memory`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns everydayMemories.map { it.toEntity() }
        mapOf(
            "What phone do I have?" to "User owns a Pixel 9 Pro",
            "Where do I live?" to "User lives in Berlin",
            "What does my girlfriend do for work?" to "User's girlfriend Maya works as a nurse",
            "Add a Jetpack Compose screen to MaterialChat" to "MaterialChat is built with Kotlin and Jetpack Compose",
            "Show me a Kotlin Compose list example" to "MaterialChat is built with Kotlin and Jetpack Compose"
        ).forEach { (query, expected) ->
            val recalled = repository.recall(query = query, limit = 3).map { it.memory.content }
            assertTrue("'$query' recalled $recalled", expected in recalled)
        }
    }

    @Test
    fun `recall - what do you remember about me returns everything`() = runTest {
        repository = MemoryRepositoryImpl(memoryDao, StandardTestDispatcher(testScheduler))
        coEvery { memoryDao.getActiveMemories(any()) } returns everydayMemories.map { it.toEntity() }
        assertEquals(3, repository.recall(query = "What do you know about me?", limit = 3).size)
    }

    private fun memory(
        content: String,
        kind: MemoryKind,
        confidence: Float = 0.78f
    ): Memory = memoryOf(content, kind, confidence)

    private fun memoryOf(
        content: String,
        kind: MemoryKind,
        confidence: Float
    ) = Memory(
        id = content.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-'),
        content = content,
        kind = kind,
        confidence = confidence,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun snippet(content: String) = MemorySnippet(
        id = "snippet-msg-1",
        conversationId = "conv-1",
        messageId = "msg-1",
        role = MessageRole.USER,
        content = content,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )
}
