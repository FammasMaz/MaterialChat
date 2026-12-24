package com.materialchat.assistant.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Outcome of an attempt to repair the platform's assistant binding. */
enum class RebindResult {
    /** MaterialChat is not the selected assistant; nothing to repair. */
    NotSelected,

    /** Android was already connected to us. */
    AlreadyConnected,

    /** The binding was rebuilt. */
    Reconnected,

    /** The repair did not restore the binding; the user has to re-select the assistant. */
    StillDisconnected
}

/**
 * Repairs the assistant binding that Android can lose when the app is updated.
 *
 * Android 17 QPR2 rebinds the moment an update kills us. The old package is already gone and
 * the new one not there yet, so it finds no service, records "no assistant", and skips the
 * rebind it does once the update is in, because that one needs an assistant on record. The
 * setting still names MaterialChat, so nothing changes until the user picks another assistant
 * and comes back.
 *
 * A change to the selected service's component state makes every Android version bind again,
 * whether it holds a dead binding or none. Going between "default" and "enabled" is such a
 * change, and the service is enabled in both, so we never stop qualifying as the assistant.
 */
@Singleton
class AssistantRebinder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val detector: AssistantBindingDetector
) {

    /** Gives Android [graceMillis] to connect by itself, then repairs the binding. */
    suspend fun rebindIfNeeded(graceMillis: Long = GRACE_MILLIS): RebindResult = lock.withLock {
        rebind(
            isSelected = detector::isSelectedAssistant,
            isConnected = detector::isServiceActive,
            requestRebind = this::changeServiceState,
            graceMillis = graceMillis
        ).also { if (it != RebindResult.NotSelected) Log.i(TAG, "assistant binding: $it") }
    }

    private fun changeServiceState(): Boolean = runCatching {
        val manager = context.packageManager
        val component = ComponentName(context, MaterialChatVoiceInteractionService::class.java)
        manager.setComponentEnabledSetting(
            component,
            otherEnabledState(manager.getComponentEnabledSetting(component)),
            PackageManager.DONT_KILL_APP
        )
    }.onFailure { Log.w(TAG, "could not ask Android to bind the assistant again", it) }.isSuccess

    companion object {
        private const val TAG = "MaterialChatAssistant"

        /** Time Android gets to connect by itself, which it normally does within a second. */
        const val GRACE_MILLIS = 4_000L

        /** Time a repair gets; Android holds component changes back for a second. */
        const val REPAIR_MILLIS = 5_000L

        private const val POLL_MILLIS = 200L

        /** The update receiver and the opened app can both ask at once; one repair is enough. */
        private val lock = Mutex()

        /** Setting the state it already has is no change, so Android would ignore it. */
        internal fun otherEnabledState(current: Int): Int =
            if (current == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }

        /** The repair policy, without Android, so it can be tested. */
        internal suspend fun rebind(
            isSelected: () -> Boolean,
            isConnected: () -> Boolean,
            requestRebind: () -> Boolean,
            graceMillis: Long
        ): RebindResult = when {
            !isSelected() -> RebindResult.NotSelected
            awaitTrue(graceMillis, isConnected) -> RebindResult.AlreadyConnected
            requestRebind() && awaitTrue(REPAIR_MILLIS, isConnected) -> RebindResult.Reconnected
            else -> RebindResult.StillDisconnected
        }

        private suspend fun awaitTrue(timeoutMillis: Long, condition: () -> Boolean): Boolean =
            condition() || withTimeoutOrNull(timeoutMillis) {
                while (!condition()) delay(POLL_MILLIS)
                true
            } ?: false
    }
}
