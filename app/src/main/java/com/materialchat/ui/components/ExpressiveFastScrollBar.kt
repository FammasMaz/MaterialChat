package com.materialchat.ui.components

import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.glass.GlassAppearance
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.glassScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import com.materialchat.ui.theme.ExpressiveMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes

private data class FastScrollMetrics(
    val progress: Float,
    val totalItems: Int,
    val maxScrollIndex: Int,
    val scrollableHeightPx: Float
)

/**
 * Expressive fast scrollbar for long lazy lists.
 *
 * It stays slim during normal reading, expands into a grabbable handle while
 * pressed/dragged, and can show a compact glyph bubble for fast orientation.
 */
@Composable
fun ExpressiveFastScrollBar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    minHeight: Dp = 48.dp,
    thickness: Dp = 8.dp,
    expandedWidth: Dp = 28.dp,
    paddingEnd: Dp = 4.dp,
    trackGap: Dp = 8.dp,
    dragLabelProvider: ((Int) -> String?)? = null,
    dragLabelMinWidth: Dp = 112.dp,
    dragLabelMaxWidth: Dp = 200.dp,
    dragLabelMinHeight: Dp = 56.dp,
    dragLabelGap: Dp = 12.dp,
    hapticsEnabled: Boolean = true
) {
    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(-1f) }
    var pendingScrollIndex by remember { mutableIntStateOf(-1) }
    var lastTickIndex by remember { mutableIntStateOf(-1) }
    val scrollHaptics = rememberHapticFeedback()
    var retainedDragLabel by remember { mutableStateOf<String?>(null) }
    val displayedProgress = remember { Animatable(0f) }
    var synced by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    val canScroll by remember {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    if (!canScroll) return

    // Handle width is a spatial change (shared default spring); the icon fade and the
    // squiggle amplitude are effects, so they use the no-overshoot reveal spring.
    val animatedWidth by animateDpAsState(
        targetValue = if (isPressed || isDragging) expandedWidth else thickness,
        animationSpec = ExpressiveMotion.Spatial.default(),
        label = "fastScrollWidth"
    )
    val iconAlpha by animateFloatAsState(
        targetValue = if (isPressed || isDragging) 1f else 0f,
        animationSpec = ExpressiveMotion.Effects.reveal(),
        label = "fastScrollIconAlpha"
    )
    val squiggleAmount by animateFloatAsState(
        // Only wave during free scroll/fling. While the user is touching the bar
        // (pressed or dragging) the handle smoothly settles into a solid grip.
        // The wave phase itself is driven by scroll distance (see scrollDrivenPhase),
        // not by a frame clock, so it needs no decoration motion gate: no scroll, no motion.
        targetValue = if (!isDragging && !isPressed && listState.isScrollInProgress) 1f else 0f,
        animationSpec = ExpressiveMotion.Effects.reveal(),
        label = "fastScrollSquiggle"
    )
    var scrollDrivenPhase by remember { mutableFloatStateOf(0f) }
    var lastScrollPositionPx by remember { mutableFloatStateOf(Float.NaN) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(
                expandedWidth + paddingEnd +
                    if (dragLabelProvider != null) dragLabelMaxWidth + dragLabelGap else 0.dp
            )
    ) {
        val constraintsMaxWidth = maxWidth
        val maxHeightPx = with(density) { maxHeight.toPx() }
        // The drag gesture outlives height changes (the title bar collapsing), so metrics() must not
        // keep the first height it saw.
        val currentMaxHeightPx by rememberUpdatedState(maxHeightPx)
        val minHeightPx = with(density) { minHeight.toPx() }
        val coarseJumpThresholdPx = with(density) { 16.dp.toPx() }
        val smoothJumpMinDistancePx = with(density) { 10.dp.toPx() }
        // Reusable scratch buffer for median-size computation in metrics() and
        // the scroll-phase snapshotFlow. Avoids 3 list allocations (map/filter/
        //sorted) per call; metrics() is invoked several times per frame during
        // drag/scroll.
        val representativeSizesScratch = remember { IntArray(64) }

        fun metrics(): FastScrollMetrics {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems <= 0) {
                return FastScrollMetrics(0f, 0, 1, 1f)
            }

            val visibleItems = layoutInfo.visibleItemsInfo
            val representativeSize = representativeItemSizePx(visibleItems, representativeSizesScratch, minHeightPx)
            val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                .toFloat()
                .coerceAtLeast(1f)
            val estimatedVisibleItems = (viewportHeight / representativeSize).coerceAtLeast(1f)
            val maxScrollIndex = (totalItems - estimatedVisibleItems)
                .roundToInt()
                .coerceAtLeast(1)
            val currentOffset = listState.firstVisibleItemIndex +
                (listState.firstVisibleItemScrollOffset / representativeSize)
            val progress = when {
                !listState.canScrollBackward -> 0f
                !listState.canScrollForward -> 1f
                else -> (currentOffset / maxScrollIndex).coerceIn(0f, 0.999f)
            }
            val scrollableHeight = (currentMaxHeightPx - minHeightPx).coerceAtLeast(1f)

            return FastScrollMetrics(
                progress = progress,
                totalItems = totalItems,
                maxScrollIndex = maxScrollIndex,
                scrollableHeightPx = scrollableHeight
            )
        }

        fun updateProgressFromTouch(touchY: Float, grabOffset: Float) {
            val stats = metrics()
            val newProgress = ((touchY - grabOffset) / stats.scrollableHeightPx).coerceIn(0f, 1f)
            dragProgress = newProgress
            pendingScrollIndex = resolveFastScrollTargetIndex(
                progress = newProgress,
                maxScrollIndex = stats.maxScrollIndex,
                totalItems = stats.totalItems
            )
        }

        LaunchedEffect(Unit) {
            snapshotFlow { pendingScrollIndex }
                .distinctUntilChanged()
                .collectLatest { index ->
                    if (index >= 0) listState.scrollToItem(index)
                }
        }

        LaunchedEffect(listState) {
            snapshotFlow {
                val layoutInfo = listState.layoutInfo
                val representativeSize = representativeItemSizePx(
                    layoutInfo.visibleItemsInfo,
                    representativeSizesScratch,
                    minHeightPx
                )
                listState.firstVisibleItemIndex * representativeSize +
                    listState.firstVisibleItemScrollOffset
            }
                .collect { positionPx ->
                    if (!lastScrollPositionPx.isNaN()) {
                        val deltaPx = positionPx - lastScrollPositionPx
                        if (abs(deltaPx) > 1.5f) {
                            // Keep the wave tied to scroll distance, but calm it down:
                            // one full wave phase takes roughly a screenful-ish scroll,
                            // instead of racing every few list rows.
                            val phaseDelta = (deltaPx / 144f).coerceIn(-0.18f, 0.18f)
                            scrollDrivenPhase = (scrollDrivenPhase + phaseDelta)
                                .positiveModulo(2f * PI.toFloat())
                        }
                    }
                    lastScrollPositionPx = positionPx
                }
        }

        LaunchedEffect(listState, maxHeight, minHeight, isDragging) {
            if (isDragging) return@LaunchedEffect
            snapshotFlow { metrics() }
                .distinctUntilChanged()
                .collectLatest { stats ->
                    if (!synced) {
                        displayedProgress.snapTo(stats.progress)
                        synced = true
                    } else {
                        val handleDeltaPx = abs(stats.progress - displayedProgress.value) * stats.scrollableHeightPx
                        val estimatedStepPx = stats.scrollableHeightPx / stats.maxScrollIndex.coerceAtLeast(1)
                        val shouldSmooth = !listState.isScrollInProgress &&
                            estimatedStepPx >= coarseJumpThresholdPx &&
                            handleDeltaPx >= smoothJumpMinDistancePx
                        if (shouldSmooth) {
                            // Tracking smoothing between coarse list steps, not a UI transition:
                            // a sub-frame-budget tween keeps the handle glued to the list. No
                            // Motion token models a 70ms tracker, so this stays explicit.
                            displayedProgress.animateTo(
                                targetValue = stats.progress,
                                animationSpec = ExpressiveMotion.Effects.fast()
                            )
                        } else {
                            displayedProgress.snapTo(stats.progress)
                        }
                    }
                }
        }

        LaunchedEffect(isDragging, dragProgress) {
            if (isDragging && dragProgress >= 0f) {
                displayedProgress.snapTo(dragProgress)
                synced = true
            }
        }

        val dragTargetIndex = when {
            pendingScrollIndex >= 0 -> pendingScrollIndex
            else -> listState.firstVisibleItemIndex
        }
        val activeDragLabel = if (isDragging && dragLabelProvider != null && dragTargetIndex >= 0) {
            dragLabelProvider(dragTargetIndex)
        } else {
            null
        }
        val showDragLabel = isDragging && !activeDragLabel.isNullOrBlank()

        LaunchedEffect(activeDragLabel) {
            if (!activeDragLabel.isNullOrBlank()) retainedDragLabel = activeDragLabel
        }

        // Date bubble: fades on the effects spring, scales/slides on the menu-open spatial spring.
        val labelAlpha by animateFloatAsState(
            targetValue = if (showDragLabel) 1f else 0f,
            animationSpec = ExpressiveMotion.Effects.reveal(),
            label = "fastScrollLabelAlpha"
        )
        val labelScale by animateFloatAsState(
            targetValue = if (showDragLabel) 1f else 0.82f,
            animationSpec = ExpressiveMotion.Spatial.menuOpen(),
            label = "fastScrollLabelScale"
        )
        val labelSlide by animateDpAsState(
            targetValue = if (showDragLabel) 0.dp else 8.dp,
            animationSpec = ExpressiveMotion.Spatial.menuOpen(),
            label = "fastScrollLabelSlide"
        )
        val indicatorPath = remember { Path() }
        val primaryColor = MaterialTheme.colorScheme.primary
        val trackColor = MaterialTheme.colorScheme.secondaryContainer

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(expandedWidth + paddingEnd)
                    .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isPressed = true
                            try {
                                awaitRelease()
                            } finally {
                                isPressed = false
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    var grabOffset = 0f
                    detectDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            scrollHaptics.perform(HapticPattern.GESTURE_START, hapticsEnabled)
                            lastTickIndex = -1
                            val stats = metrics()
                            val handleY = displayedProgress.value * stats.scrollableHeightPx
                            val onHandle = offset.y in handleY..(handleY + minHeightPx)
                            if (onHandle) {
                                grabOffset = offset.y - handleY
                                dragProgress = displayedProgress.value
                                pendingScrollIndex = listState.firstVisibleItemIndex
                            } else {
                                grabOffset = minHeightPx / 2f
                                updateProgressFromTouch(offset.y, grabOffset)
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            scrollHaptics.perform(HapticPattern.GESTURE_END, hapticsEnabled)
                            dragProgress = -1f
                            pendingScrollIndex = -1
                            lastTickIndex = -1
                        },
                        onDragCancel = {
                            isDragging = false
                            dragProgress = -1f
                            pendingScrollIndex = -1
                            lastTickIndex = -1
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            updateProgressFromTouch(change.position.y, grabOffset)
                            // Tick when the finger's TARGET index moves to a new item.
                            // IMPORTANT: never write pendingScrollIndex here — it is
                            // the async scrollToItem target; overwriting it with the
                            // live position fights the scroll and freezes the label.
                            if (pendingScrollIndex != lastTickIndex) {
                                lastTickIndex = pendingScrollIndex
                                scrollHaptics.perform(HapticPattern.SEGMENT_TICK, hapticsEnabled)
                            }
                        }
                    )
                }
            ) {
                val rightAnchorX = with(density) { expandedWidth.toPx() }
                val trackX = rightAnchorX - with(density) { thickness.toPx() / 2f }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val stats = metrics()
                val displayProgress = if (isDragging && dragProgress >= 0f) dragProgress else displayedProgress.value
                val handleY = displayProgress * stats.scrollableHeightPx
                val handleHeight = minHeight.toPx()
                val trackStroke = thickness.toPx()
                val indicatorWidth = animatedWidth.toPx()
                val gap = trackGap.toPx()
                val currentIndicatorX = rightAnchorX - indicatorWidth

                if (handleY > gap) {
                    drawLine(
                        color = trackColor,
                        start = Offset(trackX, 0f),
                        end = Offset(trackX, handleY - gap),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round
                    )
                }
                if (handleY + handleHeight + gap < size.height) {
                    drawLine(
                        color = trackColor,
                        start = Offset(trackX, handleY + handleHeight + gap),
                        end = Offset(trackX, size.height),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round
                    )
                }

                // Always draw the handle as a stroked path with round caps. When the
                // wave amplitude is zero this renders a clean stadium-shaped handle;
                // as it grows it morphs into the squiggle. Round caps + tapered ends
                // keep the rounded tips fixed so they never get cut off mid-wiggle.
                indicatorPath.reset()
                val waveStrength = 0.26f
                val amplitude = indicatorWidth * waveStrength * squiggleAmount
                indicatorPath.addVerticalSquiggle(
                    centerX = currentIndicatorX + indicatorWidth / 2f,
                    top = handleY + indicatorWidth / 2f,
                    bottom = handleY + handleHeight - indicatorWidth / 2f,
                    amplitude = amplitude,
                    phaseOffset = scrollDrivenPhase
                )
                drawPath(
                    path = indicatorPath,
                    color = primaryColor,
                    style = Stroke(
                        width = indicatorWidth,
                        cap = StrokeCap.Round
                    )
                )
            }

            if (iconAlpha > 0f) {
                Icon(
                    imageVector = Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .offset {
                            val stats = metrics()
                            val displayProgress = if (isDragging && dragProgress >= 0f) dragProgress else displayedProgress.value
                            val handleY = displayProgress * stats.scrollableHeightPx
                            val iconSizePx = with(density) { ExpressiveSizes.IconLarge.toPx() }
                            val paddingEndPx = with(density) { paddingEnd.toPx() }
                            val animatedWidthPx = with(density) { animatedWidth.toPx() }
                            val maxWidthPx = with(density) { (expandedWidth + paddingEnd).toPx() }
                            IntOffset(
                                x = (maxWidthPx - paddingEndPx - (animatedWidthPx / 2f) - (iconSizePx / 2f)).toInt(),
                                y = (handleY + (minHeightPx / 2f) - (iconSizePx / 2f)).toInt()
                            )
                        }
                        .size(ExpressiveSizes.IconLarge)
                        .graphicsLayer {
                            alpha = iconAlpha
                            scaleX = iconAlpha
                            scaleY = iconAlpha
                        }
                )
            }

            }

            val label = activeDragLabel ?: retainedDragLabel
            if (labelAlpha > 0f && !label.isNullOrBlank()) {
                val place = Modifier
                    .offset {
                        val stats = metrics()
                        val displayProgress = if (isDragging && dragProgress >= 0f) dragProgress else displayedProgress.value
                        val handleY = displayProgress * stats.scrollableHeightPx
                        val labelWidthPx = with(density) { dragLabelMaxWidth.toPx() }
                        val labelHeightPx = with(density) { dragLabelMinHeight.toPx() }
                        val labelGapPx = with(density) { dragLabelGap.toPx() }
                        val labelSlidePx = with(density) { labelSlide.toPx() }
                        val paddingEndPx = with(density) { paddingEnd.toPx() }
                        val animatedWidthPx = with(density) { animatedWidth.toPx() }
                        val maxWidthPx = with(density) { constraintsMaxWidth.toPx() }
                        val indicatorX = maxWidthPx - paddingEndPx - animatedWidthPx
                        val x = (indicatorX - labelWidthPx - labelGapPx - labelSlidePx)
                            .coerceAtLeast(0f)
                        val y = (handleY + (minHeightPx / 2f) - (labelHeightPx / 2f))
                            .coerceIn(0f, (maxHeightPx - labelHeightPx).coerceAtLeast(0f))
                        IntOffset(x = x.toInt(), y = y.toInt())
                    }
                    .width(dragLabelMaxWidth)
                    .heightIn(min = dragLabelMinHeight)
                val body: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val glass = glassScope()
                if (glass != null) {
                    val tint = rememberGlassTint(
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer,
                        GLASS_TEXT_CONTRAST
                    )
                    Box(
                        modifier = with(glass) {
                            place
                                .glassShrink { labelAlpha }
                                .glass(20.dp, tint, appearance = GlassAppearance().sizedFor(56.dp))
                        },
                        contentAlignment = Alignment.Center
                    ) { body() }
                } else {
                    Surface(
                        modifier = place.graphicsLayer {
                            alpha = labelAlpha
                            scaleX = labelScale
                            scaleY = labelScale
                        },
                        shape = ExpressiveShapes.DisclosurePanel,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        tonalElevation = 6.dp,
                        shadowElevation = 0.dp
                    ) { body() }
                }
            }
        }
    }
}

