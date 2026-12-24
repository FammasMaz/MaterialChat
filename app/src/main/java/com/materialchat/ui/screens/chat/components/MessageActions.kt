package com.materialchat.ui.screens.chat.components

import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.glass.rememberGlassGlow
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.PressSpring
import com.materialchat.ui.glass.PressShape
import com.materialchat.ui.glass.InlineGlass
import com.materialchat.ui.glass.GlassScope
import com.materialchat.ui.glass.GlassGroup
import com.materialchat.ui.glass.GlassCorners
import com.materialchat.ui.glass.GlassAppearance
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import androidx.compose.material3.Surface
import com.materialchat.ui.components.tapThroughScroll
import com.materialchat.ui.theme.ExpressiveMotion

/** The actions an assistant message can offer, in their display order. */
enum class MessageActionKind { Copy, Quote, Branch, RedoWithModel, Regenerate }

/** Tonal hierarchy inside the group: one container language, two tones. */
enum class MessageActionEmphasis { Standard, Primary }

data class MessageActionSpec(
    val kind: MessageActionKind,
    val emphasis: MessageActionEmphasis
)

/**
 * Pure visibility/ordering rule for the action row: copy, quote, branch, redo-with-model, then the
 * primary regenerate action last so the emphasised control closes the group.
 */
fun messageActionSpecs(
    showCopy: Boolean,
    showBranch: Boolean,
    showRedoWithModel: Boolean,
    showRegenerate: Boolean,
    showQuote: Boolean = false
): List<MessageActionSpec> = buildList {
    if (showCopy) add(MessageActionSpec(MessageActionKind.Copy, MessageActionEmphasis.Standard))
    if (showQuote) add(MessageActionSpec(MessageActionKind.Quote, MessageActionEmphasis.Standard))
    if (showBranch) add(MessageActionSpec(MessageActionKind.Branch, MessageActionEmphasis.Standard))
    if (showRedoWithModel) add(MessageActionSpec(MessageActionKind.RedoWithModel, MessageActionEmphasis.Standard))
    if (showRegenerate) add(MessageActionSpec(MessageActionKind.Regenerate, MessageActionEmphasis.Primary))
}

/** Pre-formatted speed figures shown in the expanded stats pill. */
data class MessageSpeedStats(
    val tps: String? = null,
    val ttft: String? = null,
    val total: String? = null,
    val usual: String? = null
) {
    /** The non-null figures in display order (tok/s, first token, total, usual tok/s). */
    fun segments(): List<String> = listOfNotNull(tps, ttft, total, usual)
}

data class BookmarkActionState(
    val isBookmarked: Boolean,
    val onToggle: () -> Unit,
    val onLongPress: (() -> Unit)? = null
)

/** Visual height of every segment in the connected group. */
internal val MessageActionRowItemSize: Dp = 40.dp

/** Width of an icon-only segment when the group is full, so that it still fits a small phone. */
internal val MessageActionFullGroupWidth: Dp = 36.dp

/** Height of the row and of every segment's touch target (M3 minimum). */
internal val MessageActionRowTouchHeight: Dp = 48.dp

/** Width of an icon-only segment while the stats pill is expanded next to it. */
internal val MessageActionCompactWidth: Dp = 32.dp

/** Gap between connected segments (M3 Expressive connected button group spacing). */
internal val MessageActionGroupSpacing: Dp = 2.dp

/** The same gap between glass segments: each has an edge of its own that needs the room. */
internal val MessageActionGlassSpacing: Dp = 3.dp

/** Corner radii of the connected group: outer edges, inner joins, and the pressed morph. */
internal val MessageActionOuterCorner: Dp = 20.dp
internal val MessageActionInnerCorner: Dp = 8.dp
internal val MessageActionPressedCorner: Dp = 14.dp

/** Kept for call-site compatibility; the group now uses [MessageActionGroupSpacing]. */
internal val MessageActionRowSpacing: Dp = MessageActionGroupSpacing

/** Where a segment sits in the connected group; decides which corners are outer and inner. */
enum class ConnectedSegmentPosition { Only, First, Middle, Last }

