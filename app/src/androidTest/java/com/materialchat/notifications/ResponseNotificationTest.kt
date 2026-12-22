package com.materialchat.notifications

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.MainActivity
import com.materialchat.ui.navigation.AssistantLaunchRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tapping "Response ready" opens the chat with the response, not wherever the app was left. */
@RunWith(AndroidJUnit4::class)
class ResponseNotificationTest {
    @Test
    fun theTapAsksForTheChat() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = AppNotificationManager.openChatIntent(context, "chat-7")

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        // The same reading MainActivity does.
        val route = AssistantLaunchRoute()
        assertTrue(route.accept(intent.action, intent.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID)))
        assertEquals("chat-7", route.pendingConversationId)
    }
}
