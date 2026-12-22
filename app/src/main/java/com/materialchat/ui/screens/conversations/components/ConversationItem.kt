package com.materialchat.ui.screens.conversations.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.ui.screens.conversations.ConversationUiItem
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.components.HomeSettingsSlot
import com.materialchat.ui.components.rememberHomeSettingsPalette
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.SquircleShape

/**
 * M3 Expressive conversation item in the conversations list.
 *
 * Design specifications per M3 Expressive:
 * - Uses `surfaceContainer` for container (medium emphasis)
 * - Uses `primaryContainer` for provider badge
 * - Uses `outlineVariant` for dividers
 * - Shape morphing on press: resting → less rounded when pressed
 * - 48dp+ minimum touch target (row height)
 * - Spring-based animations:
 *   - Spatial (scale, shape): damping=0.6, stiffness=500 (fast)
 *   - Effects (color): damping=1.0, stiffness=300 (no overshoot)
 *
 * @param conversationItem The conversation data to display
 * @param onClick Callback when the item is clicked
 * @param onLongClick Callback when the item is long-pressed
 * @param shape Resting shape when [corners] is null
 * @param corners Segmented resting corners; when set, the row morphs to
 *   [SegmentedRowShapes.Pressed] while pressed and ignores [shape]
 * @param showDivider Whether to show a divider below this item
 * @param modifier Modifier for the item
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConversationItem(
    conversationItem: ConversationUiItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = CustomShapes.ConversationItem,
    corners: SwipeCornerSpec? = null,
    showDivider: Boolean = false,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val rowShape = if (corners != null) {
        pressMorphShape(resting = corners, pressed = SegmentedRowShapes.Pressed, isPressed = isPressed)
    } else {
        shape
    }

    // Scale animation - shared spatial spring from the theme motion tokens
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "scale"
    )

    // Leading tile rounds off while pressed (shape morph spring), so the press reads
    // as a shape change on the row itself, not only a ripple.
    val tileCorner by animateDpAsState(
        targetValue = if (isPressed) ExpressiveShapes.RowTile.Pressed else ExpressiveShapes.RowTile.Resting,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "tileCorner"
    )
    val tileShape = remember(tileCorner) { SquircleShape(tileCorner.coerceAtLeast(0.dp)) }

    // Background color animation - effects spring (no overshoot)
    val baseContainerColor = if (conversationItem.isStreaming) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
    } else if (conversationItem.conversation.isArchived) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val pressedOverlay = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val backgroundColor by animateColorAsState(
        targetValue = if (isPressed) {
            pressedOverlay.compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
        } else {
            baseContainerColor
        },
        animationSpec = ExpressiveMotion.Press.Tint,
        label = "backgroundColor"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(rowShape)
            .background(backgroundColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
                onLongClickLabel = "Chat info",
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(ExpressiveSizes.Tile)
                    .clip(tileShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (conversationItem.conversation.icon != null) {
                    Text(
                        text = conversationItem.conversation.icon,
                        style = MaterialTheme.typography.headlineSmall
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Chat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(ExpressiveSizes.TileIcon)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Content
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Title - M3 titleMedium
                Text(
                    text = conversationItem.conversation.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Archived chats say so in the date ("Archived 8:50 PM"), so they get no chip.
                RowMetaLine(
                    providerName = conversationItem.providerName,
                    modelName = conversationItem.conversation.modelName
                ) {
                    if (conversationItem.conversation.isPinned) RowPinnedIcon()
                    if (conversationItem.isStreaming) {
                        ActiveConversationIndicator()
                    } else {
                        RowDateLabel(text = conversationItem.relativeTime)
                    }
                }

                // Message preview (if available)
                conversationItem.messagePreview?.let { preview ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

        }

        // Divider - M3: outlineVariant for subtle separation
        if (showDivider) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 72.dp, end = 16.dp)
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActiveConversationIndicator() {
    // Horizontal so a streaming row stays the same height as its neighbours.
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LoadingIndicator(
            modifier = Modifier.size(ExpressiveSizes.IndicatorInline),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Active",
            style = MaterialTheme.typography.labelSmall,
            // Resolved against the streaming row fill: primary alone dropped to 4.3:1 on the
            // light VIOLET/CITRUS palettes.
            color = rememberHomeSettingsPalette()[HomeSettingsSlot.RowActiveLabel]
        )
    }
}
