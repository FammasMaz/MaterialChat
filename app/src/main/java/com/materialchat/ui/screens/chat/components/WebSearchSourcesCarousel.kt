package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.glass.glassSheen
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.materialchat.ui.components.tapThroughScroll
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.components.HapticPattern
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.materialchat.domain.model.WebSearchMetadata
import com.materialchat.ui.theme.CustomShapes

/**
 * Collapsible Material 3 carousel of source cards for assistant messages that used web search.
 *
 * The header starts collapsed so citations stay out of the way while still making it clear that
 * the answer is grounded. Expanding reveals an M3 carousel whose items resize/mask as they scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebSearchSourcesCarousel(
    metadata: WebSearchMetadata,
    modifier: Modifier = Modifier,
    messageId: String? = null,
    tapRouter: BubbleTapRouter = remember { BubbleTapRouter() },
    hapticsEnabled: Boolean = true
) {
    if (metadata.results.isEmpty()) return

    val context = LocalContext.current
    var expanded by rememberSaveable(
        messageId,
        metadata.query,
        metadata.provider,
        metadata.results.size
    ) { mutableStateOf(false) }
    val haptics = rememberHapticFeedback()
    val toggle = {
        haptics.perform(HapticPattern.CLICK, hapticsEnabled)
        expanded = !expanded
    }
    // Same three tap paths as the thinking header and the memory chips (see BubbleTapRouter):
    // a plain clickable misses the tap while a long chat is still settling after a scroll.
    val deliver = tapRouter.delivering(toggle)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = com.materialchat.ui.theme.ExpressiveMotion.Spatial.default(),
        label = "webSearchSourcesChevron"
    )
    // Shared disclosure-panel contour (20dp squircle), the same as the memory panel above it.
    val containerShape = com.materialchat.ui.theme.ExpressiveShapes.DisclosurePanel
    val palette = rememberChatSurfacePalette()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .showWhenOpened(expanded)
            .animateContentSize(
                animationSpec = com.materialchat.ui.theme.ExpressiveMotion.Spatial.contentSize()
            )
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .glassSheen(containerShape)
                .clip(containerShape)
                .clickable(role = Role.Button, onClick = deliver)
                .tapThroughScroll(onClick = deliver)
                .bubbleTapTarget(tapRouter, "web-sources", toggle),
            shape = containerShape,
            color = if (expanded) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            // Content resolved against the painted fill (ChatSurfacePalette): the expanded
            // header is a translucent wash over the bubble, not the plain secondaryContainer.
            contentColor = if (expanded) {
                palette.sourcesHeaderExpanded.content
            } else {
                palette.sourcesHeaderCollapsed.content
            }
        ) {
            val mutedColor = if (expanded) palette.sourcesHeaderMutedExpanded else palette.sourcesHeaderMutedCollapsed
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CustomShapes.Pill,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(7.dp)
                            .size(18.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Sources (${metadata.results.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        metadata.searchDurationMs?.let { ms ->
                            Text(
                                text = "· ${formatSearchDuration(ms)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mutedColor,
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = if (expanded) "Swipe source cards" else "Tap to inspect web results",
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Hide web search sources" else "Show web search sources",
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            // Shared disclosure physics (ExpressiveMotion.Disclosure).
            enter = fadeIn(animationSpec = com.materialchat.ui.theme.ExpressiveMotion.Disclosure.FadeIn) +
                expandVertically(animationSpec = com.materialchat.ui.theme.ExpressiveMotion.Disclosure.Expand),
            exit = fadeOut(animationSpec = com.materialchat.ui.theme.ExpressiveMotion.Disclosure.FadeOut) +
                shrinkVertically(animationSpec = com.materialchat.ui.theme.ExpressiveMotion.Disclosure.Shrink)
        ) {
            Column {
                Spacer(modifier = Modifier.height(8.dp))
                val carouselState = rememberCarouselState { metadata.results.size }
                HorizontalMultiBrowseCarousel(
                    state = carouselState,
                    preferredItemWidth = 220.dp,
                    itemSpacing = 8.dp,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) { itemIndex ->
                    val result = metadata.results[itemIndex]
                    // Per-position shapes: the first and last cards keep the large outer
                    // radius on their outer edge, the joins between neighbours tighten.
                    val cardShape = positionCorners(
                        index = itemIndex,
                        count = metadata.results.size,
                        outer = 24.dp,
                        inner = 12.dp
                    ).toShape()
                    WebSearchSourceCard(
                        index = result.index,
                        title = result.title,
                        domain = result.domain ?: result.url,
                        pageUrl = result.url,
                        imageUrl = result.imageUrl,
                        faviconUrl = result.faviconUrl,
                        position = itemIndex,
                        count = metadata.results.size,
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(result.url))
                            // A phone without a browser must not close the app.
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.maskClip(cardShape)
                    )
                }
            }
        }
    }
}

/**
 * Individual source card within the carousel.
 */
@Composable
private fun WebSearchSourceCard(
    index: Int,
    title: String,
    domain: String,
    pageUrl: String,
    imageUrl: String?,
    faviconUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    position: Int = 0,
    count: Int = 1
) {
    var resolvedImageUrl by remember(pageUrl, imageUrl, faviconUrl) {
        mutableStateOf(imageUrl ?: faviconUrl)
    }
    // Press morph: corners tighten and the card compresses on the spatial springs.
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cardShape = rememberPositionMorphShape(
        index = position,
        count = count,
        isPressed = isPressed,
        outer = 24.dp,
        inner = 12.dp,
        pressed = 14.dp
    )

    LaunchedEffect(pageUrl, imageUrl) {
        if (imageUrl.isNullOrBlank()) {
            resolvedImageUrl = WebPreviewImageResolver.resolve(pageUrl) ?: faviconUrl
        } else {
            resolvedImageUrl = imageUrl
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            // The carousel owns the height (140dp). A fixed 132dp here clipped the second
            // title line even at font scale 1.0 (66 image + 10 + 20 badge row + 6 + 32 title
            // + 10 = 144dp); the card now fills the carousel and the image absorbs the rest.
            .fillMaxHeight()
            .expressivePressScale(isPressed)
            .glassSheen(cardShape, interactionSource)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column {
            if (resolvedImageUrl != null) {
                AsyncImage(
                    model = resolvedImageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // No inner clip: the card Surface already clips to its position-morph shape
                    // (24dp outer / 12dp inner / 14dp pressed), so a fixed 20dp top clip here
                    // would leave a wedge of card fill at the corners whenever the card corner
                    // is not 20dp. The image takes the card's corners.
                    // Weighted, not fixed: the text column below is measured first at the
                    // current font scale and the image takes whatever height is left, so the
                    // title never clips (62dp at scale 1.0, ~52dp at 1.3).
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "$index",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }

                    Text(
                        text = domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (resolvedImageUrl != null) 2 else 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatSearchDuration(ms: Long): String {
    val seconds = ms / 1000.0
    return if (seconds < 1.0) {
        "${ms}ms"
    } else {
        String.format("%.1fs", seconds)
    }
}
