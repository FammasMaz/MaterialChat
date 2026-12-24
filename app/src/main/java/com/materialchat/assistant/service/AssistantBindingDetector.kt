package com.materialchat.assistant.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads whether Android is actually routing assistant invocations to MaterialChat.
 *
 * See [AssistantBindingStatus] for why this can be false even though MaterialChat
 * is still the selected assistant.
 */
@Singleton
class AssistantBindingDetector @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val serviceComponent = ComponentName(
        context.packageName,
        MaterialChatVoiceInteractionService::class.java.name
    )

    fun currentStatus(): AssistantBindingStatus = AssistantBindingStatus.resolve(
        isSelectedAssistant = isSelectedAssistant(),
        isServiceActive = isServiceActive()
    )

    /**
     * Whether MaterialChat is the assistant Android has on record. Despite its name,
     * isActiveService only compares the stored setting with our component: it stays true
     * while the binding is dead.
     */
    fun isSelectedAssistant(): Boolean = runCatching {
        VoiceInteractionService.isActiveService(context, serviceComponent)
    }.getOrDefault(false)

    /**
     * Whether the platform currently holds a live binding to our assistant service.
     *
     * This is the check that detects the post-update breakage: the setting still
     * names MaterialChat, but Android never connected to the service.
     */
    fun isServiceActive(): Boolean = MaterialChatVoiceInteractionService.isConnected

    /**
     * Opens the system screen where the user can re-select the assistant. Re-asserting
     * the selection is what makes the platform rebuild its binding.
     */
    fun reconnectIntent(): android.content.Intent {
        val intent = android.content.Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) {
                return roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return intent
    }
}