private fun Path.addVerticalSquiggle(
    centerX: Float,
    top: Float,
    bottom: Float,
    amplitude: Float,
    phaseOffset: Float
) {
    val safeTop = top.coerceAtMost(bottom)
    val safeBottom = bottom.coerceAtLeast(top)
    val height = (safeBottom - safeTop).coerceAtLeast(1f)
    val waveLength = (height / 2.1f).coerceAtLeast(18f)
    // Fraction of the handle over which the wave fades in/out at each end. This
    // pins the start and end points to centerX so the round caps stay fixed and
    // the rounded ends never get clipped while the middle still squiggles.
    val edge = 0.2f
    moveTo(centerX, safeTop)

    var y = safeTop
    while (y <= safeBottom) {
        val t = (y - safeTop) / height
        val envelope = when {
            t < edge -> smoothStep(t / edge)
            t > 1f - edge -> smoothStep((1f - t) / edge)
            else -> 1f
        }
        val phase = ((y - safeTop) / waveLength) * (2f * PI.toFloat()) + phaseOffset
        val x = centerX + sin(phase.toDouble()).toFloat() * amplitude * envelope
        lineTo(x, y)
        y += 3.5f
    }
    lineTo(centerX, safeBottom)
}

private fun smoothStep(x: Float): Float {
    val clamped = x.coerceIn(0f, 1f)
    return clamped * clamped * (3f - 2f * clamped)
}

