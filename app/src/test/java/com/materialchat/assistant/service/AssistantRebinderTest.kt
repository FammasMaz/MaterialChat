package com.materialchat.assistant.service

import android.content.pm.PackageManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * After an update Android can be left without a binding to the assistant the user selected.
 * The repair must fire in exactly that state and nowhere else: touching the component while
 * the user has deliberately selected another assistant would fight them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantRebinderTest {

    private var requests = 0

    private suspend fun rebind(
        selected: Boolean = true,
        requestWorks: Boolean = true,
        connected: () -> Boolean
    ): RebindResult = AssistantRebinder.rebind(
        isSelected = { selected },
        isConnected = connected,
        requestRebind = { requests++; requestWorks },
        graceMillis = AssistantRebinder.GRACE_MILLIS
    )

    @Test fun `repairs a dead binding once when we are the selected assistant`() = runTest {
        assertEquals(RebindResult.Reconnected, rebind(connected = { requests > 0 }))
        assertEquals(1, requests)
    }

    @Test fun `leaves a working binding alone without waiting`() = runTest {
        assertEquals(RebindResult.AlreadyConnected, rebind(connected = { true }))
        assertEquals(0, requests)
        assertEquals(0L, currentTime)
    }

    @Test fun `lets Android connect by itself after the update`() = runTest {
        assertEquals(RebindResult.AlreadyConnected, rebind(connected = { currentTime >= 2_000L }))
        assertEquals(0, requests)
    }

    @Test fun `never touches the binding when another assistant is selected`() = runTest {
        assertEquals(RebindResult.NotSelected, rebind(selected = false, connected = { false }))
        assertEquals(0, requests)
    }

    @Test fun `says so when the repair does not help`() = runTest {
        assertEquals(RebindResult.StillDisconnected, rebind(connected = { false }))
        assertEquals(RebindResult.StillDisconnected, rebind(requestWorks = false, connected = { false }))
    }

    @Test fun `every repair changes the state and never disables the service`() {
        val default = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        assertEquals(enabled, AssistantRebinder.otherEnabledState(default))
        assertEquals(default, AssistantRebinder.otherEnabledState(enabled))
    }
}
