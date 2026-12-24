package com.materialchat.di

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Provider
import com.materialchat.domain.repository.ArenaRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.PersonaRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.usecase.GetBuiltinPersonasUseCase
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles app initialization tasks on first launch.
 *
 * This class is responsible for:
 * - Seeding default providers (OpenAI and Ollama templates)
 * - Setting up initial preferences
 * - Marking first launch as complete
 */
@Singleton
class AppInitializer @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val conversationRepository: ConversationRepository,
    private val personaRepository: PersonaRepository,
    private val getBuiltinPersonasUseCase: GetBuiltinPersonasUseCase,
    private val appPreferences: AppPreferences,
    private val arenaRepository: ArenaRepository
) {
    private var temporaryChatsCleared = false

    /** True on a first launch or the first launch after an old version, when setup must finish first. */
    suspend fun needsSetup(): Boolean =
        !appPreferences.firstLaunchComplete.first() || !appPreferences.onboardingPreferenceSet.first()

    /**
     * Initializes the app on first launch.
     *
     * This should be called from the main activity or application startup.
     * The method is idempotent - it will only perform initialization once.
     */
    suspend fun initializeIfNeeded() {
        val isFirstLaunchComplete = appPreferences.firstLaunchComplete.first()

        if (!isFirstLaunchComplete) {
            performFirstLaunchSetup()
            appPreferences.setOnboardingComplete(false)
        } else if (!appPreferences.onboardingPreferenceSet.first()) {
            // Existing installs should not be interrupted by first-run onboarding after an upgrade.
            appPreferences.setOnboardingComplete(true)
        }

        // Once per process: this also runs when the activity is recreated, and rotating the phone
        // must not erase the temporary chat on screen.
        if (!temporaryChatsCleared) {
            conversationRepository.deleteEphemeralConversations()
            arenaRepository.deleteBattlesOfDeletedChats()
            temporaryChatsCleared = true
        }

        // Seed built-in personas/providers if missing (covers fresh installs AND upgrades)
        seedBuiltinPersonasIfNeeded()
        seedOnDeviceProvidersIfNeeded()
    }

    /**
     * Performs first launch setup tasks.
     */
    private suspend fun performFirstLaunchSetup() {
        // Seed default providers (OpenAI and Ollama templates)
        providerRepository.seedDefaultProviders()

        // Set default system prompt (already set as default value in AppPreferences,
        // but we explicitly set it here to ensure it's persisted)
        appPreferences.setSystemPrompt(AppPreferences.DEFAULT_SYSTEM_PROMPT)

        // Mark first launch as complete
        appPreferences.setFirstLaunchComplete()
    }

    /**
     * Seeds built-in personas if the database has none.
     * Runs on every launch so upgrading users also receive them.
     */
    private suspend fun seedBuiltinPersonasIfNeeded() {
        val builtinCount = personaRepository.getBuiltinPersonaCount()
        if (builtinCount == 0) {
            val builtins = getBuiltinPersonasUseCase()
            personaRepository.seedBuiltinPersonas(builtins)
        }
    }

    /** Adds the on-device providers once; one the user deletes afterwards stays deleted. */
    private suspend fun seedOnDeviceProvidersIfNeeded() {
        if (appPreferences.onDeviceProvidersSeeded.first()) return
        val providers = providerRepository.getProviders()
        if (providers.none { it.id == "local-litert-lm" }) {
            providerRepository.addProvider(Provider.liteRtLocalTemplate())
        }
        if (providers.none { it.id == "local-gemini-nano" }) {
            providerRepository.addProvider(Provider.geminiNanoTemplate())
        }
        appPreferences.setOnDeviceProvidersSeeded()
    }

    /**
     * Resets the app to first-launch state.
     * This is useful for testing or allowing users to reset the app.
     */
    suspend fun resetToFirstLaunch() {
        appPreferences.clearAll()
    }
}
