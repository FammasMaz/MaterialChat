package com.materialchat.ui.screens.chat.components

import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.LayoutCoordinates
import com.materialchat.ui.glass.glassSheen
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import com.materialchat.ui.components.AppDropdownMenu
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveButtonStyle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.materialchat.ui.components.LocalMarkdownOnPage
import com.materialchat.ui.components.TallSurface
import com.materialchat.ui.components.tapThroughScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.rememberUpdatedState
import com.materialchat.ui.theme.LocalGestureHapticsEnabled
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.MemoryMessageMetadata
import com.materialchat.domain.model.MemoryReference
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.util.normalizeStreamingTextBoundary
import com.materialchat.ui.screens.chat.MessageUiItem
import com.materialchat.ui.screens.chat.MessageGroupPosition
import com.materialchat.ui.screens.chat.SiblingInfo
import com.materialchat.ui.components.ExpressiveFilledIconButton
import com.materialchat.ui.components.ImageViewerDialog
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.theme.LocalChatBubbleStyle
import com.materialchat.ui.theme.LocalPlainReplies
import androidx.compose.runtime.CompositionLocalProvider
import com.materialchat.ui.theme.MaterialChatMotion
import com.materialchat.ui.theme.MessageBubbleShapes
import com.materialchat.util.GeneratedImageActions
import kotlinx.coroutines.launch

/** Shared lenient JSON instance — avoids rebuilding a parser per message. */
private val LenientJson = kotlinx.serialization.json.Json {
    ignoreUnknownKeys = true
}

