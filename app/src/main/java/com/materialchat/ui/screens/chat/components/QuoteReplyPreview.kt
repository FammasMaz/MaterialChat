package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.glass.glassSheen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes

/** The quoted message above the message box, after a swipe on it. */
@Composable
fun QuoteReplyPreview(
    quotedText: String,
    quotedRole: String,
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true
) = ComposerNote(
    label = quotedRole,
    text = quotedText,
    closeDescription = "Clear quote",
    visible = visible,
    onDismiss = onDismiss,
    modifier = modifier,
    hapticsEnabled = hapticsEnabled
)

/**
 * What comes along with the next message, above the message box, with a button to drop it.
 *
 * Follows M3 Expressive guidelines:
 * - Contained design with rounded corners and tonal surface
 * - Accent bar on the left using primaryContainer (containment + color)
 * - Spring-based expand/collapse animation with overshoot
 * - 48dp close button touch target
 * - Haptic feedback on dismiss
 *
 * @param label The small line on top
 * @param text What comes along, cut after two lines
 * @param closeDescription What the button says to a screen reader
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComposerNote(
    label: String,
    text: String,
    closeDescription: String,
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true
) {
    val haptics = rememberHapticFeedback()

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(
            animationSpec = ExpressiveMotion.Spatial.default()
        ) + fadeIn(
            animationSpec = ExpressiveMotion.Effects.alpha()
        ),
        exit = shrinkVertically(
            animationSpec = ExpressiveMotion.Spatial.collapse()
        ) + fadeOut(
            animationSpec = ExpressiveMotion.Effects.alpha()
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .glassSheen(ExpressiveShapes.DisclosurePanel),
            shape = ExpressiveShapes.DisclosurePanel,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // Intrinsic height so the accent bar spans the quoted text (same idiom as the
                // bubble's quote block); a fixed 48dp bar sat 16dp short of the 64dp text
                // column at scale 1.0 and 30dp short at 1.3.
                modifier = Modifier
                    .padding(end = 4.dp)
                    .height(IntrinsicSize.Min)
            ) {
                // M3 Expressive: Accent bar for containment and visual hierarchy
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .padding(vertical = 8.dp)
                        .clip(CustomShapes.Pill)
                        .background(MaterialTheme.colorScheme.primary)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Close button — 48dp touch target per M3 spec, M3E round→square press morph
                // (IconButtonDefaults.shapes, spatial spring).
                androidx.compose.material3.IconButton(
                    onClick = {
                        haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                        onDismiss()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = closeDescription,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
