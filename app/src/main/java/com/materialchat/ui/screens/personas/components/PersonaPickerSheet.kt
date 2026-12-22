package com.materialchat.ui.screens.personas.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.Persona
import com.materialchat.ui.components.AppBottomSheet
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.components.HomeSettingsSlot
import com.materialchat.ui.components.SheetGutter
import com.materialchat.ui.components.SheetHeader
import com.materialchat.ui.components.rememberHomeSettingsPalette

/**
 * Quick-picker bottom sheet for selecting a persona when starting a new conversation.
 *
 * Shows a compact list of all personas with emoji, name, and description.
 *
 * @param personas The list of available personas
 * @param isVisible Whether the sheet is visible
 * @param onDismiss Called when the sheet is dismissed
 * @param onPersonaSelected Called with the selected persona
 * @param onNoPersona Called to start a plain chat, without a persona
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonaPickerSheet(
    personas: List<Persona>,
    isVisible: Boolean,
    onDismiss: () -> Unit,
    onPersonaSelected: (Persona) -> Unit,
    onNoPersona: () -> Unit,
    onNewChatWithoutMemory: (() -> Unit)? = null
) {
    if (!isVisible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 16.dp)
        ) {
            // Shared sheet header (same family as the chat and settings sheets).
            SheetHeader(
                title = "Choose a persona",
                onClose = onDismiss,
                modifier = Modifier.padding(horizontal = SheetGutter)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier.padding(horizontal = SheetGutter),
                verticalArrangement = Arrangement.spacedBy(RowGap)
            ) {
                if (onNewChatWithoutMemory != null) {
                    // A clean slate: no saved memories, no past chats, nothing saved from it.
                    PickerRow(
                        title = "New chat without memory",
                        supporting = "Doesn't use or update your memories and past chats",
                        onClick = onNewChatWithoutMemory
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.HistoryToggleOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                PickerRow(
                    title = "No persona",
                    supporting = "Use the default system prompt",
                    onClick = onNoPersona
                ) {
                    Text(text = "\uD83D\uDCAC", style = MaterialTheme.typography.titleMedium)
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                    items(
                        items = personas,
                        key = { it.id }
                    ) { persona ->
                        PickerRow(
                            title = persona.name,
                            supporting = persona.description,
                            onClick = { onPersonaSelected(persona) },
                            tileColor = personaColor(persona)
                        ) {
                            Text(text = persona.emoji, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}

private val RowGap = 8.dp

/** One way to start a chat: a round tile with [tile] in it, a name and a line about it. */
@Composable
private fun PickerRow(
    title: String,
    supporting: String,
    onClick: () -> Unit,
    tileColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tile: @Composable () -> Unit
) {
    // Row text on the 50% surfaceContainerHighest wash over the sheet (W7 #6).
    val palette = rememberHomeSettingsPalette()
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ExpressiveShapes.MenuSelection,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tileColor),
                contentAlignment = Alignment.Center
            ) {
                tile()
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette[HomeSettingsSlot.PickerRowTitle],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting.isNotBlank()) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette[HomeSettingsSlot.PickerRowSupporting],
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
