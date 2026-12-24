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
internal enum class NewChatKind(val label: String, val icon: ImageVector) {
    Plain("New chat", Icons.Filled.Add),
    WithoutMemory("New chat without memory", Icons.Outlined.HistoryToggleOff),
    Temporary("Temporary chat", Icons.Outlined.AutoDelete)
}

/** [NewChatKind] as a menu of its own: without glass, and where there is no room to pour them out. */
@Composable
internal fun NewChatMenu(expanded: Boolean, onDismiss: () -> Unit, onStart: (NewChatKind) -> Unit) {
    val haptics = rememberHapticFeedback()
    val hapticsEnabled = LocalNavigationHapticsEnabled.current
    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        NewChatKind.entries.forEach { kind ->
            DropdownMenuItem(
                text = { Text(kind.label) },
                onClick = {
                    haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                    onDismiss()
                    onStart(kind)
                },
                leadingIcon = { Icon(imageVector = kind.icon, contentDescription = null) }
            )
        }
    }
}