/**
 * A chat message bubble component following Material 3 Expressive design.
 *
 * Features:
 * - Different styles for user, assistant, and system messages
 * - Directional corner styling (user: square top-right, assistant: square top-left)
 * - Animated content size for streaming messages
 * - Copy, regenerate, and branch action buttons
 * - Streaming indicator for in-progress responses
 *
 * @param messageItem The message UI item containing message data and display flags
 * @param onCopy Callback when copy button is clicked
 * @param onRegenerate Optional callback when regenerate button is clicked (only for last assistant message)
 * @param onBranch Optional callback when branch button is clicked
 * @param onRedoWithModel Optional callback when redo with model button is clicked
 * @param onBookmarkToggle Optional callback when bookmark button is clicked (quick toggle)
 * @param onBookmarkLongPress Optional callback when bookmark button is long-pressed (open detail sheet)
 * @param isBookmarked Whether this message is currently bookmarked
 * @param onNavigatePrevious Optional callback to navigate to previous sibling
 * @param onNavigateNext Optional callback to navigate to next sibling
 * @param modifier Modifier for the bubble container
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MessageBubble(
    messageItem: MessageUiItem,
    onCopy: () -> Unit,
    onRegenerate: (() -> Unit)? = null,
    onBranch: (() -> Unit)? = null,
    onRedoWithModel: (() -> Unit)? = null,
    onBookmarkToggle: (() -> Unit)? = null,
    onBookmarkLongPress: (() -> Unit)? = null,
    isBookmarked: Boolean = false,
    onNavigatePrevious: (() -> Unit)? = null,
    onNavigateNext: (() -> Unit)? = null,
    alwaysShowThinking: Boolean = false,
    onRetry: (() -> Unit)? = null,
    errorNotice: String? = null,
    onEdit: (() -> Unit)? = null,
    isEditing: Boolean = false,
    editingText: String = "",
    onEditingTextChange: ((String) -> Unit)? = null,
    onSubmitEdit: (() -> Unit)? = null,
    onCancelEdit: (() -> Unit)? = null,
    onOpenCanvas: ((com.materialchat.domain.model.CanvasArtifact) -> Unit)? = null,
    onQuoteMessage: (() -> Unit)? = null,
    onSectionToggled: () -> Unit = {},
    hapticsEnabled: Boolean = true,
    animateArrival: Boolean = false,
    modifier: Modifier = Modifier
) {
    val message = messageItem.message
    val isUser = message.role == MessageRole.USER
    val isAssistant = message.role == MessageRole.ASSISTANT
    val isSystem = message.role == MessageRole.SYSTEM
    val isImageGenerationMessage = isAssistant && isImageGenerationModel(message.modelName)
    val normalizedText = remember(message.content, message.thinkingContent) {
        normalizeStreamingTextBoundary(message.content, message.thinkingContent)
    }
    val displayContent = normalizedText.content
    val displayThinkingContent = normalizedText.thinkingContent

    // True once this reply was on screen while it was still being written.
    var finishedHere by rememberSaveable(message.id) { mutableStateOf(message.isStreaming) }
    if (message.isStreaming && !finishedHere) finishedHere = true
    // The text on screen is still catching up with the reply, for a moment longer than the stream.
    var revealing by remember(message.id) { mutableStateOf(false) }

    // Context menu state for user messages (long-press floating bar)
    var showUserContextMenu by remember { mutableStateOf(false) }

    val haptics = rememberHapticFeedback()
    val swipeHaptics by rememberUpdatedState(hapticsEnabled && LocalGestureHapticsEnabled.current)
    val palette = rememberChatSurfacePalette()
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    // Swipe-to-quote state (spring physics for gesture)
    val swipeOffset = remember { Animatable(0f) }
    val swipeThreshold = remember(density) { with(density) { 72.dp.toPx() } }
    val maxSwipe = remember(density) { with(density) { 96.dp.toPx() } }
    // Keep the quote gesture on a narrow edge strip so horizontal children
    // (notably Markdown tables/code blocks) can reliably claim side-to-side drags.
    val swipeActivationEdge = remember(density) { with(density) { 12.dp.toPx() } }
    var hasTriggeredSwipeHaptic by remember { mutableStateOf(false) }
    var swipeGestureWidthPx by remember { mutableIntStateOf(0) }

    // Double-tap bookmark burst state
    var bookmarkBurstTrigger by remember { mutableIntStateOf(0) }

    // Bubble-level last-resort tap delivery for the memory chips and the thinking header
    // (see BubbleTapRouter): on long chats on real devices those controls have missed taps
    // the bubble itself received.
    val currentOnSectionToggled by rememberUpdatedState(onSectionToggled)
    val tapRouter = remember { BubbleTapRouter { currentOnSectionToggled() } }
    val onDoubleTap: () -> Unit = {
        onBookmarkToggle?.invoke()
        // The burst celebrates saving; it also played when the bookmark was removed.
        if (!isBookmarked) bookmarkBurstTrigger++
    }
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)

    // Expressive arrival for a message that was just created (never for an item scrolled into
    // view — see MessageArrivalTracker). What was typed lifts out of the message box, a reply
    // starts as a drop around its moving shape and opens into the bubble, and anything else
    // scales from 0.96 and fades in. When a stream completes the container settles once.
    val origin = LocalMessageOrigin.current
    val sentFrom = remember { if (animateArrival && isUser) origin?.take() else null }
    val asDrop = remember { animateArrival && isAssistant && message.isStreaming }
    val arrival = remember { Animatable(if (animateArrival) 0f else 1f) }
    val dropScale = remember { Animatable(if (asDrop) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (asDrop) {
            // After the message it answers.
            delay(REPLY_DROP_DELAY_MS)
            launch { dropScale.animateTo(1f, ExpressiveMotion.Spatial.fast()) }
            delay(REPLY_OPEN_DELAY_MS)
        }
        if (animateArrival) {
            arrival.animateTo(1f, if (asDrop) ExpressiveMotion.Spatial.container() else ExpressiveMotion.Spatial.default())
        }
    }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val layoutDirection = LocalLayoutDirection.current
    val settleScale = remember { Animatable(1f) }
    var wasStreaming by remember { mutableStateOf(message.isStreaming) }
    LaunchedEffect(message.isStreaming) {
        if (wasStreaming && !message.isStreaming) {
            settleScale.snapTo(STREAM_END_SETTLE_SCALE)
            settleScale.animateTo(1f, ExpressiveMotion.Spatial.default())
        }
        wasStreaming = message.isStreaming
    }

    val bubbleStyle = getBubbleStyle(
        isUser = isUser,
        isAssistant = isAssistant,
        isSystem = isSystem,
        groupPosition = messageItem.groupPosition,
        isErrored = messageItem.isErrored
    )

    val webSearchMeta = remember(message.webSearchMetadata, isAssistant, message.isStreaming) {
        if (!isAssistant || message.isStreaming) {
            null
        } else {
            message.webSearchMetadata?.let { json ->
                try {
                    LenientJson.decodeFromString<com.materialchat.domain.model.WebSearchMetadata>(json)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    val memoryMeta = remember(message.memoryMetadata, isAssistant, message.isStreaming) {
        if (!isAssistant || message.isStreaming) {
            null
        } else {
            message.memoryMetadata?.let { json ->
                try {
                    LenientJson.decodeFromString<MemoryMessageMetadata>(json)
                } catch (_: Exception) {
                    null
                }
            }?.takeIf { it.hasAny }
        }
    }

    val alignment = when {
        isUser -> Alignment.CenterEnd
        isAssistant -> Alignment.CenterStart
        else -> Alignment.Center
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        // Swipe-to-quote reply icon (appears behind the bubble during swipe).
        // Isolated into its own composable so the per-frame swipeOffset reads do
        // not force the whole MessageBubble tree to recompose during the drag.
        if (onQuoteMessage != null) {
            SwipeReplyIcon(
                swipeOffset = swipeOffset,
                swipeThreshold = swipeThreshold,
                isUser = isUser
            )
        }

        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier
                .onSizeChanged { swipeGestureWidthPx = it.width }
                .graphicsLayer {
                    translationX = if (isUser) -swipeOffset.value else swipeOffset.value
                }
                .then(
                    if (onQuoteMessage != null) {
                        Modifier.pointerInput(isUser, swipeGestureWidthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startedNearQuoteEdge = if (isUser) {
                                    swipeGestureWidthPx > 0 &&
                                        down.position.x >= swipeGestureWidthPx - swipeActivationEdge
                                } else {
                                    down.position.x <= swipeActivationEdge
                                }
                                if (!startedNearQuoteEdge) {
                                    return@awaitEachGesture
                                }
                                var overSlop = 0f
                                var gestureClaimed = false
                                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                                    val movingTowardQuote = if (isUser) over < 0f else over > 0f
                                    if (movingTowardQuote && !change.isConsumed) {
                                        change.consume()
                                        overSlop = over
                                        gestureClaimed = true
                                    }
                                }
                                if (drag != null && gestureClaimed) {
                                    val initDir = if (isUser) -overSlop else overSlop
                                    coroutineScope.launch {
                                        swipeOffset.snapTo(initDir.coerceIn(0f, maxSwipe))
                                    }
                                    val completed = horizontalDrag(drag.id) { change ->
                                        if (!change.isConsumed) {
                                            val dragAmount = change.positionChange().x
                                            change.consume()
                                            val direction = if (isUser) -dragAmount else dragAmount
                                            val newOffset = (swipeOffset.value + direction)
                                                .coerceIn(0f, maxSwipe)
                                            coroutineScope.launch { swipeOffset.snapTo(newOffset) }

                                            if (newOffset >= swipeThreshold && !hasTriggeredSwipeHaptic) {
                                                hasTriggeredSwipeHaptic = true
                                                haptics.perform(HapticPattern.SWIPE_THRESHOLD, swipeHaptics)
                                            } else if (newOffset < swipeThreshold) {
                                                hasTriggeredSwipeHaptic = false
                                            }
                                        }
                                    }
                                    if (completed && swipeOffset.value >= swipeThreshold) {
                                        onQuoteMessage()
                                    }
                                }
                                hasTriggeredSwipeHaptic = false
                                coroutineScope.launch {
                                    swipeOffset.animateTo(
                                        0f,
                                        animationSpec = ExpressiveMotion.Spatial.default()
                                    )
                                }
                            }
                        }
                    } else Modifier
                )
        ) {
            Box {
                // Not a Surface: its touch clip fails far down a tall bubble, which froze tables
                // and buttons at the end of long replies (see drawClip).
                TallSurface(
                    shape = bubbleStyle.shape,
                    color = bubbleStyle.backgroundColor,
                    modifier = Modifier
                        .onPlaced { place[0] = it }
                        // Arrival / stream-end settle layer. Kept on the Surface (not the outer
                        // Box) so the bookmark burst still overflows on API 26, where a
                        // graphicsLayer clips outside-bounds drawing.
                        .graphicsLayer {
                            val left = 1f - arrival.value
                            val here = if (sentFrom != null && left != 0f) place[0]?.bottomStartInWindow() else null
                            if (sentFrom != null && here != null) {
                                // From where the box was to where the list has the bubble by now.
                                translationX = (sentFrom.x - here.x) * left
                                translationY = (sentFrom.y - here.y) * left
                            }
                            val inPlace = animateArrival && sentFrom == null && !asDrop
                            val scale = settleScale.value * dropScale.value *
                                if (inPlace) 1f - (1f - MESSAGE_ARRIVAL_SCALE) * left else 1f
                            scaleX = scale
                            scaleY = scale
                            alpha = if (inPlace) arrival.value.coerceIn(0f, 1f) else 1f
                            transformOrigin = if (isUser) TransformOrigin(1f, 1f) else TransformOrigin(0f, 1f)
                            if (asDrop && arrival.value < 1f) {
                                val drop = ReplyDropShape(arrival.value)
                                shape = drop
                                clip = true
                                transformOrigin = TransformOrigin(drop.middle(size, layoutDirection, this) / size.width, 0.5f)
                            }
                        }
                        .widthIn(min = 40.dp, max = bubbleStyle.maxWidth)
                        // Keep a little air around the bubble so tonal edges never kiss the list clip.
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                    contentModifier = Modifier
                        // Last-resort tap delivery for the memory chips and the thinking header,
                        // on the bubble's own node: when the bubble ripples this node provably
                        // received the gesture while the chip's node did not (see
                        // BubbleTapRouter). Must sit before the combinedClickable below.
                        .bubbleTapRouting(tapRouter)
                        .then(
                            if (isUser && !isEditing && !message.isStreaming && displayContent.isNotEmpty()) {
                                Modifier
                                    // A tap does nothing here, but TalkBack announces one and
                                    // needs a way in: it opens the menu.
                                    .semantics {
                                        onClick(label = "Message actions") { showUserContextMenu = true; true }
                                    }
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClickLabel = "Message actions",
                                        onLongClick = { haptics.perform(HapticPattern.CLICK, hapticsEnabled); showUserContextMenu = true }
                                    )
                            } else if (isAssistant && !message.isStreaming && displayContent.isNotEmpty() && onBookmarkToggle != null) {
                                // Double-tap to bookmark (hero moment). Not a clickable: a single
                                // tap does nothing, so it must not ripple or be read out as an action.
                                Modifier.pointerInput(Unit) {
                                    detectTapGestures(onDoubleTap = { currentOnDoubleTap() })
                                }
                            } else Modifier
                        )
                ) {
                Column(modifier = Modifier.padding(bottom = bubbleStyle.verticalPadding)) {
                // Only the text grows inside the size animation, which cuts off what does not fit
                // yet. The mark below it rides on the moving edge and is always whole.
                Column(
                    modifier = Modifier
                        .animateContentSize(
                            // Streaming responses retarget this animation many times per second.
                            // Use a critically-damped spring and top alignment so the bubble can
                            // keep morphing without vertically bobbing around its center.
                            // Shared slow-effects token: critically damped (never bobs) and stiff
                            // enough that the bubble tracks word-by-word growth without lag.
                            animationSpec = ExpressiveMotion.Effects.slow(),
                            alignment = if (isUser) Alignment.TopEnd else Alignment.TopStart
                        )
                        .padding(
                            start = bubbleStyle.horizontalPadding,
                            end = bubbleStyle.horizontalPadding,
                            top = bubbleStyle.verticalPadding
                        )
                ) {
                    // Thinking content (collapsible for assistant messages)
                    if (isAssistant && !displayThinkingContent.isNullOrEmpty()) {
                        ThinkingSection(
                            thinkingContent = displayThinkingContent,
                            tapRouter = tapRouter,
                            textColor = bubbleStyle.textColor,
                            isStreaming = message.isStreaming,
                            hasContent = displayContent.isNotEmpty(),
                            thinkingDurationMs = message.thinkingDurationMs,
                            alwaysShowThinking = alwaysShowThinking,
                            hapticsEnabled = hapticsEnabled
                        )
                        if (displayContent.isNotEmpty() || message.hasAttachments) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    // Image attachments (displayed before text content)
                    if (message.hasAttachments) {
                        AttachmentImagesGrid(
                            attachments = message.attachments,
                            isGeneratedImage = isImageGenerationMessage
                        )
                        if (displayContent.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    // Message content or inline editing / error state
                    if (isUser && isEditing) {
                        EditingContent(
                            editingText = editingText,
                            onEditingTextChange = onEditingTextChange ?: {},
                            onSubmitEdit = onSubmitEdit ?: {},
                            onCancelEdit = onCancelEdit ?: {}
                        )
                    } else if (isAssistant && !message.isStreaming && displayContent.isEmpty() && messageItem.isErrored) {
                        ErrorStateContent(notice = errorNotice ?: ChatErrorCopy.REQUEST_FAILED)
                    } else if (message.isStreaming && displayContent.isEmpty() &&
                        displayThinkingContent.isNullOrEmpty() && isImageGenerationMessage
                    ) {
                        ImageGenerationLoadingCard(modelName = message.modelName)
                    } else if (message.isStreaming && displayContent.isEmpty() && !displayThinkingContent.isNullOrEmpty()) {
                        // Thinking active, no main content yet — ThinkingSection handles indicator
                    } else {
                        // Waiting for the first token shows the "working on your answer" surface
                        // (ChatWorkingIndicator); the first token swaps it for the content on the
                        // same spatial spring the bubble arrives on. No size transform: the
                        // Surface's critically-damped animateContentSize owns the resize.
                        val working = message.isStreaming && displayContent.isEmpty()
                        AnimatedContent(
                            targetState = working,
                            transitionSpec = {
                                (fadeIn(ExpressiveMotion.Effects.reveal()) +
                                    scaleIn(
                                        initialScale = MESSAGE_ARRIVAL_SCALE,
                                        animationSpec = ExpressiveMotion.Spatial.default(),
                                        transformOrigin = TransformOrigin(0f, 1f)
                                    )) togetherWith fadeOut(ExpressiveMotion.Effects.reveal()) using null
                            },
                            contentAlignment = if (isUser) Alignment.TopEnd else Alignment.TopStart,
                            label = "bubbleWorkingSwap"
                        ) { isWorking ->
                            if (isWorking) {
                                ChatWorkingIndicator(textColor = bubbleStyle.textColor)
                            } else {
                                MessageContent(
                                    content = displayContent,
                                    isStreaming = message.isStreaming,
                                    textColor = bubbleStyle.textColor,
                                    isAssistant = isAssistant,
                                    onOpenCanvas = onOpenCanvas,
                                    hapticsEnabled = hapticsEnabled,
                                    onRevealingChange = { revealing = it }
                                )
                            }
                        }
                    }

                    // Whatever follows the reply waits for its last word.
                    if (memoryMeta != null && !revealing) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MemoryDisclosure(
                            metadata = memoryMeta,
                            tapRouter = tapRouter,
                            hapticsEnabled = hapticsEnabled
                        )
                    }

                    if (webSearchMeta != null && webSearchMeta.results.isNotEmpty() && !revealing) {
                        WebSearchSourcesCarousel(
                            metadata = webSearchMeta,
                            messageId = message.id,
                            tapRouter = tapRouter,
                            hapticsEnabled = hapticsEnabled
                        )
                    }

                }
                if (isAssistant && finishedHere) {
                    AnimatedVisibility(
                        visible = displayContent.isNotEmpty() && (message.isStreaming || revealing),
                        enter = fadeIn(ExpressiveMotion.Effects.reveal()) +
                            expandVertically(ExpressiveMotion.Effects.slow(), Alignment.Top, clip = false),
                        exit = fadeOut(ExpressiveMotion.Effects.fast()) +
                            shrinkVertically(ExpressiveMotion.Effects.slow(), Alignment.Top, clip = false)
                    ) {
                        StreamingTailIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = bubbleStyle.horizontalPadding)
                        )
                    }
                }
                }
                }

                // Double-tap bookmark burst animation overlay (hero moment)
                if (isAssistant) {
                    BookmarkBurstAnimation(
                        trigger = bookmarkBurstTrigger,
                        hapticsEnabled = hapticsEnabled,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // User message floating context menu (long-press)
                if (isUser && !isEditing) {
                    AppDropdownMenu(
                        expanded = showUserContextMenu,
                        onDismissRequest = { showUserContextMenu = false }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExpressiveFilledIconButton(
                                onClick = { haptics.perform(HapticPattern.CLICK, hapticsEnabled); onCopy(); showUserContextMenu = false },
                                icon = Icons.Filled.ContentCopy,
                                contentDescription = "Copy",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (onQuoteMessage != null) {
                                ExpressiveFilledIconButton(
                                    onClick = { haptics.perform(HapticPattern.CLICK, hapticsEnabled); onQuoteMessage(); showUserContextMenu = false },
                                    icon = Icons.AutoMirrored.Outlined.Reply,
                                    contentDescription = "Quote",
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (onEdit != null) {
                                ExpressiveFilledIconButton(
                                    onClick = { haptics.perform(HapticPattern.CLICK, hapticsEnabled); onEdit(); showUserContextMenu = false },
                                    icon = Icons.Outlined.Edit,
                                    contentDescription = "Edit",
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (onBranch != null) {
                                ExpressiveFilledIconButton(
                                    onClick = { haptics.perform(HapticPattern.CLICK, hapticsEnabled); onBranch(); showUserContextMenu = false },
                                    icon = Icons.AutoMirrored.Outlined.CallSplit,
                                    contentDescription = "Branch",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Action buttons, model label, and sibling navigation (below the bubble)
            // A reply that holds anything (content, attachments, or only the thinking a Stop
            // left behind) and is not errored gets the action row; an errored reply gets the
            // Try again control below instead (isErroredReply, W8 chat part 4).
            if (isAssistant && !message.isStreaming && !revealing && !messageItem.isErrored &&
                (displayContent.isNotEmpty() || message.hasAttachments || !displayThinkingContent.isNullOrEmpty())
            ) {
                Spacer(modifier = Modifier.height(4.dp))

                // Sibling navigation row (model label + arrows)
                val siblingInfo = messageItem.siblingInfo
                if (siblingInfo != null && siblingInfo.totalCount > 1) {
                    ModelSiblingRow(
                        siblingInfo = siblingInfo,
                        modelName = message.modelName,
                        onNavigatePrevious = onNavigatePrevious,
                        onNavigateNext = onNavigateNext
                    )
                } else if (messageItem.showModelLabel && message.modelName != null) {
                    // Only show model label when the model was switched (differs from conversation default)
                    Text(
                        text = message.modelName,
                        style = MaterialTheme.typography.labelSmall,
                        // Resolved against the list background (ChatSurfacePalette): the old
                        // onSurfaceVariant at 0.5 read at 2.5:1 on every light palette.
                        color = palette.metaLabel,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                    )
                }

                // Generation speed pill: pops in when streaming completes, holds a
                // few seconds, then collapses into the bolt toggle in the action
                // row below. Tapping the bolt re-expands it.
                var statsExpanded by remember(message.id) { mutableStateOf(false) }
                // Only a reply that finished here announces its speed. An older one used to pop
                // its pill open each time the chat was opened or the reply scrolled into view.
                var statsSeen by rememberSaveable(message.id) { mutableStateOf(!finishedHere) }
                val hasStats = messageItem.generationStats != null &&
                        (messageItem.generationStats.lastTps != null ||
                                messageItem.generationStats.lastTtftMs != null)

                // Key on hasStats too: metrics are persisted right after the
                // streaming flag flips (separate Room writes), so stats can
                // arrive one emission AFTER isStreaming=false. Without this
                // key the one-shot auto-expand never sees them.
                LaunchedEffect(message.id, message.isStreaming, hasStats) {
                    if (!message.isStreaming && hasStats && !statsSeen && !statsExpanded) {
                        // First the buttons come out.
                        delay(MaterialChatMotion.Durations.Standard.toLong())
                        statsSeen = true
                        statsExpanded = true
                    }
                }
                LaunchedEffect(statsExpanded) {
                    if (statsExpanded) {
                        delay(MaterialChatMotion.Durations.StatsPillHold.toLong())
                        statsExpanded = false
                    }
                }

                val st = messageItem.generationStats
                MessageActionRow(
                    specs = if (messageItem.showActions) {
                        messageActionSpecs(
                            showCopy = displayContent.isNotEmpty(),
                            showQuote = onQuoteMessage != null,
                            showBranch = onBranch != null,
                            showRedoWithModel = messageItem.isLastAssistantMessage && !isImageGenerationMessage && onRedoWithModel != null,
                            showRegenerate = messageItem.isLastAssistantMessage && !isImageGenerationMessage && onRegenerate != null
                        )
                    } else {
                        emptyList()
                    },
                    onAction = { kind ->
                        when (kind) {
                            MessageActionKind.Copy -> onCopy()
                            MessageActionKind.Quote -> onQuoteMessage?.invoke()
                            MessageActionKind.Branch -> onBranch?.invoke()
                            MessageActionKind.RedoWithModel -> onRedoWithModel?.invoke()
                            MessageActionKind.Regenerate -> onRegenerate?.invoke()
                        }
                    },
                    stats = if (hasStats && st != null) {
                        MessageSpeedStats(
                            tps = st.lastTps?.let { "%.0f tok/s".format(it) },
                            ttft = st.lastTtftMs?.let(::formatSpeedMs),
                            total = message.totalDurationMs?.let(::formatSpeedMs),
                            usual = st.usualTps?.let { "usually %.0f".format(it) }
                        )
                    } else {
                        null
                    },
                    statsExpanded = statsExpanded,
                    onToggleStats = { statsExpanded = !statsExpanded },
                    bookmark = onBookmarkToggle?.let { toggle ->
                        BookmarkActionState(
                            isBookmarked = isBookmarked,
                            onToggle = toggle,
                            onLongPress = onBookmarkLongPress
                        )
                    },
                    elapsedLabel = message.totalDurationMs?.let(::formatDuration),
                    hapticsEnabled = hapticsEnabled,
                    arriving = finishedHere,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (isAssistant && !message.isStreaming && displayContent.isEmpty() && messageItem.isErrored && onRetry != null) {
                // Error/empty response: show retry button
                Spacer(modifier = Modifier.height(8.dp))
                RetryButton(onRetry = onRetry)
            }
        }
    }
}

/**
 * Reply icon shown behind the bubble while swiping to quote.
 * Reads `swipeOffset` locally so only this composable recomposes per swipe
 * frame — the parent MessageBubble stays inert during the drag.
 */
