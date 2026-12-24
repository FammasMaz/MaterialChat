package com.materialchat.di

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.repository.ArenaRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.PersonaRepository
import com.materialchat.domain.repository.ProviderRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

/** Rotating the phone recreates the activity, which runs the start-up work again. */
class AppInitializerTest {
    private val conversations = mockk<ConversationRepository>(relaxed = true)
    private val providers = mockk<ProviderRepository>(relaxed = true)
    private val personas = mockk<PersonaRepository>(relaxed = true)
    private val preferences = mockk<AppPreferences>(relaxed = true)
    private val arena = mockk<ArenaRepository>(relaxed = true)
    private val seeded = MutableStateFlow(false)
    private val initializer = AppInitializer(providers, conversations, personas, mockk(relaxed = true), preferences, arena)

    @Test
    fun `rotation keeps the open temporary chat and deleted on-device providers`() = runTest {
        every { preferences.firstLaunchComplete } returns flowOf(true)
        every { preferences.onboardingPreferenceSet } returns flowOf(true)
        every { preferences.onDeviceProvidersSeeded } returns seeded
        coEvery { preferences.setOnDeviceProvidersSeeded() } answers { seeded.value = true }
        coEvery { personas.getBuiltinPersonaCount() } returns 1
        // Never lists them, as if the user deleted both right after they were added.
        coEvery { providers.getProviders() } returns emptyList()

        assertFalse(initializer.needsSetup())
        repeat(2) { initializer.initializeIfNeeded() }

        coVerify(exactly = 1) { conversations.deleteEphemeralConversations() }
        // After the temporary chats, so that a vs held in one goes with it.
        coVerify(exactly = 1) { arena.deleteBattlesOfDeletedChats() }
        coVerify(exactly = 2) { providers.addProvider(any(), any()) }
    }
}
