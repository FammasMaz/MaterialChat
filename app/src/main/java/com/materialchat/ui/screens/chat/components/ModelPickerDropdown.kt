package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.GlassMenuChip
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.DropdownMenuItem
import com.materialchat.ui.components.AppDropdownMenu
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.SquircleShape
import com.materialchat.ui.theme.readableMutedOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.AiModel
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback

/**
 * Model picker dropdown for selecting AI models.
 *
 * This component displays the current model name as a clickable text
 * that opens a dropdown menu with available models from the provider.
 * Features Material 3 Expressive animations and styling.
 *
 * @param currentModel The currently selected model name
 * @param availableModels List of available models from the provider
 * @param isLoadingModels Whether models are currently being fetched
 * @param isStreaming Whether a message is currently being streamed (disables picker)
 * @param onModelSelected Callback when a model is selected
 * @param onLoadModels Callback to trigger model loading when dropdown opens
 * @param modifier Optional modifier for the component
 */
@Composable
fun ModelPickerDropdown(
    currentModel: String,
    availableModels: List<AiModel>,
    isLoadingModels: Boolean,
    isStreaming: Boolean,
    onModelSelected: (AiModel) -> Unit,
    onLoadModels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticFeedback()
    var expanded by remember(isStreaming) { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Spring-physics scale animation on press
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "scale"
    )

    // Load models when dropdown opens
    LaunchedEffect(expanded) {
        if (expanded && availableModels.isEmpty() && !isLoadingModels) {
            onLoadModels()
        }
    }

    Box(modifier = modifier) {
        // Clickable model name with arrow indicator
        ModelButton(
            modelName = currentModel,
            isExpanded = expanded,
            isEnabled = !isStreaming,
            scale = scale,
            interactionSource = interactionSource,
            onClick = { if (!isStreaming) { haptics.perform(HapticPattern.CLICK); expanded = true } }
        )

        // Dropdown menu with models
        ModelDropdownMenu(
            expanded = expanded,
            currentModel = currentModel,
            availableModels = availableModels,
            isLoadingModels = isLoadingModels,
            onDismiss = { expanded = false },
            onModelSelected = { model ->
                expanded = false
                onModelSelected(model)
            }
        )
    }
}

/**
 * The clickable button showing current model name as a proper M3 Expressive pill.
 */
@Composable
private fun ModelButton(
    modelName: String,
    isExpanded: Boolean,
    isEnabled: Boolean,
    scale: Float,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit
) {
    // The solid fill its text colour is made for; at 72% the text was too faint to read well.
    val containerColor = MaterialTheme.colorScheme.secondaryContainer
    val contentColor by animateColorAsState(
        targetValue = if (isEnabled) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            // Disabled while streaming: muted role resolved on the pill fill, not an on* role at alpha.
            MaterialTheme.colorScheme.readableMutedOn(MaterialTheme.colorScheme.secondaryContainer)
        },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "modelButtonContentColor"
    )

    val glass = glassScope()
    if (glass != null) {
        glass.GlassMenuChip(
            text = modelName.ifEmpty { "Select model" },
            expanded = isExpanded,
            enabled = isEnabled,
            containerColor = containerColor,
            contentColor = contentColor,
            onClick = onClick
        )
        return
    }

    // Open-state morph: the pill squares to 10dp corners while the menu is up so it reads as
    // the anchor of the dropdown, and rounds back on the spatial spring when it closes.
    val corner by animateDpAsState(
        targetValue = if (isExpanded) 10.dp else 16.dp,
        animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
        label = "modelButtonCorner"
    )
    Surface(
        onClick = onClick,
        enabled = isEnabled,
        shape = RoundedCornerShape(corner),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        interactionSource = interactionSource,
        modifier = Modifier
            .scale(scale)
            .defaultMinSize(minHeight = 32.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = modelName.ifEmpty { "Select model" },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.width(4.dp))

            Icon(
                imageVector = if (isExpanded) {
                    Icons.Filled.KeyboardArrowUp
                } else {
                    Icons.Filled.KeyboardArrowDown
                },
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                modifier = Modifier.size(16.dp),
                tint = contentColor
            )
        }
    }
}

/**
 * Dropdown menu containing the list of available models.
 */
@Composable
private fun ModelDropdownMenu(
    expanded: Boolean,
    currentModel: String,
    availableModels: List<AiModel>,
    isLoadingModels: Boolean,
    onDismiss: () -> Unit,
    onModelSelected: (AiModel) -> Unit
) {
    AppDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .heightIn(max = 300.dp)
    ) {
        when {
            isLoadingModels -> {
                LoadingMenuItem()
            }
            availableModels.isEmpty() -> {
                EmptyMenuItem()
            }
            else -> {
                availableModels.forEach { model ->
                    ModelMenuItem(
                        model = model,
                        isSelected = model.id == currentModel || model.name == currentModel,
                        onClick = { onModelSelected(model) }
                    )
                }
            }
        }
    }
}

/**
 * Loading state menu item.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingMenuItem() {
    MenuNote {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            LoadingIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Loading models\u2026",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A line in a menu that only informs. A menu item would ripple and be announced as a button. */
@Composable
internal fun MenuNote(minHeight: Dp = 48.dp, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = minHeight)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        content()
    }
}

/**
 * Empty state menu item when no models are available.
 */
@Composable
private fun EmptyMenuItem() {
    MenuNote {
        Text(
            text = "No models available",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Individual model menu item with selection indicator.
 */
@Composable
private fun ModelMenuItem(
    model: AiModel,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val haptics = rememberHapticFeedback()
    val selectionTone by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0f)
        },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "modelMenuSelectionTone"
    )
    val selectionRadius by animateDpAsState(
        targetValue = if (isSelected) 16.dp else 24.dp,
        animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
        label = "modelMenuSelectionRadius"
    )
    // Animate text color on selection
    val textColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "textColor"
    )

    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = model.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = textColor,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (isSelected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        },
        onClick = { haptics.perform(HapticPattern.CLICK); onClick() },
        // M3 Expressive: the selected row is a solid tonal squircle, not a translucent wash.
        // Selection morphs in: the tone fades on the effects spring while the squircle
        // tightens from 24dp to the 16dp MenuSelection radius on the spatial spring.
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .clip(SquircleShape(selectionRadius))
            .background(selectionTone)
    )
}
