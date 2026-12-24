package com.materialchat.ui.screens.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.SquircleShape

/**
 * One model in a list to choose from. The chosen one sits on a tonal squircle that tightens on the
 * spatial spring; every row compresses on press.
 */
@Composable
internal fun ModelRow(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    provider: String? = null,
    selectedDescription: String = "Current model"
) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val tone by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer.let { if (isSelected) it else it.copy(alpha = 0f) },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "modelRowTone"
    )
    val radius by animateDpAsState(
        targetValue = when {
            isPressed -> ExpressiveShapes.RowTile.Resting
            isSelected -> ExpressiveShapes.RowTile.Pressed
            else -> ExpressiveShapes.SwipeAction.Emphasized
        },
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "modelRowRadius"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "modelRowScale"
    )
    val shape = SquircleShape(radius)
    val content = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(tone, shape)
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.RadioButton
            ) {
                haptics.perform(HapticPattern.CLICK)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = if (provider == null) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = content
            )
            if (provider != null) {
                Text(
                    text = provider,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSelected) content else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = selectedDescription,
                modifier = Modifier.padding(start = 8.dp).size(20.dp),
                tint = content
            )
        }
    }
}
