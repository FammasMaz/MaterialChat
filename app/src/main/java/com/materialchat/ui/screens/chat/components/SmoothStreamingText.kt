package com.materialchat.ui.screens.chat.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.CanvasArtifact
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.MarkdownText
import com.materialchat.ui.components.rememberHapticFeedback
import kotlinx.coroutines.delay

/**
 * Streaming text composable optimized for long responses without looking raw.
 *
 * While streaming, text is revealed from a tiny local buffer instead of showing
 * each provider/Room update immediately. This smooths uneven chunks while still
 * rendering Markdown during the reveal and full Markdown after completion.
 */
@Composable
fun SmoothStreamingText(
    rawText: String,
    isStreaming: Boolean,
    textColor: Color,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    hapticsEnabled: Boolean = true,
    onOpenCanvas: ((CanvasArtifact) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRevealingChange: (Boolean) -> Unit = {}
) {
    val haptics = rememberHapticFeedback()
    val latestRawText by rememberUpdatedState(rawText)
    // Survives the bubble scrolling out of the LazyColumn (item saveable state), so a bubble
    // that re-enters mid-stream resumes the reveal where it was instead of replaying from "".
    var revealedChars by rememberSaveable { mutableIntStateOf(0) }
    var visibleText by remember { mutableStateOf(initialRevealText(rawText, isStreaming, revealedChars)) }
    var lastTickHapticMillis by remember { mutableLongStateOf(0L) }

    // Also keyed on the text once the stream is over: text saved after the finished flag found
    // no loop running, so it was never shown and the reply looked unfinished for good.
    LaunchedEffect(isStreaming, if (isStreaming) null else rawText) {
        var lastStepAt = android.os.SystemClock.elapsedRealtime()
        while (isStreaming || visibleText != latestRawText) {
            val target = latestRawText
            val now = android.os.SystemClock.elapsedRealtime()
            val stepsDue = revealStepsDue(now - lastStepAt, visibleText.length)
            lastStepAt = now
            when {
                target.isEmpty() -> visibleText = ""
                visibleText.length > target.length || !target.startsWith(visibleText) -> {
                    // A finished reply that was replaced is simply shown, not typed out again.
                    visibleText = if (isStreaming) target.commonPrefixWith(visibleText) else target
                }
                visibleText.length < target.length -> {
                    val previousLength = visibleText.length
                    val nextEnd = target.nextSmoothStreamingRevealEnd(previousLength, stepsDue)
                    if (nextEnd > previousLength) {
                        visibleText = target.substring(0, nextEnd)
                        // The tick follows the words, not the frames: one tick per word boundary
                        // the reveal crosses. A reveal step is 5-24 characters, so ticking per
                        // step was up to ~55 vibrator IPC calls a second; ticking per word keeps
                        // the word-by-word feel at a fraction of that, with a small floor so a
                        // catch-up burst after a stall cannot machine-gun the vibrator.
                        if (target.crossedWordBoundary(previousLength, nextEnd) &&
                            (lastTickHapticMillis == 0L ||
                                android.os.SystemClock.elapsedRealtime() - lastTickHapticMillis >=
                                TICK_HAPTIC_MIN_INTERVAL_MS)
                        ) {
                            lastTickHapticMillis = android.os.SystemClock.elapsedRealtime()
                            haptics.perform(HapticPattern.CONTENT_TICK, hapticsEnabled)
                        }
                    }
                }
            }
            revealedChars = visibleText.length
            delay(
                if (visibleText == target) STREAMING_IDLE_POLL_MS else revealStepMs(visibleText.length)
            )
        }
    }

    val revealInProgress = isStreaming || visibleText != rawText
    val shownText = if (revealInProgress) visibleText else rawText
    val currentOnRevealingChange by rememberUpdatedState(onRevealingChange)
    DisposableEffect(revealInProgress) {
        currentOnRevealingChange(revealInProgress)
        onDispose { currentOnRevealingChange(false) }
    }
    Column(modifier = modifier) {
        // One call for both states. With a separate call for the finished reply, the whole
        // message was thrown away and built again when the stream ended: equations reloaded,
        // sideways-scrolled tables and code jumped back to the start.
        if (shownText.isNotBlank()) {
            MarkdownText(
                markdown = shownText,
                textColor = textColor,
                style = style,
                isStreaming = revealInProgress,
                fillWidth = false,
                onOpenCanvas = onOpenCanvas
            )
        }
    }
}

/**
 * Smooth streaming text for thinking/reasoning content.
 */
@Composable
fun SmoothStreamingThinkingText(
    rawText: String,
    isStreaming: Boolean,
    textColor: Color,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    hapticsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticFeedback()
    val latestRawText by rememberUpdatedState(rawText)
    // Survives the bubble scrolling out of the LazyColumn (item saveable state), so a bubble
    // that re-enters mid-stream resumes the reveal where it was instead of replaying from "".
    var revealedChars by rememberSaveable { mutableIntStateOf(0) }
    var visibleText by remember { mutableStateOf(initialRevealText(rawText, isStreaming, revealedChars)) }
    var lastTickHapticMillis by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isStreaming, if (isStreaming) null else rawText) {
        while (isStreaming || visibleText != latestRawText) {
            val target = latestRawText
            when {
                target.isEmpty() -> visibleText = ""
                visibleText.length > target.length || !target.startsWith(visibleText) -> {
                    visibleText = if (isStreaming) target.commonPrefixWith(visibleText) else target
                }
                visibleText.length < target.length -> {
                    val previousLength = visibleText.length
                    val nextEnd = target.nextSmoothStreamingRevealEnd(previousLength)
                    if (nextEnd > previousLength) {
                        visibleText = target.substring(0, nextEnd)
                        // Same word-by-word rhythm as the answer text.
                        if (target.crossedWordBoundary(previousLength, nextEnd) &&
                            (lastTickHapticMillis == 0L ||
                                android.os.SystemClock.elapsedRealtime() - lastTickHapticMillis >=
                                TICK_HAPTIC_MIN_INTERVAL_MS)
                        ) {
                            lastTickHapticMillis = android.os.SystemClock.elapsedRealtime()
                            haptics.perform(HapticPattern.THINKING_TICK, hapticsEnabled)
                        }
                    }
                }
            }
            revealedChars = visibleText.length
            delay(if (visibleText == target) STREAMING_IDLE_POLL_MS else THINKING_TEXT_FRAME_MS)
        }
    }

    Text(
        text = visibleText,
        style = style,
        color = textColor,
        modifier = modifier
    )
}

