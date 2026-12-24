package com.materialchat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * A connected switch for the pages of a swipeable card. Its filled part follows the finger: it
 * moves with [pagerState], and squares off a little on the way from one page to the next.
 *
 * @param labels One short word per page
 * @param descriptions What a screen reader says instead of the labels
 */
@Composable
fun FollowSwitch(
    pagerState: PagerState,
    labels: List<String>,
    modifier: Modifier = Modifier,
    descriptions: List<String> = labels
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHapticFeedback()
    val fill = MaterialTheme.colorScheme.primary
    val onFill = MaterialTheme.colorScheme.onPrimary
    val onTrack = MaterialTheme.colorScheme.onSurfaceVariant

    fun DrawScope.drawFilledPart(color: Color, blendMode: BlendMode = BlendMode.SrcOver) {
        val width = size.width / labels.size
        val at = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, labels.lastIndex.toFloat())
        val start = if (layoutDirection == LayoutDirection.Ltr) at * width else size.width - (at + 1) * width
        val between = sin(PI.toFloat() * (at - at.toInt()))
        drawRoundRect(
            color = color,
            topLeft = Offset(start, 0f),
            size = Size(width, size.height),
            cornerRadius = CornerRadius(size.height / 2 * (1f - between / 2)),
            blendMode = blendMode
        )
    }

    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, CustomShapes.Pill)
            .padding(4.dp)
            .drawBehind { drawFilledPart(fill) }
            // A layer of its own holds the words only: they change colour exactly where the filled
            // part covers them, so they can be read all the way.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawFilledPart(onFill, BlendMode.SrcAtop)
            }
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { page, label ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 40.dp)
                    .selectable(
                        selected = pagerState.targetPage == page,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab
                    ) {
                        haptics.perform(HapticPattern.SEGMENT_TICK)
                        scope.launch { pagerState.animateScrollToPage(page, animationSpec = ExpressiveMotion.Spatial.default()) }
                    }
                    .semantics { contentDescription = descriptions[page] }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = onTrack,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}
