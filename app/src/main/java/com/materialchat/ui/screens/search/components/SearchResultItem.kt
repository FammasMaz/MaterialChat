package com.materialchat.ui.screens.search.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.MatchType
import com.materialchat.ui.screens.conversations.components.SegmentedRowShapes
import com.materialchat.ui.screens.conversations.components.SwipeCornerSpec
import com.materialchat.ui.screens.conversations.components.pressMorphShape
import com.materialchat.ui.screens.search.MessageSnippet
import com.materialchat.ui.screens.search.SearchResultUiItem
import com.materialchat.ui.components.HomeSettingsSlot
import com.materialchat.ui.components.rememberHomeSettingsPalette
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.theme.MaterialChatMotion
import com.materialchat.ui.theme.SquircleShape

/**
 * A single search result item displaying a conversation with matching messages.
 *
 * Follows a title-first approach where the conversation is the primary result,
 * with matching messages shown branched underneath.
 *
 * @param item The search result to display
 * @param corners Resting corners for the row's place in the stack
 * @param onClick Callback when the item is clicked
 * @param modifier Modifier for the item
 */
@Composable
fun SearchResultItem(
    item: SearchResultUiItem,
    corners: SwipeCornerSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val palette = rememberHomeSettingsPalette()

    // Press morph on the shared Press tokens, like every home row.
    val scale by animateFloatAsState(
        targetValue = if (isPressed) MaterialChatMotion.Scales.Pressed else MaterialChatMotion.Scales.Normal,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "scale"
    )

    val backgroundColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = ExpressiveMotion.Press.Tint,
        label = "backgroundColor"
    )
    val rowShape = pressMorphShape(resting = corners, pressed = SegmentedRowShapes.Pressed, isPressed = isPressed)
    val tileCorner by animateDpAsState(
        targetValue = if (isPressed) ExpressiveShapes.RowTile.Pressed else ExpressiveShapes.RowTile.Resting,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "tileCorner"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(rowShape)
            .background(backgroundColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple()
            ) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Main conversation row
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Leading tile: the same 48dp primaryContainer squircle as the home rows
            // (ConversationItem), so a search hit reads as the row it opens. The emoji used to
            // sit in a bare 40dp box where headlineMedium clipped at font scale 1.3.
            Box(
                modifier = Modifier
                    .size(ExpressiveSizes.Tile)
                    .clip(SquircleShape(tileCorner.coerceAtLeast(0.dp)))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (item.icon != null) {
                    Text(
                        text = item.icon,
                        style = MaterialTheme.typography.headlineSmall
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Chat,
                        contentDescription = null,
                        tint = palette[HomeSettingsSlot.RowTileIcon],
                        modifier = Modifier.size(ExpressiveSizes.TileIcon)
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                // Title
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Match type badge and model
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Match type badge
                    Text(
                        text = when (item.matchType) {
                            MatchType.TITLE -> "Title"
                            MatchType.CONTENT -> "Content"
                            MatchType.BOTH -> "Title & content"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        // Resolved against the half-alpha container over the row fill
                        // (HomeSettingsSlot.SearchMatch*), not the raw accent role.
                        color = when (item.matchType) {
                            MatchType.TITLE -> palette[HomeSettingsSlot.SearchMatchTitle]
                            MatchType.CONTENT -> palette[HomeSettingsSlot.SearchMatchContent]
                            MatchType.BOTH -> palette[HomeSettingsSlot.SearchMatchBoth]
                        },
                        modifier = Modifier
                            .clip(CustomShapes.Pill)
                            .background(
                                when (item.matchType) {
                                    MatchType.TITLE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    MatchType.CONTENT -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                    MatchType.BOTH -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )

                    // Model name
                    Text(
                        text = item.modelName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Timestamp
            Text(
                text = item.timestamp,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Matching messages (branched from title)
        AnimatedVisibility(
            visible = item.matchingMessages.isNotEmpty(),
            enter = expandVertically(animationSpec = ExpressiveMotion.Disclosure.Expand) +
                fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn),
            exit = shrinkVertically(animationSpec = ExpressiveMotion.Disclosure.Shrink) +
                fadeOut(animationSpec = ExpressiveMotion.Disclosure.FadeOut)
        ) {
            val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
            val highlightContentColor = palette[HomeSettingsSlot.SearchHighlight]
            Column(
                modifier = Modifier
                    // Tile width + the 16dp gap, so snippets align under the title column.
                    .padding(start = ExpressiveSizes.Tile + 16.dp, top = 8.dp)
            ) {
                item.matchingMessages.take(3).forEach { snippet ->
                    MessageSnippetItem(
                        snippet = snippet,
                        highlightColor = highlightColor,
                        highlightContentColor = highlightContentColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

/**
 * A single message snippet within a search result.
 */
@Composable
private fun MessageSnippetItem(
    snippet: MessageSnippet,
    highlightColor: Color,
    highlightContentColor: Color,
    modifier: Modifier = Modifier
) {
    val highlightedText = remember(snippet.snippet, snippet.searchQuery, highlightColor, highlightContentColor) {
        highlightMatch(snippet.snippet, snippet.searchQuery, highlightColor, highlightContentColor)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CustomShapes.InlineCode)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Role icon
        Icon(
            imageVector = if (snippet.role.lowercase() == "user") {
                Icons.Outlined.Person
            } else {
                Icons.Outlined.SmartToy
            },
            contentDescription = snippet.role,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // Snippet text with highlighting
        Text(
            text = highlightedText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Creates an AnnotatedString with the query match highlighted using theme-aware colors.
 */
internal fun highlightMatch(
    text: String,
    query: String,
    highlightColor: Color,
    highlightContentColor: Color
): AnnotatedString {
    return buildAnnotatedString {
        var currentIndex = 0

        while (currentIndex < text.length) {
            // Not on a lowercased copy: lowercasing can change the length ("\u0130"), and the positions with it.
            val matchIndex = text.indexOf(query, currentIndex, ignoreCase = true)
            if (matchIndex == -1) {
                // No more matches, append the rest
                append(text.substring(currentIndex))
                break
            }

            // Append text before the match
            if (matchIndex > currentIndex) {
                append(text.substring(currentIndex, matchIndex))
            }

            // Append the match with highlighting
            // The span's own content colour: the surrounding onSurfaceVariant text is resolved
            // against the row, not against the tertiaryContainer wash behind the match.
            withStyle(
                SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = highlightContentColor,
                    background = highlightColor
                )
            ) {
                append(text.substring(matchIndex, matchIndex + query.length))
            }

            currentIndex = matchIndex + query.length
        }
    }
}
