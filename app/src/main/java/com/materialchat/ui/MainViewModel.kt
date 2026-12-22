package com.materialchat.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import com.materialchat.ui.theme.CopyRules
import androidx.lifecycle.viewModelScope
import com.materialchat.BuildConfig
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.monetization.MonetizationManager
import com.materialchat.domain.model.Persona
import com.materialchat.domain.usecase.CreateConversationUseCase
import com.materialchat.domain.usecase.ManagePersonasUseCase
import com.materialchat.ui.whatsnew.WhatsNew
import com.materialchat.ui.whatsnew.WhatsNewRelease
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A failure of a floating-toolbar action. [offerSettings] when Settings is where it gets fixed. */
data class MainError(val message: String, val offerSettings: Boolean = false)

/**
 * App-level ViewModel for actions accessible from the floating toolbar.
 * Handles conversation creation (New Chat FAB) independent of screen scope.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val createConversationUseCase: CreateConversationUseCase,
    private val managePersonasUseCase: ManagePersonasUseCase,
    private val appPreferences: AppPreferences,
    monetizationManager: MonetizationManager,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _navigateToChat = MutableSharedFlow<String>()
    val navigateToChat = _navigateToChat.asSharedFlow()

    private val _showError = MutableSharedFlow<MainError>()
    val showError = _showError.asSharedFlow()

    /** Whether the persona picker bottom sheet is visible. */
    private val _showPersonaPicker = MutableStateFlow(false)
    val showPersonaPicker: StateFlow<Boolean> = _showPersonaPicker.asStateFlow()

    /** Reactive list of all personas for the picker. */
    val personas: Flow<List<Persona>> = managePersonasUseCase.observeAllPersonas()

    /** Premium state used by the app shell to decide whether ads should be shown. */
    val premiumState = monetizationManager.premiumState

    /** Notes of the versions installed since the user last looked; empty when there is nothing new. */
    private val _whatsNew = MutableStateFlow<List<WhatsNewRelease>>(emptyList())
    val whatsNew: StateFlow<List<WhatsNewRelease>> = _whatsNew.asStateFlow()

    init {
        viewModelScope.launch { findWhatsNew() }
    }

    private suspend fun findWhatsNew() {
        val seen = appPreferences.whatsNewSeenVersion.first()
        if (seen == BuildConfig.VERSION_NAME) return
        // To someone who just installed the app everything is new.
        val unseen = if (appPreferences.onboardingComplete.first()) {
            WhatsNew.unseen(WhatsNew.load(appContext), seen, BuildConfig.VERSION_NAME)
        } else {
            emptyList()
        }
        if (unseen.isEmpty()) {
            appPreferences.setWhatsNewSeenVersion(BuildConfig.VERSION_NAME)
        } else {
            _whatsNew.value = unseen
        }
    }

    fun dismissWhatsNew() {
        _whatsNew.value = emptyList()
        viewModelScope.launch { appPreferences.setWhatsNewSeenVersion(BuildConfig.VERSION_NAME) }
    }

    fun showPersonaPicker() { _showPersonaPicker.value = true }
    fun hidePersonaPicker() { _showPersonaPicker.value = false }

    fun createNewConversation() {
        viewModelScope.launch {
            try {
                val conversationId = createConversationUseCase()
                _navigateToChat.emit(conversationId)
            } catch (e: IllegalStateException) {
                _showError.emit(MainError("No provider configured", offerSettings = true))
            } catch (e: Exception) {
                _showError.emit(MainError(CopyRules.failureLine("create the conversation")))
            }
        }
    }

    fun createTemporaryConversation() {
        viewModelScope.launch {
            try {
                val conversationId = createConversationUseCase.temporary()
                _navigateToChat.emit(conversationId)
            } catch (e: IllegalStateException) {
                _showError.emit(MainError("No provider configured", offerSettings = true))
            } catch (e: Exception) {
                _showError.emit(MainError(CopyRules.failureLine("create a temporary conversation")))
            }
        }
    }

    fun createConversationWithoutMemory() {
        viewModelScope.launch {
            try {
                val conversationId = createConversationUseCase.withoutMemory()
                _navigateToChat.emit(conversationId)
            } catch (e: IllegalStateException) {
                _showError.emit(MainError("No provider configured", offerSettings = true))
            } catch (e: Exception) {
                _showError.emit(MainError(CopyRules.failureLine("create the conversation")))
            }
            _showPersonaPicker.value = false
        }
    }

    fun createNewConversationWithPersona(personaId: String) {
        viewModelScope.launch {
            try {
                val conversationId = createConversationUseCase.withPersona(personaId)
                _navigateToChat.emit(conversationId)
            } catch (e: IllegalStateException) {
                _showError.emit(MainError("No provider configured", offerSettings = true))
            } catch (e: Exception) {
                _showError.emit(MainError(CopyRules.failureLine("create the conversation")))
            }
            _showPersonaPicker.value = false
        }
    }
}
