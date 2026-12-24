package com.materialchat.ui.screens.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.glass.GlassMenuChip
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.readableMutedOn
import com.materialchat.ui.util.ParsedModelName

/**
 * The chat's model as two pills: its provider and its name. Both open the model card, the provider
 * with only that provider's models. A long press switches between the full and the short text.
 *
 * @param isOpen Whether the model card is open
 * @param onClick Opens the card, with the provider to show or null for all of them
 */
@Composable
fun BeautifulModelBadges(
    parsedModel: ParsedModelName,
    isStreaming: Boolean,
    isOpen: Boolean,
    onClick: (provider: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        ModelBadge(
            text = parsedModel.provider,
            abbreviatedText = parsedModel.providerAbbreviated,
            isOpen = isOpen,
            enabled = !isStreaming,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            onClick = { onClick(parsedModel.provider) }
        )
        Spacer(modifier = Modifier.width(6.dp))
        ModelBadge(
            text = parsedModel.model.ifEmpty { "Select model" },
            abbreviatedText = parsedModel.modelAbbreviated.ifEmpty { "Select model" },
            isOpen = isOpen,
            enabled = !isStreaming,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            onClick = { onClick(null) }
        )
    }
}

/** One pill, always solid: its label colour is only readable on the full container colour. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModelBadge(
    text: String,
    abbreviatedText: String,
    isOpen: Boolean,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var showsFullText by remember { mutableStateOf(true) }
    val label = if (showsFullText) text else abbreviatedText
    val labelColor by animateColorAsState(
        targetValue = if (enabled) contentColor else MaterialTheme.colorScheme.readableMutedOn(containerColor),
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "modelBadgeContent"
    )
    val open = {
        haptics.perform(HapticPattern.CLICK)
        onClick()
    }
    val toggleText = { showsFullText = !showsFullText }

    val glass = glassScope()
    if (glass != null) {
        glass.GlassMenuChip(
            text = label,
            expanded = isOpen,
            enabled = enabled,
            containerColor = containerColor,
            contentColor = labelColor,
            onClick = open,
            onLongClick = toggleText
        )
        return
    }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "modelBadgeScale"
    )
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .scale(scale)
            .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
            .clip(CustomShapes.Pill)
            .background(containerColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                onClick = open,
                onLongClick = toggleText
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .animateContentSize(animationSpec = ExpressiveMotion.Spatial.contentSize()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (isOpen) "Collapse" else "Expand",
            modifier = Modifier.size(18.dp),
            tint = labelColor
        )
    }
}
