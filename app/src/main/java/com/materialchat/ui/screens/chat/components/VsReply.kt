package com.materialchat.ui.screens.chat.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.CanvasArtifact
import com.materialchat.domain.model.ChatVs
import com.materialchat.domain.model.ChatVsOutcome
import com.materialchat.domain.model.ChatVsPhase
import com.materialchat.domain.model.ChatVsResult
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveButtonStyle
import com.materialchat.ui.components.FollowSwitch
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.TallSurface
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

private val SIDES = listOf("A", "B")

/** The message list's own margin. The answers swipe across it, to the edge of the screen. */
private val LIST_MARGIN = 16.dp

/** How far an answer stays away from the edge, so that the other one can peek in. */
private val PAGE_MARGIN = 24.dp

/** What the user can do with a vs in the chat. */
class VsActions(
    /** Answer A (0) or B (1) is better, or neither (null). */
    val onVote: (slot: Int?) -> Unit = {},
    val onShown: (slot: Int) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onClose: () -> Unit = {}
)

/**
 * The place of one reply. While a vs is open its card stands here; the kept answer then takes the
 * place as a normal reply, with a line below that says who was who. Any other reply passes through.
 */
@Composable
internal fun VsReplySlot(
    vs: ChatVs?,
    result: ChatVsResult?,
    actions: VsActions,
    onOpenCanvas: (CanvasArtifact) -> Unit,
    modifier: Modifier = Modifier,
    reply: @Composable (Modifier) -> Unit
) {
    // The card is still on its way out when the vs is gone.
    var card by remember { mutableStateOf(vs) }
    var isVsReply by remember { mutableStateOf(false) }
    if (vs != null && card != vs) card = vs
    if (!isVsReply && (vs != null || result != null)) isVsReply = true
    if (!isVsReply) {
        reply(modifier)
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = vs != null,
            transitionSpec = {
                fadeIn(ExpressiveMotion.Effects.fast()) togetherWith fadeOut(ExpressiveMotion.Effects.fast()) using
                    SizeTransform(clip = false) { _, _ -> ExpressiveMotion.Spatial.contentSize() }
            },
            label = "vsToReply"
        ) { isOpen ->
            val shown = card
            if (isOpen && shown != null) VsCard(shown, actions, onOpenCanvas) else reply(Modifier)
        }
        if (vs == null && result != null) {
            Text(
                text = vsResultText(result),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 8.dp, end = 8.dp, top = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/** Who was who, and what happened to the vote. */
internal fun vsResultText(result: ChatVsResult): String {
    val names = result.models.map { it.substringAfterLast('/') }
    val kept = names[result.keptSlot]
    val other = names[1 - result.keptSlot]
    val sides = "A was ${names[0]}, B was ${names[1]}."
    return when (result.outcome) {
        ChatVsOutcome.WON -> "You picked ${SIDES[result.keptSlot]}. $sides"
        ChatVsOutcome.TIE -> "A tie. $sides The chat goes on with the answer of $kept."
        ChatVsOutcome.NOT_VOTED -> "No vote. $sides The chat went on with ${SIDES[result.keptSlot]}."
        ChatVsOutcome.ONE_FAILED -> "$other did not answer, so there is no vote. This is the answer of $kept."
    }
}

@Composable
private fun VsCard(vs: ChatVs, actions: VsActions, onOpenCanvas: (CanvasArtifact) -> Unit) {
    when (vs.phase) {
        ChatVsPhase.WAITING -> VsWaiting()
        ChatVsPhase.READY -> VsAnswers(vs, actions, onOpenCanvas)
        ChatVsPhase.STOPPED -> VsWithoutAnswers("Stopped before both answers were there.", actions)
        ChatVsPhase.INTERRUPTED -> VsWithoutAnswers("The app was closed before both answers were there.", actions)
        ChatVsPhase.FAILED -> VsWithoutAnswers(
            "Neither model answered. " + (vs.error?.let { ChatErrorCopy.notice(it) } ?: ChatErrorCopy.REQUEST_FAILED),
            actions
        )
    }
}

/** Says nothing about which of the two is further along: that would decide the vote. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VsWaiting() {
    VsPanel {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WaitingSide(SIDES[0], Modifier.weight(1f))
            ContainedLoadingIndicator(modifier = Modifier.size(56.dp))
            WaitingSide(SIDES[1], Modifier.weight(1f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Two models are answering",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(
                text = "Both answers appear together.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun WaitingSide(name: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, ExpressiveShapes.MenuSelection),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

@Composable
private fun VsWithoutAnswers(text: String, actions: VsActions) {
    VsPanel {
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpressiveButton(onClick = actions.onRetry, text = ChatErrorCopy.TRY_AGAIN)
            ExpressiveButton(onClick = actions.onClose, text = "Close", style = ExpressiveButtonStyle.Text)
        }
    }
}

@Composable
private fun VsPanel(content: @Composable () -> Unit) {
    val palette = rememberChatSurfacePalette()
    TallSurface(
        shape = ExpressiveShapes.Card,
        color = palette.assistantBubble.fill,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { content() }
    }
}

@Composable
private fun VsAnswers(vs: ChatVs, actions: VsActions, onOpenCanvas: (CanvasArtifact) -> Unit) {
    val pagerState = rememberPagerState { vs.answers.size }
    val haptics = rememberHapticFeedback()
    val onShown by rememberUpdatedState(actions.onShown)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { onShown(it) }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.distinctUntilChanged().drop(1).collect {
            haptics.perform(HapticPattern.SEGMENT_TICK)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Which answer is better?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            FollowSwitch(
                pagerState = pagerState,
                labels = SIDES,
                descriptions = SIDES.map { "Answer $it" },
                modifier = Modifier.widthIn(max = 144.dp)
            )
        }
        AnswerPager(vs.answers, pagerState, onOpenCanvas)
        VoteButtons(shown = pagerState.targetPage, onVote = { slot ->
            haptics.perform(HapticPattern.CONFIRM)
            actions.onVote(slot)
        })
    }
}

/**
 * The two answers side by side. The pager is as tall as the answer on screen, and changes height
 * with the finger: with the height of the longer one a short answer had a hole below it.
 */
@Composable
private fun AnswerPager(answers: List<String>, pagerState: PagerState, onOpenCanvas: (CanvasArtifact) -> Unit) {
    val palette = rememberChatSurfacePalette()
    val heights = remember(answers) { mutableStateListOf(*Array(answers.size) { 0 }) }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = PAGE_MARGIN),
        pageSpacing = 8.dp,
        beyondViewportPageCount = 1,
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            // Only below: at the sides the other answer reaches to the edge of the screen.
            .drawWithContent {
                val margin = LIST_MARGIN.toPx()
                clipRect(left = -margin, right = size.width + margin) { this@drawWithContent.drawContent() }
            }
            .layout { measurable, constraints ->
                val margin = LIST_MARGIN.roundToPx()
                val width = constraints.maxWidth + 2 * margin
                val pages = measurable.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = 0))
                fun heightOf(page: Int) = heights.getOrNull(page)?.takeIf { it > 0 } ?: pages.height
                val at = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, answers.lastIndex.toFloat())
                val from = at.toInt()
                val height = heightOf(from) + (heightOf((from + 1).coerceAtMost(answers.lastIndex)) - heightOf(from)) * (at - from)
                layout(constraints.maxWidth, height.roundToInt()) { pages.place(-margin, 0) }
            }
    ) { page ->
        TallSurface(
            shape = ExpressiveShapes.Card,
            color = palette.assistantBubble.fill,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { heights[page] = it.height }
        ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                MessageContent(
                    content = answers[page],
                    isStreaming = false,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    isAssistant = true,
                    onOpenCanvas = onOpenCanvas
                )
            }
        }
    }
}

/** The button of the answer on screen is the filled one. */
@Composable
private fun VoteButtons(shown: Int, onVote: (Int?) -> Unit) {
    val button: @Composable (Int, Modifier) -> Unit = { slot, modifier ->
        ExpressiveButton(
            onClick = { onVote(slot) },
            text = "${SIDES[slot]} is better",
            style = if (slot == shown) ExpressiveButtonStyle.Filled else ExpressiveButtonStyle.FilledTonal,
            modifier = modifier
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (LocalDensity.current.fontScale > 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SIDES.indices.forEach { button(it, Modifier.fillMaxWidth()) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SIDES.indices.forEach { button(it, Modifier.weight(1f)) }
            }
        }
        ExpressiveButton(onClick = { onVote(null) }, text = "Tie", style = ExpressiveButtonStyle.Text)
    }
}
