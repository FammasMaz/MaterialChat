package com.materialchat.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.materialchat.ui.components.AppDropdownMenu
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.LocalNavigationHapticsEnabled

/** What a screen reader says after "double tap and hold to" on the + button. */
internal const val NEW_CHAT_MENU_LABEL = "choose what kind of chat to start"

/** The kinds of chat the + button can start, shown when it is held. */
@Composable
internal fun NewChatMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onNewChatWithoutMemory: () -> Unit,
    onTemporaryChat: () -> Unit
) {
    val haptics = rememberHapticFeedback()
    val hapticsEnabled = LocalNavigationHapticsEnabled.current

    @Composable
    fun Item(text: String, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        onClick = {
            haptics.perform(HapticPattern.CLICK, hapticsEnabled)
            onDismiss()
            onClick()
        },
        leadingIcon = { Icon(imageVector = icon, contentDescription = null) }
    )

    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Item("New chat", Icons.Filled.Add, onNewChat)
        Item("New chat without memory", Icons.Outlined.HistoryToggleOff, onNewChatWithoutMemory)
        Item("Temporary chat", Icons.Outlined.AutoDelete, onTemporaryChat)
    }
}
