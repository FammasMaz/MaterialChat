package com.materialchat.ui.whatsnew

import android.content.Context
import com.materialchat.BuildConfig
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.ui.MainViewModel
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class WhatsNewTest {
    private val shipped = listOf(File("src/main/assets"), File("app/src/main/assets"))
        .first(File::isDirectory).resolve(WhatsNew.ASSET).readText()

    private val sample = """
        ## 2.10.0 | 2026-12-22
        New
        - First
        - Second
        Fixed
        - Third

        ## 2.9.0 | 2026-12-01
        Improved
        - Older
    """.trimIndent()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `notes are read in the order of the file`() {
        assertEquals(
            listOf(
                WhatsNewRelease(
                    "2.10.0", "2026-12-22",
                    listOf(
                        WhatsNewSection("New", listOf("First", "Second")),
                        WhatsNewSection("Fixed", listOf("Third"))
                    )
                ),
                WhatsNewRelease("2.9.0", "2026-12-01", listOf(WhatsNewSection("Improved", listOf("Older"))))
            ),
            WhatsNew.parse(sample)
        )
    }

    @Test
    fun `an update shows every version since the last look`() {
        val releases = WhatsNew.parse(sample)
        fun shown(seen: String?, current: String) = WhatsNew.unseen(releases, seen, current).map { it.version }
        assertEquals(listOf("2.10.0", "2.9.0"), shown("2.8.4", "2.10.0"))
        assertEquals(listOf("2.10.0"), shown("2.9.0", "2.10.0"))
        assertEquals(emptyList<String>(), shown("2.10.0", "2.10.0"))
        assertEquals("the first version with this sheet", listOf("2.10.0"), shown(null, "2.10.0"))
        assertEquals("notes of a version that is not installed", listOf("2.9.0"), shown(null, "2.9.0"))
    }

    @Test
    fun `the installed version has short notes in known groups`() {
        val releases = WhatsNew.parse(shipped)
        assertEquals(BuildConfig.VERSION_NAME, releases.first().version)
        releases.forEach { release ->
            assertTrue(release.version, release.date.matches(Regex("""\d{4}-\d{2}-\d{2}""")))
            assertTrue(release.version, release.sections.isNotEmpty())
            release.sections.forEach { section ->
                assertTrue(section.title, section.title in setOf("New", "Improved", "Fixed"))
                assertTrue(release.version, section.items.isNotEmpty())
                section.items.forEach { assertTrue(it, it.length <= 160) }
            }
        }
    }

    @Test
    fun `an update shows the notes once`() = runBlocking {
        val preferences = preferences(onboarded = true, seen = null)
        val viewModel = viewModel(preferences)
        val shown = withTimeout(5_000) { viewModel.whatsNew.first { it.isNotEmpty() } }
        assertEquals(BuildConfig.VERSION_NAME, shown.single().version)

        viewModel.dismissWhatsNew()

        assertTrue(viewModel.whatsNew.value.isEmpty())
        coVerify(exactly = 1) { preferences.setWhatsNewSeenVersion(BuildConfig.VERSION_NAME) }
    }

    @Test
    fun `a new user is not shown any notes, now or after setting up`() {
        val preferences = preferences(onboarded = false, seen = null)
        assertTrue(viewModel(preferences).whatsNew.value.isEmpty())
        coVerify(exactly = 1) { preferences.setWhatsNewSeenVersion(BuildConfig.VERSION_NAME) }
    }

    private fun preferences(onboarded: Boolean, seen: String?) = mockk<AppPreferences>(relaxed = true) {
        every { onboardingComplete } returns flowOf(onboarded)
        every { whatsNewSeenVersion } returns flowOf(seen)
    }

    private fun viewModel(preferences: AppPreferences): MainViewModel {
        val context = mockk<Context>(relaxed = true)
        every { context.assets.open(WhatsNew.ASSET) } answers { shipped.byteInputStream() }
        return MainViewModel(
            createConversationUseCase = mockk(relaxed = true),
            managePersonasUseCase = mockk(relaxed = true),
            appPreferences = preferences,
            monetizationManager = mockk(relaxed = true),
            appContext = context
        )
    }
}