/** Position of the [index]-th of [count] segments. */
fun connectedSegmentPosition(index: Int, count: Int): ConnectedSegmentPosition = when {
    count <= 1 -> ConnectedSegmentPosition.Only
    index == 0 -> ConnectedSegmentPosition.First
    index == count - 1 -> ConnectedSegmentPosition.Last
    else -> ConnectedSegmentPosition.Middle
}

/** Start/end corner radii of one segment (start = leading edge in layout direction). */
data class ConnectedSegmentCorners(val start: Dp, val end: Dp)

/**
 * Corner rule of the connected group: the group's outer edges are fully expressive, the joins
 * between segments are tight, and a pressed segment morphs both edges to the pressed radius
 * so it reads as the one control that lifted out of the group.
 */
fun connectedSegmentCorners(
    position: ConnectedSegmentPosition,
    pressed: Boolean,
    outer: Dp = MessageActionOuterCorner,
    inner: Dp = MessageActionInnerCorner,
    pressedCorner: Dp = MessageActionPressedCorner
): ConnectedSegmentCorners {
    if (pressed) return ConnectedSegmentCorners(pressedCorner, pressedCorner)
    return when (position) {
        ConnectedSegmentPosition.Only -> ConnectedSegmentCorners(outer, outer)
        ConnectedSegmentPosition.First -> ConnectedSegmentCorners(outer, inner)
        ConnectedSegmentPosition.Middle -> ConnectedSegmentCorners(inner, inner)
        ConnectedSegmentPosition.Last -> ConnectedSegmentCorners(inner, outer)
    }
}

/**
 * Width rule for icon-only segments: they compress while the stats pill is expanded so the
 * pill can grow in place, and a little when every action is there; the row never wraps to a
 * second line.
 */
fun messageActionSegmentWidth(statsExpanded: Boolean, segmentCount: Int = 0): Dp = when {
    statsExpanded -> MessageActionCompactWidth
    segmentCount > 6 -> MessageActionFullGroupWidth
    else -> MessageActionRowItemSize
}

/**
 * The elapsed-time label duplicates the pill's total figure, so it yields its space to the
 * pill while the pill is expanded.
 */
fun showElapsedLabel(elapsedLabel: String?, statsExpanded: Boolean): Boolean =
    elapsedLabel != null && !statsExpanded

/**
 * The action row under an assistant message as one M3 Expressive connected button group.
 *
 * Every control (copy, quote, branch, redo with model, regenerate, speed stats, bookmark) is a
 * segment of one group: 2dp joins, 20dp outer corners, 8dp inner corners, a shared tone
 * family. Hierarchy is tone only: standard segments on surfaceContainerHigh, the one primary
 * action (regenerate) filled tonal on secondaryContainer inside the same group, toggled states
 * (bookmarked, stats expanded) on primaryContainer. A pressed segment morphs its corners and
 * dips in scale on the spatial shape-morph spring.
 *
 * The row is a single line: while the stats pill is expanded the icon segments compress to
 * [MessageActionCompactWidth] and the pill takes the remaining width (its text ellipsises),
 * never a second line. Every segment keeps a 48dp-tall touch target around its 40dp visual.
 */