@Composable
private fun BoxScope.SwipeReplyIcon(
    swipeOffset: Animatable<Float, *>,
    swipeThreshold: Float,
    isUser: Boolean
) {
    val visible by remember { derivedStateOf { swipeOffset.value > 8f } }
    if (!visible) return
    val swipeProgress = (swipeOffset.value / swipeThreshold).coerceIn(0f, 1f)
    Icon(
        imageVector = Icons.AutoMirrored.Filled.Reply,
        contentDescription = "Quote reply",
        modifier = Modifier
            .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
            .padding(horizontal = 8.dp)
            .size(24.dp)
            .graphicsLayer {
                alpha = swipeProgress
                scaleX = 0.6f + (0.4f * swipeProgress)
                scaleY = 0.6f + (0.4f * swipeProgress)
            },
        tint = MaterialTheme.colorScheme.primary.copy(alpha = swipeProgress)
    )
}

/**
 * Message content text component.
 * Uses SmoothStreamingText for streaming assistant messages to normalize
 * patchy token delivery into fluid word-by-word reveal with per-word haptics.
 * Uses MarkdownText for completed assistant messages with full formatting.
 * Uses plain Text for user messages (with inline quote block rendering).
 */
@Composable
private fun MessageContent(
    content: String,
    isStreaming: Boolean,
    textColor: Color,
    isAssistant: Boolean,
    onOpenCanvas: ((com.materialchat.domain.model.CanvasArtifact) -> Unit)? = null,
    hapticsEnabled: Boolean = true,
    onRevealingChange: (Boolean) -> Unit = {}
) {
    val displayContent = content.ifEmpty { "" }
    val palette = rememberChatSurfacePalette()
    // Use chat-specific font size from user preferences (CompositionLocal)
    val chatFontSizeScale = com.materialchat.ui.theme.LocalChatFontSizeScale.current
    val bodyLarge = MaterialTheme.typography.bodyLarge
    val chatStyle = remember(chatFontSizeScale, bodyLarge) {
        bodyLarge.copy(
            fontSize = bodyLarge.fontSize * chatFontSizeScale,
            lineHeight = bodyLarge.lineHeight * chatFontSizeScale,
            textAlign = TextAlign.Start
        )
    }

    if (isAssistant && displayContent.isNotEmpty()) {
        CompositionLocalProvider(LocalMarkdownOnPage provides LocalPlainReplies.current) {
            SmoothStreamingText(
                rawText = displayContent,
                isStreaming = isStreaming,
                textColor = textColor,
                style = chatStyle,
                hapticsEnabled = hapticsEnabled,
                onOpenCanvas = onOpenCanvas,
                onRevealingChange = onRevealingChange
            )
        }
    } else if (displayContent.isNotEmpty()) {
        // Parse and render quoted content visually for user messages
        val (quotedLines, bodyLines) = remember(displayContent) {
            parseQuotedContent(displayContent)
        }

        if (quotedLines.isNotEmpty()) {
            // Render visual quote block with accent bar
            Row(modifier = Modifier.padding(bottom = 8.dp).height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(CustomShapes.Pill)
                        .background(textColor.copy(alpha = 0.4f))
                )
                // Upright (no italics anywhere in the app); tone resolved against the user
                // bubble fill so the quote still reads at 4.5:1 on dark palettes.
                Text(
                    text = quotedLines.joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.userQuote,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }

        if (bodyLines.isNotEmpty()) {
            Text(
                text = bodyLines,
                style = chatStyle,
                color = textColor,
                overflow = TextOverflow.Clip
            )
        }

    }
}

/**
 * Parses message content into quoted lines (prefixed with `> `) and body text.
 * Returns a pair of (quoted lines without prefix, remaining body text).
 */
private fun parseQuotedContent(content: String): Pair<List<String>, String> {
    val lines = content.lines()
    val quotedLines = mutableListOf<String>()
    var bodyStartIndex = 0

    for ((index, line) in lines.withIndex()) {
        if (line.startsWith("> ")) {
            quotedLines.add(line.removePrefix("> "))
            bodyStartIndex = index + 1
        } else if (line.isEmpty() && quotedLines.isNotEmpty() && bodyStartIndex == index) {
            // Skip the blank line between quote and body
            bodyStartIndex = index + 1
        } else {
            break
        }
    }

    val bodyText = if (bodyStartIndex < lines.size) {
        lines.subList(bodyStartIndex, lines.size).joinToString("\n").trim()
    } else ""

    return quotedLines to bodyText
}

/**
 * Data class holding visual styling for a message bubble.
 */
private data class BubbleStyle(
    val shape: Shape,
    val backgroundColor: Color,
    val textColor: Color,
    val maxWidth: Dp,
    val horizontalPadding: Dp,
    val verticalPadding: Dp
)

/**
 * Determines the visual style for a message bubble based on role.
 */
@Composable
private fun getBubbleStyle(
    isUser: Boolean,
    isAssistant: Boolean,
    isSystem: Boolean,
    groupPosition: MessageGroupPosition,
    isErrored: Boolean = false
): BubbleStyle {
    val configuration = LocalConfiguration.current
    val maxBubbleWidth = (configuration.screenWidthDp * 0.82f).dp
    val maxAssistantWidth = configuration.screenWidthDp.dp
    val maxSystemWidth = (configuration.screenWidthDp * 0.7f).dp
    val bubbleFamily = LocalChatBubbleStyle.current
    val surfaceBase = MaterialTheme.colorScheme.surfaceContainer
    val userBubble = when (bubbleFamily) {
        AppPreferences.ChatBubbleStyle.GEOMETRIC -> lerp(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer,
            0.24f
        )
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val assistantBubble = when (bubbleFamily) {
        AppPreferences.ChatBubbleStyle.GEOMETRIC -> lerp(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.secondaryContainer,
            0.22f
        )
        else -> lerp(surfaceBase, MaterialTheme.colorScheme.surfaceContainerHighest, 0.92f)
    }
    val systemBubble = lerp(surfaceBase, MaterialTheme.colorScheme.tertiaryContainer, 0.62f)
    val horizontalPadding = if (bubbleFamily == AppPreferences.ChatBubbleStyle.COMPACT) 12.dp else 16.dp
    val verticalPadding = if (bubbleFamily == AppPreferences.ChatBubbleStyle.COMPACT) 8.dp else 12.dp

    return when {
        // "Replies without bubbles": the reply sits on the chat background at full width.
        isAssistant && LocalPlainReplies.current -> BubbleStyle(
            shape = RectangleShape,
            backgroundColor = Color.Transparent,
            textColor = MaterialTheme.colorScheme.onSurface,
            maxWidth = maxAssistantWidth,
            horizontalPadding = 2.dp,
            verticalPadding = 4.dp
        )
        isUser -> BubbleStyle(
            shape = bubbleShapeFor(
                style = bubbleFamily,
                isUser = true,
                isAssistant = false,
                groupPosition = groupPosition
            ),
            backgroundColor = userBubble,
            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
            maxWidth = maxBubbleWidth,
            horizontalPadding = horizontalPadding,
            verticalPadding = verticalPadding
        )
        isAssistant -> BubbleStyle(
            shape = bubbleShapeFor(
                style = bubbleFamily,
                isUser = false,
                isAssistant = true,
                groupPosition = groupPosition
            ),
            backgroundColor = if (isErrored) lerp(assistantBubble, MaterialTheme.colorScheme.errorContainer, 0.3f) else assistantBubble,
            textColor = MaterialTheme.colorScheme.onSurface,
            maxWidth = maxAssistantWidth,
            horizontalPadding = horizontalPadding,
            verticalPadding = verticalPadding
        )
        else -> BubbleStyle(
            shape = bubbleShapeFor(
                style = bubbleFamily,
                isUser = false,
                isAssistant = false,
                groupPosition = MessageGroupPosition.Single
            ),
            backgroundColor = systemBubble,
            textColor = MaterialTheme.colorScheme.onTertiaryContainer,
            maxWidth = maxSystemWidth,
            horizontalPadding = horizontalPadding,
            verticalPadding = verticalPadding
        )
    }
}

/**
 * The bubble family: the one function that maps a user-selectable [AppPreferences.ChatBubbleStyle]
 * to the corner geometry of a user, assistant or system bubble at [groupPosition]. Exposed so the
 * settings bubble-style preview can draw the real shapes instead of its own copy of the radii
 * (W6 theme inventory, `SettingsScreen.kt:1977-1990`).
 *
 * This is the family function; the radii are the theme's: `EXPRESSIVE` reads
 * [MessageBubbleShapes], `ROUNDED` / `COMPACT` / `GEOMETRIC` read [ExpressiveShapes.Bubble]
 * (W7 theme, pinned value-for-value in `ShapeTokensTest`), so the settings preview and the
 * bubble cannot drift apart. The family stays on circular corners together with the composer
 * (W4 ruling, `Shapes.kt` `MessageBubbleShapes` KDoc).
 */
internal fun bubbleShapeFor(
    style: AppPreferences.ChatBubbleStyle,
    isUser: Boolean,
    isAssistant: Boolean,
    groupPosition: MessageGroupPosition
): Shape {
    if (!isUser && !isAssistant) {
        return when (style) {
            AppPreferences.ChatBubbleStyle.COMPACT -> ExpressiveShapes.Bubble.Compact.System
            AppPreferences.ChatBubbleStyle.GEOMETRIC -> ExpressiveShapes.Bubble.Geometric.System
            else -> MessageBubbleShapes.SystemBubble
        }
    }

    return when (style) {
        AppPreferences.ChatBubbleStyle.EXPRESSIVE -> when {
            isUser -> when (groupPosition) {
                MessageGroupPosition.First -> MessageBubbleShapes.Grouped.UserFirst
                MessageGroupPosition.Middle -> MessageBubbleShapes.Grouped.UserMiddle
                MessageGroupPosition.Last -> MessageBubbleShapes.Grouped.UserLast
                MessageGroupPosition.Single -> MessageBubbleShapes.UserBubble
            }
            else -> when (groupPosition) {
                MessageGroupPosition.First -> MessageBubbleShapes.Grouped.AssistantFirst
                MessageGroupPosition.Middle -> MessageBubbleShapes.Grouped.AssistantMiddle
                MessageGroupPosition.Last -> MessageBubbleShapes.Grouped.AssistantLast
                MessageGroupPosition.Single -> MessageBubbleShapes.AssistantBubble
            }
        }
        AppPreferences.ChatBubbleStyle.ROUNDED -> ExpressiveShapes.Bubble.Rounded
        AppPreferences.ChatBubbleStyle.COMPACT ->
            if (isUser) ExpressiveShapes.Bubble.Compact.User else ExpressiveShapes.Bubble.Compact.Assistant
        AppPreferences.ChatBubbleStyle.GEOMETRIC ->
            if (isUser) ExpressiveShapes.Bubble.Geometric.User else ExpressiveShapes.Bubble.Geometric.Assistant
    }
}

/**
 * Formats a duration in milliseconds to a human-readable string.
 * Returns "<1s", "Xs", or "Xm Ys" as appropriate.
 */
private fun formatDuration(ms: Long?): String {
    if (ms == null) return ""
    val totalSeconds = ms / 1000
    return when {
        totalSeconds < 1 -> "<1s"
        totalSeconds < 60 -> "${totalSeconds}s"
        else -> {
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            if (seconds == 0L) "${minutes}m" else "${minutes}m ${seconds}s"
        }
    }
}

/**
 * Compact, unit-consistent speed/duration text for the stats pill:
 * "0.3s", "1.2s", "42s", "1m 05s" — no stray spaces between value and unit.
 */
private fun formatSpeedMs(ms: Long): String {
    return when {
        ms < 10_000 -> "%.1fs".format(ms / 1000.0)
        ms < 60_000 -> "${ms / 1000}s"
        else -> formatDuration(ms).ifBlank { "${ms / 1000}s" }
    }
}

/**
 * Collapsible thinking section for displaying model reasoning.
 * Shows thinking content in a muted, italic style with expand/collapse toggle.
 */
/**
 * Collapsible thinking section for displaying model reasoning.
 *
 * Behavior:
 * - Expanded while streaming thinking-only content (no response content yet)
 * - Auto-collapses when response content starts streaming
 * - Collapsed after completion (unless alwaysShowThinking is enabled)
 * - User can manually toggle at any time
 *
 * Motion follows M3 Expressive spring physics:
 * - Spatial (expand/shrink): spring with overshoot for expressive feel
 * - Effects (fade): spring with no bounce per M3 guidelines
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThinkingSection(
    thinkingContent: String,
    textColor: Color,
    isStreaming: Boolean,
    hasContent: Boolean = false,
    thinkingDurationMs: Long? = null,
    alwaysShowThinking: Boolean = false,
    tapRouter: BubbleTapRouter,
    hapticsEnabled: Boolean = true
) {
    // Determine the current phase to drive auto-collapse
    // Phase key: true = thinking-only (expanded), false = content arrived or done
    val isThinkingPhase = isStreaming && !hasContent
    val haptics = rememberHapticFeedback()
    // Header tones resolved against the two header tints the strip can present (see
    // ChatSurfacePalette); the preview line at 0.6 alpha fell under 4.5:1 everywhere.
    val palette = rememberChatSurfacePalette()

    // alwaysShowThinking is part of the key: the preference is collected asynchronously and
    // can arrive after a past conversation's bubbles have already composed, and the user can
    // flip it while a chat is open. Without the key a completed message kept the initial
    // (false) value and never expanded on its own.
    // Saveable, so a block the user opened is still open after scrolling away and back. key()
    // gives each phase its own saved value: one from "thinking" never reopens a finished reply.
    // The end of the reply is not a phase: it closed a block opened while the answer was written.
    var isExpanded by key(isThinkingPhase, alwaysShowThinking) {
        rememberSaveable { mutableStateOf(isThinkingPhase || alwaysShowThinking) }
    }

    val headerText = when {
        isThinkingPhase -> "Thinking\u2026"
        thinkingDurationMs != null -> "Thought for ${formatDuration(thinkingDurationMs)}"
        isStreaming -> "Thinking\u2026"
        else -> "Thought"
    }
    // One readable line of the reasoning under the collapsed header, so past thinking is
    // visibly present instead of hiding behind a 12sp label.
    val previewLine = remember(thinkingContent) { thinkingContent.thinkingPreviewLine() }
    // From the moment thinking ends: waiting for the whole reply made the finished text jump down.
    val showPreview = !isExpanded && !isThinkingPhase && previewLine.isNotEmpty()

    // Shape morph on disclosure: the header container's radius tightens as it opens (it then
    // reads as the top of a larger surface), the chevron rotates in place, the tone eases.
    val headerRadius by animateDpAsState(
        targetValue = if (isExpanded) 10.dp else 16.dp,
        animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
        label = "thinkingHeaderRadius"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = ExpressiveMotion.Spatial.default(),
        label = "thinkingChevron"
    )
    val headerTone by animateColorAsState(
        targetValue = textColor.copy(alpha = if (isExpanded) 0.04f else 0.07f),
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "thinkingHeaderTone"
    )

    // The header's own click paths report the delivery to the bubble router so the bubble
    // never fires the same tap a second time (see BubbleTapRouter).
    val toggle = tapRouter.delivering { haptics.perform(HapticPattern.CLICK, hapticsEnabled); isExpanded = !isExpanded }

    Column {
        // Header row — a real disclosure affordance: tonal strip, 40dp hit target, chevron.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(headerRadius))
                .background(headerTone)
                .clickable(onClick = toggle)
                // Long chats: the list consumes the down while its scroll is in progress.
                .tapThroughScroll(onClick = toggle)
                // Bubble-level last resort when neither path above saw the tap (see BubbleTapRouter).
                .bubbleTapTarget(tapRouter, "thinking") { haptics.perform(HapticPattern.CLICK, hapticsEnabled); isExpanded = !isExpanded }
                .heightIn(min = 40.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = if (isExpanded) "Collapse thinking" else "Expand thinking",
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
                tint = palette.thinkingChevron
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp)
            ) {
                Text(
                    text = headerText,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.thinkingTitle
                )
                // Preview line crossfades (and folds) rather than popping when the block opens.
                AnimatedVisibility(
                    visible = showPreview,
                    enter = fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn) +
                        expandVertically(animationSpec = ExpressiveMotion.Disclosure.Expand),
                    exit = fadeOut(animationSpec = ExpressiveMotion.Disclosure.FadeOut) +
                        shrinkVertically(animationSpec = ExpressiveMotion.Disclosure.Shrink)
                ) {
                    Text(
                        text = previewLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.thinkingPreview,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // While the model is reasoning, the header carries the stock M3 Expressive
            // LoadingIndicator (morphing polygons) instead of a skeleton shimmer.
            if (isThinkingPhase) {
                LoadingIndicator(
                    modifier = Modifier
                        .size(28.dp)
                        .testTag(THINKING_INDICATOR_TAG),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Collapsible thinking content: shared disclosure physics (ExpressiveMotion.Disclosure)
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn) +
                expandVertically(animationSpec = ExpressiveMotion.Disclosure.Expand),
            exit = fadeOut(animationSpec = ExpressiveMotion.Disclosure.FadeOut) +
                shrinkVertically(animationSpec = ExpressiveMotion.Disclosure.Shrink)
        ) {
            Column {
                SmoothStreamingThinkingText(
                    rawText = thinkingContent,
                    // Finished thinking is simply shown; it was typed out again on every opening.
                    isStreaming = isThinkingPhase,
                    textColor = palette.thinkingBody,
                    style = MaterialTheme.typography.bodyMedium,
                    hapticsEnabled = hapticsEnabled,
                    modifier = Modifier.padding(start = 20.dp, top = 4.dp)
                )

            }
        }
    }
}

/**
 * Row showing model name with left/right sibling navigation arrows.
 * Displayed below the assistant bubble when multiple siblings exist.
 */
@Composable
private fun ModelSiblingRow(
    siblingInfo: SiblingInfo,
    modelName: String?,
    onNavigatePrevious: (() -> Unit)?,
    onNavigateNext: (() -> Unit)?
) {
    val canGoPrevious = siblingInfo.currentIndex > 0
    val canGoNext = siblingInfo.currentIndex < siblingInfo.totalCount - 1
    val displayName = modelName ?: siblingInfo.siblings.getOrNull(siblingInfo.currentIndex)?.modelName ?: ""
    val haptics = rememberHapticFeedback()
    val palette = rememberChatSurfacePalette()

    Row(
        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ExpressiveFilledIconButton(
            onClick = { haptics.perform(HapticPattern.CLICK); onNavigatePrevious?.invoke() },
            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = "Previous response",
            enabled = canGoPrevious,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Model name and count. A long name shortens; it used to push the next button off screen.
        Row(
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.labelSmall,
                color = palette.metaLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                text = "(${siblingInfo.currentIndex + 1}/${siblingInfo.totalCount})",
                style = MaterialTheme.typography.labelSmall,
                color = palette.metaLabel,
                maxLines = 1
            )
        }

        ExpressiveFilledIconButton(
            onClick = { haptics.perform(HapticPattern.CLICK); onNavigateNext?.invoke() },
            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Next response",
            enabled = canGoNext,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Grid layout for displaying image attachments in a message.
 * Uses FlowRow for responsive layout that wraps images.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryDisclosure(
    metadata: MemoryMessageMetadata,
    tapRouter: BubbleTapRouter,
    hapticsEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberHapticFeedback()
    val palette = rememberChatSurfacePalette()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .showWhenOpened(expanded)
            .animateContentSize(
                animationSpec = ExpressiveMotion.Spatial.contentSize(),
                alignment = Alignment.TopStart
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (metadata.saved.isNotEmpty()) {
                MemoryIndicatorChip(
                    label = if (metadata.saved.size == 1) "Memory saved" else "Memory saved · ${metadata.saved.size}",
                    tapRouter = tapRouter,
                    routeKey = "memory-saved",
                    icon = Icons.Filled.AutoAwesome,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    expanded = expanded,
                    onClick = {
                        haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                        expanded = !expanded
                    }
                )
            }
            if (metadata.recalled.isNotEmpty()) {
                MemoryIndicatorChip(
                    label = if (metadata.recalled.size == 1) "Memory used" else "Memory used · ${metadata.recalled.size}",
                    tapRouter = tapRouter,
                    routeKey = "memory-used",
                    icon = Icons.Filled.Bookmark,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    expanded = expanded,
                    onClick = {
                        haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                        expanded = !expanded
                    }
                )
            }
            if (metadata.hasHistory) {
                // Shown only when the reply itself said it relied on chat history.
                val sources = metadata.history.size + if (metadata.profileUsed) 1 else 0
                MemoryIndicatorChip(
                    label = if (sources == 1) "Chat history used" else "Chat history used · $sources",
                    tapRouter = tapRouter,
                    routeKey = "memory-history",
                    icon = Icons.Filled.History,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    expanded = expanded,
                    onClick = {
                        haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                        expanded = !expanded
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn) +
                expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = ExpressiveMotion.Disclosure.Expand
                ),
            exit = fadeOut(animationSpec = ExpressiveMotion.Disclosure.FadeOut) +
                shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = ExpressiveMotion.Disclosure.Shrink
                )
        ) {
            Surface(
                modifier = Modifier.glassSheen(ExpressiveShapes.DisclosurePanel),
                shape = ExpressiveShapes.DisclosurePanel,
                // The palette's memoryPanel slot: surfaceContainerHighest at 0.86 composited over
                // the assistant bubble this panel sits in, so the fill is the opaque colour the
                // alpha wash produced and its content colour is gated on it (W7 chat part 3).
                color = palette.memoryPanel.container,
                contentColor = palette.memoryPanel.content,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (metadata.saved.isNotEmpty()) {
                        MemoryReferenceList(
                            title = "Saved",
                            memories = metadata.saved
                        )
                    }
                    if (metadata.recalled.isNotEmpty()) {
                        MemoryReferenceList(
                            title = "Used",
                            memories = metadata.recalled
                        )
                    }
                    if (metadata.hasHistory) {
                        MemoryReferenceList(
                            title = "From your chat history",
                            memories = buildList {
                                if (metadata.profileUsed) add(MemoryReference(id = "profile", label = "About you summary"))
                                addAll(metadata.history)
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * The "Saved" / "Used" memory disclosure header under an assistant bubble.
 *
 * Ruling (W7 chat, audit F4): this is a **row, not a chip**. It is [ExpressiveSizes.Target]
 * (48dp) tall, not `ExpressiveSizes.Chip.Height` (40), and its corner is the action group's
 * animated 20 / 16 / 14dp radius (`MessageActionOuterCorner`, open, `MessageActionPressedCorner`)
 * rather than the static `ExpressiveShapes.Chip` capsule, because it sits in the same shape
 * language as the action row beneath the bubble and opens a panel in place like the thinking
 * header. Only the leading glyph takes the chip-class size ([ExpressiveSizes.Chip.Icon]).
 */
@Composable
private fun MemoryIndicatorChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    contentColor: Color,
    expanded: Boolean,
    tapRouter: BubbleTapRouter,
    routeKey: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        // One shape language with the action group under the bubble: 20dp outer corner at
        // rest, 16dp (the thinking/code container radius) while its panel is open, and the
        // group's 14dp pressed radius while pressed.
        targetValue = when {
            isPressed -> MessageActionPressedCorner
            expanded -> 16.dp
            else -> MessageActionOuterCorner
        },
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "memoryChipShape"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "memoryChipScale"
    )

    // The chip's own click paths report the delivery to the bubble router so the bubble never
    // fires the same tap a second time (see BubbleTapRouter).
    val deliver = tapRouter.delivering(onClick)

    Surface(
        onClick = deliver,
        modifier = Modifier
            .height(ExpressiveSizes.Target)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .glassSheen(RoundedCornerShape(cornerRadius), interactionSource)
            // Long chats: the list consumes the down while its scroll is in progress, so the
            // Surface's own clickable never sees the tap. This path takes over only then.
            .tapThroughScroll(onClick = deliver)
            // Bubble-level last resort when neither path above saw the tap (see BubbleTapRouter).
            .bubbleTapTarget(tapRouter, routeKey, onClick),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 2.dp,
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ExpressiveSizes.Chip.Icon)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) "Hide memory details" else "Show memory details",
                modifier = Modifier.size(ExpressiveSizes.Chip.Icon)
            )
        }
    }
}

@Composable
private fun MemoryReferenceList(
    title: String,
    memories: List<MemoryReference>
) {
    val palette = rememberChatSurfacePalette()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = palette.memoryPanelTitle
        )
        // Same list treatment as the web-search source cards: an indexed primary-container
        // badge leading each row instead of a typed bullet.
        memories.take(3).forEachIndexed { index, memory ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = memory.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.memoryPanel.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (memories.size > 3) {
            Text(
                text = "+${memories.size - 3} more",
                style = MaterialTheme.typography.labelSmall,
                color = palette.memoryPanelTitle
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentImagesGrid(
    attachments: List<Attachment>,
    isGeneratedImage: Boolean,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (isGeneratedImage) 8.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (isGeneratedImage) 8.dp else 4.dp)
    ) {
        attachments.forEachIndexed { index, attachment ->
            AttachmentImage(
                attachment = attachment,
                isGeneratedImage = isGeneratedImage,
                index = index,
                count = attachments.size
            )
        }
    }
}

/**
 * Single image attachment display.
 */
@Composable
private fun AttachmentImage(
    attachment: Attachment,
    isGeneratedImage: Boolean,
    modifier: Modifier = Modifier,
    index: Int = 0,
    count: Int = 1
) {
    // Thumbnails form a connected group: per-position corners (16dp outer, 8dp joins) and a
    // press morph that tightens the corners and compresses the card on the spatial springs.
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val thumbnailShape = rememberPositionMorphShape(
        index = index,
        count = count,
        isPressed = isPressed,
        outer = 16.dp,
        inner = 8.dp,
        pressed = 10.dp
    )
    val generatedModifier = Modifier
        .fillMaxWidth()
        .aspectRatio(1f)
        .clip(ExpressiveShapes.Card)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    val thumbnailModifier = Modifier
        .size(120.dp)
        .expressivePressScale(isPressed)
        .clip(thumbnailShape)

    var viewerOpen by remember { mutableStateOf(false) }
    val imageModifier = modifier
        .then(if (isGeneratedImage) generatedModifier else thumbnailModifier)
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            onClickLabel = "Open image"
        ) { viewerOpen = true }

    if (viewerOpen) {
        ImageViewerDialog(
            uri = attachment.uri,
            mimeType = attachment.mimeType,
            onDismiss = { viewerOpen = false }
        )
    }

    val bitmap = remember(attachment.base64Data, isGeneratedImage) {
        if (isGeneratedImage && attachment.base64Data.isNotBlank()) {
            runCatching {
                val bytes = Base64.decode(attachment.base64Data, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = if (isGeneratedImage) "Generated image" else "Attached image",
                contentScale = ContentScale.Crop,
                modifier = imageModifier
            )
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(attachment.uri)
                    .crossfade(true)
                    .build(),
                contentDescription = if (isGeneratedImage) "Generated image" else "Attached image",
                contentScale = ContentScale.Crop,
                modifier = imageModifier
            )
        }

        if (isGeneratedImage) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GeneratedImageActionChip(
                    icon = Icons.Filled.Share,
                    label = "Share",
                    onClick = {
                        runCatching {
                            GeneratedImageActions.share(context, attachment.uri, attachment.mimeType)
                        }.onFailure {
                            Toast.makeText(context, "Could not share image", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                GeneratedImageActionChip(
                    icon = Icons.Filled.Download,
                    label = "Save",
                    onClick = {
                        scope.launch {
                            val saved = GeneratedImageActions.saveToGallery(
                                context = context,
                                uriString = attachment.uri,
                                mimeType = attachment.mimeType
                            )
                            Toast.makeText(
                                context,
                                if (saved) "Saved to Pictures/MaterialChat" else "Could not save image",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun GeneratedImageActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CustomShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ExpressiveSizes.Chip.Icon))
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImageGenerationLoadingCard(
    modelName: String?,
    modifier: Modifier = Modifier
) {
    val palette = rememberChatSurfacePalette()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .glassSheen(ExpressiveShapes.Card),
        shape = ExpressiveShapes.Card,
        // The palette's imageLoadingCard slot: primaryContainer at 0.55 composited over the
        // assistant bubble, with the content colour gated on that fill (W7 chat part 3).
        color = palette.imageLoadingCard.container,
        contentColor = palette.imageLoadingCard.content,
        tonalElevation = 3.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(ExpressiveShapes.Tile)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(42.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = palette.imageLoadingCard.content
                    )
                    Text(
                        text = "Creating image",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.imageLoadingCard.content
                    )
                }
                if (!modelName.isNullOrBlank()) {
                    Text(
                        text = modelName,
                        style = MaterialTheme.typography.labelMedium,
                        // Resolved against the tinted card fill; never an on* role at alpha.
                        color = palette.imageLoadingMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun isImageGenerationModel(modelName: String?): Boolean {
    return modelName?.contains("image", ignoreCase = true) == true
}

/**
 * Error state content shown inside assistant bubble when response fails.
 */
@Composable
private fun ErrorStateContent(notice: String) {
    // Error tone resolved against the errored bubble fill (ChatSurfacePalette.assistantError,
    // gated at 4.5:1 on both the plain and the errored fill); the role colour by name was
    // the one slot the palette already carried but nothing consumed.
    val palette = rememberChatSurfacePalette()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = palette.assistantError
        )
        Text(
            text = notice,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.assistantError,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

/**
 * Retry button shown below errored assistant messages.
 * Uses errorContainer M3 color tokens.
 */
@Composable
private fun RetryButton(onRetry: () -> Unit) {
    ExpressiveButton(
        onClick = { onRetry() },
        text = ChatErrorCopy.TRY_AGAIN,
        leadingIcon = Icons.Filled.Refresh,
        style = ExpressiveButtonStyle.FilledTonal
    )
}

/**
 * Inline editing content for user messages.
 * Shows a text field with Cancel and Save & Submit buttons. The row never wraps: when the two
 * labelled buttons would not fit the bubble's content width (font scale 1.3 on a 360dp
 * screen), the submit label shortens to [EditRowCopy.SAVE_SHORT] — orchestrator ruling, W8
 * chat part 3, decided by [editRowSaveLabel] from the measured label widths.
 */
@Composable
private fun EditingContent(
    editingText: String,
    onEditingTextChange: (String) -> Unit,
    onSubmitEdit: () -> Unit,
    onCancelEdit: () -> Unit
) {
    val haptics = rememberHapticFeedback()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val chatFontSizeScale = com.materialchat.ui.theme.LocalChatFontSizeScale.current

    Column {
        BasicTextField(
            value = editingText,
            onValueChange = onEditingTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = MaterialTheme.typography.bodyLarge.fontSize * chatFontSizeScale,
                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * chatFontSizeScale
            ),
            decorationBox = { innerTextField ->
                Box(modifier = Modifier.padding(vertical = 4.dp)) {
                    innerTextField()
                }
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
        val textMeasurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
        val density = LocalDensity.current
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Measured from the style ButtonContent draws (labelLarge Bold, at the current font
            // scale), like the assistant toolbar measures its chip label.
            val cancelLabelWidth = with(density) {
                textMeasurer.measure(EditRowCopy.CANCEL, labelStyle, maxLines = 1).size.width.toDp()
            }
            val fullSaveLabelWidth = with(density) {
                textMeasurer.measure(EditRowCopy.SAVE_FULL, labelStyle, maxLines = 1).size.width.toDp()
            }
            val saveLabel = editRowSaveLabel(
                rowWidth = maxWidth,
                cancelLabelWidth = cancelLabelWidth,
                fullSaveLabelWidth = fullSaveLabelWidth
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveButton(onClick = { onCancelEdit() }, text = EditRowCopy.CANCEL, style = ExpressiveButtonStyle.Text)
                Spacer(modifier = Modifier.size(EditRowGap))
                ExpressiveButton(onClick = { onSubmitEdit() }, text = saveLabel, style = ExpressiveButtonStyle.FilledTonal)
            }
        }
    }
}

/** Test tag on the thinking header's M3 Expressive loading indicator. */
internal const val THINKING_INDICATOR_TAG = "thinking-indicator"
