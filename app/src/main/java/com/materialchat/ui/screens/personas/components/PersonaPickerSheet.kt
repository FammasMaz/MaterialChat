package com.materialchat.ui.screens.personas.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import kotlin.math.absoluteValue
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
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonaPickerSheet(
    personas: List<Persona>,
    isVisible: Boolean,
    onDismiss: () -> Unit,
    onPersonaSelected: (Persona) -> Unit,
    onNewChatWithoutMemory: (() -> Unit)? = null
) {
    if (!isVisible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = ExpressiveShapes.BottomSheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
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

            Spacer(modifier = Modifier.height(8.dp))

            if (onNewChatWithoutMemory != null) {
                // A clean slate: no saved memories, no past chats, nothing saved from it.
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = ExpressiveShapes.MenuSelection,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    onClick = onNewChatWithoutMemory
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
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HistoryToggleOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "New chat without memory",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Doesn't use or update your memories and past chats",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // No-persona option
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 4.dp),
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
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "\uD83D\uDCAC",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        // Row text on the 50% surfaceContainerHighest wash over the sheet (W7 #6).
                        Text(
                            text = "No persona",
                            style = MaterialTheme.typography.titleSmall,
                            color = rememberHomeSettingsPalette()[HomeSettingsSlot.PickerRowTitle]
                        )
                        Text(
                            text = "Use the default system prompt",
                            style = MaterialTheme.typography.bodySmall,
                            color = rememberHomeSettingsPalette()[HomeSettingsSlot.PickerRowSupporting]
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Persona list
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(
                    items = personas,
                    key = { it.id }
                ) { persona ->
                    PersonaPickerItem(
                        persona = persona,
                        onClick = { onPersonaSelected(persona) }
                    )
                }
            }
        }
    }
}

/**
 * Single row item in the persona picker.
 */
@Composable
private fun PersonaPickerItem(
    persona: Persona,
    onClick: () -> Unit
) {
    val hue = ((persona.colorSeed ?: persona.name.hashCode().absoluteValue) % 360).toFloat()
    val accentColor = Color.hsl(hue, 0.35f, 0.85f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = ExpressiveShapes.MenuSelection,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Emoji avatar
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accentColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = persona.emoji,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Name and description
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = persona.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = rememberHomeSettingsPalette()[HomeSettingsSlot.PickerRowTitle],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (persona.description.isNotBlank()) {
                    Text(
                        text = persona.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = rememberHomeSettingsPalette()[HomeSettingsSlot.PickerRowSupporting],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