@Composable
fun MessageActionRow(
    specs: List<MessageActionSpec>,
    onAction: (MessageActionKind) -> Unit,
    stats: MessageSpeedStats?,
    statsExpanded: Boolean,
    onToggleStats: () -> Unit,
    bookmark: BookmarkActionState?,
    elapsedLabel: String?,
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true
) {
    if (specs.isEmpty() && stats == null && bookmark == null && elapsedLabel == null) return

    val segmentCount = specs.size + (if (stats != null) 1 else 0) + (if (bookmark != null) 1 else 0)
    val palette = rememberChatSurfacePalette()
    val iconWidth by animateDpAsState(
        targetValue = messageActionSegmentWidth(statsExpanded, segmentCount),
        animationSpec = ExpressiveMotion.Spatial.contentSize(),
        label = "messageActionSegmentWidth"
    )
    val statsPadding by animateDpAsState(
        targetValue = if (statsExpanded) 10.dp else 0.dp,
        animationSpec = ExpressiveMotion.Effects.reveal(),
        label = "messageActionStatsPadding"
    )

    // With glass controls on, the segments are pieces of one glass: they melt together where one is pressed.
    InlineGlass(modifier = modifier) { Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(MessageActionRowTouchHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val group = remember { GlassGroup(mergeRadius = 0.dp) }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(
                if (glassScope() != null) MessageActionGlassSpacing else MessageActionGroupSpacing
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var index = 0
            specs.forEach { spec ->
                val primary = spec.emphasis == MessageActionEmphasis.Primary
                ActionSegment(
                    position = connectedSegmentPosition(index++, segmentCount),
                    group = group,
                    tone = if (primary) ActionTone.Primary else ActionTone.Standard,
                    hapticPattern = if (primary) HapticPattern.MORPH_TRANSITION else HapticPattern.CLICK,
                    hapticsEnabled = hapticsEnabled,
                    onClick = { onAction(spec.kind) },
                    modifier = Modifier.width(iconWidth)
                ) {
                    ActionGlyph(icon = spec.kind.icon, contentDescription = spec.kind.label)
                }
            }

            if (stats != null) {
                ActionSegment(
                    position = connectedSegmentPosition(index++, segmentCount),
                    group = group,
                    tone = if (statsExpanded) ActionTone.Selected else ActionTone.Standard,
                    hapticPattern = HapticPattern.CLICK,
                    hapticsEnabled = hapticsEnabled,
                    onClick = onToggleStats,
                    modifier = Modifier.weight(1f, fill = false),
                    fitContent = true,
                    contentPadding = statsPadding
                ) {
                    ActionGlyph(
                        icon = Icons.Outlined.Bolt,
                        contentDescription = if (statsExpanded) "Hide response speed" else "Response speed"
                    )
                    AnimatedVisibility(
                        visible = statsExpanded,
                        // The width moves with the text. Snapping back to an icon squeezed the fading
                        // figures into "…".
                        enter = expandHorizontally(animationSpec = ExpressiveMotion.Spatial.expand<IntSize>()) +
                            fadeIn(animationSpec = ExpressiveMotion.Effects.alpha()),
                        exit = shrinkHorizontally(animationSpec = ExpressiveMotion.Spatial.collapse<IntSize>()) +
                            fadeOut(animationSpec = ExpressiveMotion.Effects.alpha())
                    ) {
                        Text(
                            text = stats.segments().joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 14.sp
                            ),
                            // Two short lines fit the pill; one line cut the last figures off.
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp, end = 2.dp)
                        )
                    }
                }
            }

            if (bookmark != null) {
                ActionSegment(
                    position = connectedSegmentPosition(index++, segmentCount),
                    group = group,
                    tone = if (bookmark.isBookmarked) ActionTone.Selected else ActionTone.Standard,
                    hapticPattern = HapticPattern.MORPH_TRANSITION,
                    hapticsEnabled = hapticsEnabled,
                    onClick = bookmark.onToggle,
                    onLongClick = bookmark.onLongPress,
                    modifier = Modifier.width(iconWidth)
                ) {
                    ActionGlyph(
                        icon = if (bookmark.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (bookmark.isBookmarked) "Remove bookmark" else "Bookmark message"
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showElapsedLabel(elapsedLabel, statsExpanded),
            enter = expandHorizontally(animationSpec = ExpressiveMotion.Spatial.expand<IntSize>()) +
                fadeIn(animationSpec = ExpressiveMotion.Effects.alpha()),
            exit = shrinkHorizontally(animationSpec = ExpressiveMotion.Spatial.collapse<IntSize>()) +
                fadeOut(animationSpec = ExpressiveMotion.Effects.alpha())
        ) {
            Text(
                text = elapsedLabel.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                // Sits on the list background; resolved there (onSurfaceVariant at 0.7 was
                // 3.9:1 on light palettes).
                color = palette.metaLabel,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
    } }
}

private enum class ActionTone { Standard, Primary, Selected }

private val MessageActionKind.icon: ImageVector
    get() = when (this) {
        MessageActionKind.Copy -> Icons.Filled.ContentCopy
        MessageActionKind.Quote -> Icons.AutoMirrored.Outlined.Reply
        MessageActionKind.Branch -> Icons.AutoMirrored.Outlined.CallSplit
        MessageActionKind.RedoWithModel -> Icons.Outlined.SwapHoriz
        MessageActionKind.Regenerate -> Icons.Filled.Refresh
    }

private val MessageActionKind.label: String
    get() = when (this) {
        MessageActionKind.Copy -> "Copy message"
        MessageActionKind.Quote -> "Quote message"
        MessageActionKind.Branch -> "Branch chat"
        MessageActionKind.RedoWithModel -> "Redo with different model"
        MessageActionKind.Regenerate -> "Regenerate response"
    }

@Composable
private fun ActionGlyph(icon: ImageVector, contentDescription: String) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = Modifier.size(20.dp)
    )
}

/** Pressed, a glass segment grows, lights up under the finger and reaches out to its neighbours. */
@Composable
private fun GlassScope.actionGlass(
    corners: GlassCorners,
    tint: Color,
    group: GlassGroup,
    interactionSource: MutableInteractionSource
): Modifier {
    val press = remember { Animatable(0f) }
    PressSpring(interactionSource, press, spring(dampingRatio = 0.6f, stiffness = 500f))
    val scale = PressShape.scale(press.value)
    fun rest(corner: Dp) = corner.coerceAtLeast(0.dp) / scale
    return Modifier
        .glass(
            corners = GlassCorners(rest(corners.topStart), rest(corners.topEnd), rest(corners.bottomEnd), rest(corners.bottomStart)),
            tint = tint,
            group = group,
            scale = scale,
            appearance = GlassAppearance().sizedFor(MessageActionRowItemSize),
            mergeRadius = 10.dp * press.value.coerceIn(0f, 1f),
            glow = rememberGlassGlow(interactionSource) { press.value }
        )
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * One segment of the connected group. The 48dp-tall box is the touch target (its click,
 * long-press and tap-through-scroll handling live here); the 40dp surface inside is the
 * visual, with per-position corners that morph to the pressed radius and a scale dip while
 * pressed, both on the spatial springs. Content colour follows the tone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionSegment(
    position: ConnectedSegmentPosition,
    group: GlassGroup,
    tone: ActionTone,
    hapticPattern: HapticPattern,
    hapticsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    contentPadding: Dp = 0.dp,
    fitContent: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val haptics = rememberHapticFeedback()
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val corners = connectedSegmentCorners(position, pressed)
    val startCorner by animateDpAsState(
        targetValue = corners.start,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "messageActionStartCorner"
    )
    val endCorner by animateDpAsState(
        targetValue = corners.end,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "messageActionEndCorner"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "messageActionScale"
    )
    val containerColor by animateColorAsState(
        targetValue = when (tone) {
            ActionTone.Standard -> scheme.surfaceContainerHigh
            ActionTone.Primary -> scheme.secondaryContainer
            ActionTone.Selected -> scheme.primaryContainer
        },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "messageActionContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = when (tone) {
            ActionTone.Standard -> scheme.onSurfaceVariant
            ActionTone.Primary -> scheme.onSecondaryContainer
            ActionTone.Selected -> scheme.onPrimaryContainer
        },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "messageActionContent"
    )
    val press = {
        haptics.perform(hapticPattern, hapticsEnabled)
        onClick()
    }

    Box(
        modifier = modifier
            .height(MessageActionRowTouchHeight)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = press,
                onLongClick = onLongClick?.let { longPress ->
                    {
                        haptics.perform(HapticPattern.LONG_PRESS, hapticsEnabled)
                        longPress()
                    }
                }
            )
            // Long chats: the list consumes the down while its scroll is in progress, so the
            // clickable above never sees the tap. This path takes over only then.
            .tapThroughScroll(onClick = press),
        contentAlignment = Alignment.Center
    ) {
        val glass = glassScope()
        val visual = Modifier
            .then(if (fitContent) Modifier.widthIn(min = MessageActionRowItemSize) else Modifier.fillMaxWidth())
            .height(MessageActionRowItemSize)
        Surface(
            modifier = if (glass != null) {
                visual.then(glass.actionGlass(GlassCorners(startCorner, endCorner, endCorner, startCorner), containerColor, group, interactionSource))
            } else {
                visual
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .indication(interactionSource, ripple())
            },
            shape = RoundedCornerShape(
                topStart = startCorner,
                bottomStart = startCorner,
                topEnd = endCorner,
                bottomEnd = endCorner
            ),
            color = if (glass != null) Color.Transparent else containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .height(MessageActionRowItemSize)
                    .padding(horizontal = contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = content
            )
        }
    }
}
