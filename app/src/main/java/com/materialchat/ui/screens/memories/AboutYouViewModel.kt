package com.materialchat.ui.screens.memories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.usecase.ChatHistoryMemoryUseCase
import com.materialchat.domain.usecase.ProfileRebuildException
import com.materialchat.ui.theme.CopyRules
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AboutYouUiState(
    val profile: String = "",
    val builtAt: Long = 0L,
    val chatHistoryEnabled: Boolean = true,
    val isRebuilding: Boolean = false,
    /** Past chats the full-history search covers. */
    val searchableChats: Int = 0
)

/**
 * The "About you" profile card on the Memories screen: the summary that "Reference chat history"
 * sends with cloud requests. Users can read, edit, rebuild, or clear it.
 */
@HiltViewModel
class AboutYouViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val chatHistoryMemory: ChatHistoryMemoryUseCase,
    private val conversationRepository: com.materialchat.domain.repository.ConversationRepository
) : ViewModel() {

    private val rebuilding = MutableStateFlow(false)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val uiState: StateFlow<AboutYouUiState> = combine(
        appPreferences.userProfileText,
        appPreferences.userProfileBuiltAt,
        appPreferences.referenceChatHistory,
        rebuilding,
        conversationRepository.observeSearchableChatCount()
    ) { profile, builtAt, enabled, isRebuilding, chats ->
        AboutYouUiState(profile, builtAt, enabled, isRebuilding, chats)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AboutYouUiState())

    fun save(text: String) {
        viewModelScope.launch {
            runCatching { appPreferences.setUserProfile(text.trim()) }
                .onFailure { _messages.emit(CopyRules.failureLine("save your profile")) }
        }
    }

    fun rebuild() {
        if (rebuilding.value) return
        rebuilding.value = true
        viewModelScope.launch {
            try {
                runCatching { chatHistoryMemory.rebuildProfile() }
                    .fold({ it }, { Result.failure(it) })
                    .onSuccess { _messages.emit("Profile updated from your recent chats") }
                    .onFailure { _messages.emit(rebuildFailureLine(it)) }
            } finally {
                rebuilding.value = false
            }
        }
    }

    private fun rebuildFailureLine(error: Throwable): String =
        when ((error as? ProfileRebuildException)?.reason) {
            ProfileRebuildException.Reason.ALREADY_RUNNING -> "Your profile is already updating"
            ProfileRebuildException.Reason.NO_NEW_CHATS -> "No new chats since the last update"
            ProfileRebuildException.Reason.NO_CLOUD_MODEL -> "Add a cloud provider to build your profile"
            ProfileRebuildException.Reason.EDITED_MEANWHILE -> "Kept your edit; the update was discarded"
            else -> CopyRules.failureLine("update your profile")
        }

    fun clear() {
        viewModelScope.launch {
            runCatching { appPreferences.clearUserProfile() }
                .onFailure { _messages.emit(CopyRules.failureLine("clear your profile")) }
        }
    }
}