private fun Float.positiveModulo(modulus: Float): Float {
    if (modulus == 0f) return 0f
    val value = this % modulus
    return if (value < 0f) value + modulus else value
}

private fun resolveFastScrollTargetIndex(
    progress: Float,
    maxScrollIndex: Int,
    totalItems: Int
): Int {
    if (totalItems <= 1) return 0
    val lastIndex = totalItems - 1
    if (progress >= 1f) return lastIndex
    return (progress.coerceIn(0f, 1f) * maxScrollIndex.coerceAtLeast(1))
        .roundToInt()
        .coerceIn(0, lastIndex)
}

/**
 * Computes a representative (upper-median) item size in px from the currently
 * visible list items, reusing [scratch] to avoid allocating intermediate lists.
 *
 * Mirrors the previous `map { it.size }.filter { >0 }.sorted().getOrNull(size/2)`
 * behaviour but with zero list allocations.
 */
private fun representativeItemSizePx(
    visibleItems: List<LazyListItemInfo>,
    scratch: IntArray,
    fallback: Float
): Float {
    if (visibleItems.isEmpty()) return fallback
    val cap = minOf(visibleItems.size, scratch.size)
    var n = 0
    for (i in 0 until cap) {
        val s = visibleItems[i].size
        if (s > 0) scratch[n++] = s
    }
    if (n == 0) return fallback
    scratch.sort(0, n)
    return scratch[n / 2].toFloat()
}

fun fastScrollGlyph(value: String?): String? {
    val leadingChar = value
        .orEmpty()
        .trim()
        .firstOrNull { it.isLetterOrDigit() }
        ?: return null

    return if (leadingChar.isDigit()) "#" else leadingChar.uppercaseChar().toString()
}