/**
 * The "more is coming" mark at the end of a streaming reply: the stock M3 Expressive
 * [LoadingIndicator] (morphing polygons) at an inline size, in the primary colour.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StreamingTailIndicator(color: Color, modifier: Modifier = Modifier) {
    LoadingIndicator(
        modifier = modifier
            .padding(top = 4.dp)
            .size(STREAMING_TAIL_INDICATOR_SIZE)
            .testTag(STREAMING_TAIL_INDICATOR_TAG),
        color = color
    )
}

/**
 * Where a (re)composed reveal starts. A fresh stream starts empty and reveals word by word. A
 * bubble re-entering composition mid-stream (scrolled back into view) resumes from the length
 * it had already revealed: restarting from "" collapsed the reply to nothing and replayed it,
 * which read as the stream cutting off.
 */
internal fun initialRevealText(rawText: String, isStreaming: Boolean, revealedChars: Int): String =
    if (!isStreaming) rawText else rawText.take(revealedChars.coerceIn(0, rawText.length))

/** How long one reveal step lasts when [shownChars] are already on screen. */
private fun revealStepMs(shownChars: Int): Long =
    if (shownChars > LONG_REPLY_CHARS) STREAMING_TEXT_FRAME_MS * 2 else STREAMING_TEXT_FRAME_MS

/**
 * How many steps to show at once, [elapsedMs] after the last one. More than one only when a
 * step took longer than planned: a slow phone then shows bigger pieces instead of typing on for
 * seconds after the reply is finished.
 */
internal fun revealStepsDue(elapsedMs: Long, shownChars: Int): Int =
    (elapsedMs / revealStepMs(shownChars)).coerceIn(1L, MAX_REVEAL_STEPS_AT_ONCE).toInt()

private fun String.nextSmoothStreamingRevealEnd(startIndex: Int, stepsDue: Int = 1): Int {
    if (isEmpty()) return 0
    val start = startIndex.coerceIn(0, length)
    if (start >= length) return length

    val remaining = length - start
    val base = when {
        remaining > 280 -> 24
        remaining > 120 -> 16
        remaining > 48 -> 10
        else -> 5
    }
    // Long replies reveal the same amount per second in half as many, twice as large steps:
    // each step lays the text out again, and that cost grows with the length.
    val step = (if (start > LONG_REPLY_CHARS) base * 2 else base) * stepsDue
    var end = (start + step).coerceAtMost(length)

    // If we are very close to a natural boundary, include it so words do not
    // appear as visibly chopped fragments.
    while (end < length && end - start < step + 6 && !this[end - 1].isWhitespace()) {
        val char = this[end]
        if (char.isWhitespace() || char in NATURAL_STREAMING_BOUNDARIES) {
            end++
            break
        }
        end++
    }

    return end.coerceAtLeast((start + 1).coerceAtMost(length))
}

/**
 * True when the slice `[from, to)` contains a word boundary, i.e. the reveal just finished a
 * word. Drives the streaming haptic rhythm so the phone ticks with the words.
 */
internal fun String.crossedWordBoundary(from: Int, to: Int): Boolean {
    if (to <= from) return false
    for (index in from until to.coerceAtMost(length)) {
        val char = this[index]
        if (char.isWhitespace() || char in NATURAL_STREAMING_BOUNDARIES) return true
    }
    return false
}

private val NATURAL_STREAMING_BOUNDARIES = setOf('.', ',', ';', ':', '!', '?', ')', ']', '}')
/** Test tag on the streaming reply's trailing M3 Expressive loading indicator. */
internal const val STREAMING_TAIL_INDICATOR_TAG = "streaming-tail-indicator"
private val STREAMING_TAIL_INDICATOR_SIZE = 28.dp
private const val STREAMING_TEXT_FRAME_MS = 18L
private const val MAX_REVEAL_STEPS_AT_ONCE = 8L
/** Replies longer than this reveal in fewer, larger steps. */
private const val LONG_REPLY_CHARS = 4_000
private const val THINKING_TEXT_FRAME_MS = 28L
/** Longer idle poll while waiting for more tokens — fewer wakeups, same reveal latency. */
private const val STREAMING_IDLE_POLL_MS = 48L
/**
 * Streaming haptics tick with the words. The floor only exists to keep a catch-up burst (a
 * stalled stream arriving all at once) from firing dozens of vibrator calls in a few frames.
 */
internal const val TICK_HAPTIC_MIN_INTERVAL_MS = 40L
