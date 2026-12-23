package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.glassScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.AppDropdownMenu
import com.materialchat.ui.screens.chat.ContextWindowLevel
import com.materialchat.ui.screens.chat.ContextWindowUsage
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.ExpressiveMotion
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ContextWindowIndicator(
    usage: ContextWindowUsage,
    modifier: Modifier = Modifier
) {
    val indicatorColors = contextIndicatorColors(usage.level)
    val label = ContextWindowLabels.tokenLabel(usage.usedTokens, usage.maxTokens)
    val detail = ContextWindowLabels.detailLabel(usage.modelName, usage.maxTokens, usage.isApproximate)
    var expanded by remember { mutableStateOf(false) }
    val haptics = rememberHapticFeedback()

    Box(modifier = modifier) {
        val onOpen = {
            haptics.perform(HapticPattern.CLICK)
            expanded = true
        }
        val description = Modifier.semantics { contentDescription = "Context window usage, tap for details" }
        val ring: @Composable () -> Unit = {
            WavyContextRing(
                // No known window yet means nothing has been used: draw an empty ring rather
                // than a stub arc that reads as a stalled spinner.
                progress = usage.fractionUsed ?: 0f,
                progressColor = indicatorColors.progress,
                trackColor = indicatorColors.content.copy(alpha = 0.30f),
                modifier = Modifier.size(28.dp)
            )
        }
        val glass = glassScope()
        glass?.GlassButton(
            onClick = onOpen,
            containerColor = indicatorColors.container,
            contentColor = indicatorColors.content,
            modifier = description
        ) { ring() }
        // onClick on the Surface itself: the ripple follows the circle instead of a square.
        if (glass == null) Surface(
            onClick = onOpen,
            shape = CircleShape,
            color = indicatorColors.container,
            contentColor = indicatorColors.content,
            tonalElevation = 1.dp,
            modifier = Modifier.size(48.dp).then(description)
        ) {
            Box(contentAlignment = Alignment.Center) { ring() }
        }

        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            // Fixed width: the popup sits against the screen's end edge, and a width that
            // depended on leftover space let the token label wrap to one glyph per line.
            Column(
                modifier = Modifier
                    .width(ContextWindowLabels.MenuWidth)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Context window",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WavyContextRing(
                        progress = usage.fractionUsed ?: 0f,
                        progressColor = indicatorColors.progress,
                        trackColor = indicatorColors.content.copy(alpha = 0.16f),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // Always one line; ContextWindowLabels bounds its length so it fits the
                    // fixed menu width without ellipsis.
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible
                    )
                }
                // Deliberate multi-line block: wraps at word boundaries, never letter-stacks.
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WavyContextRing(
    progress: Float,
    progressColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = ExpressiveMotion.Spatial.default(),
        label = "contextWindowProgress"
    )
    // Reuse a single Path across frames — wavyArcPath otherwise allocates one per draw.
    val path = remember { Path() }

    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.16f
        val radius = (size.minDimension - strokeWidth) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawArc(
            color = trackColor,
            startAngle = RING_START_DEGREES,
            sweepAngle = RING_SWEEP_DEGREES,
            useCenter = false,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
        // Nothing used: a zero-length arc with round caps would still leave a dot on the ring.
        if (animatedProgress <= 0f) return@Canvas
        drawPath(
            path = wavyArcPath(
                path = path,
                center = center,
                radius = radius,
                // Fills the track from its own start; it used to start at the top and run
                // through the gap at the bottom as the window filled up.
                startDegrees = RING_START_DEGREES,
                sweepDegrees = RING_SWEEP_DEGREES * animatedProgress,
                waveAmplitude = strokeWidth * 0.24f
            ),
            color = progressColor,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/** The ring is open at the bottom: it starts lower left and ends lower right. */
private const val RING_START_DEGREES = 128f
private const val RING_SWEEP_DEGREES = 284f

private fun wavyArcPath(
    path: Path,
    center: Offset,
    radius: Float,
    startDegrees: Float,
    sweepDegrees: Float,
    waveAmplitude: Float
): Path {
    path.rewind()
    val steps = 36
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val angle = Math.toRadians((startDegrees + sweepDegrees * t).toDouble())
        val wave = sin(t * PI * 5.0).toFloat() * waveAmplitude
        val r = radius + wave
        val point = Offset(
            x = center.x + cos(angle).toFloat() * r,
            y = center.y + sin(angle).toFloat() * r
        )
        if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    return path
}

@Composable
private fun contextIndicatorColors(level: ContextWindowLevel): ContextIndicatorColors {
    val colors = MaterialTheme.colorScheme
    return when (level) {
        ContextWindowLevel.Critical -> ContextIndicatorColors(
            container = colors.errorContainer,
            content = colors.onErrorContainer,
            progress = colors.error
        )
        ContextWindowLevel.High -> ContextIndicatorColors(
            container = colors.tertiaryContainer,
            content = colors.onTertiaryContainer,
            progress = colors.tertiary
        )
        ContextWindowLevel.Filling -> ContextIndicatorColors(
            container = colors.secondaryContainer,
            content = colors.onSecondaryContainer,
            progress = colors.secondary
        )
        ContextWindowLevel.Calm,
        ContextWindowLevel.Unknown -> ContextIndicatorColors(
            container = colors.surfaceContainerHigh,
            content = colors.onSurfaceVariant,
            progress = colors.primary
        )
    }
}

private data class ContextIndicatorColors(
    val container: Color,
    val content: Color,
    val progress: Color
)

/**
 * Pure label policy for the context-window popup, kept out of the composable so the
 * width contract is unit-testable on the JVM.
 *
 * [tokenLabel] is at most [MaxTokenLabelLength] characters, which comfortably fits one
 * line of bodyMedium next to the 24dp ring inside [MenuWidth]; the composable lays it
 * out with `softWrap = false` so it can never letter-stack.
 */
internal object ContextWindowLabels {
    /** Fixed popup content width; not derived from leftover anchor space. */
    val MenuWidth: Dp = 232.dp

    /** "~999.9M / 999.9M" is the longest shape [tokenLabel] produces. */
    const val MaxTokenLabelLength = 16

    fun tokenLabel(usedTokens: Int, maxTokens: Int?): String {
        val used = compactTokenCount(usedTokens)
        val max = maxTokens?.let { compactTokenCount(it) }
        return if (max != null) "~$used / $max" else "~$used used"
    }

    fun detailLabel(modelName: String, maxTokens: Int?, isApproximate: Boolean): String {
        val model = modelName.takeIf { it.isNotBlank() } ?: "selected model"
        val suffix = if (isApproximate) "Approximate" else "Reported"
        return if (maxTokens == null) {
            "$suffix token estimate for $model. Model limit unknown."
        } else {
            "$suffix chat context used for $model."
        }
    }

    fun compactTokenCount(tokens: Int): String {
        val safe = tokens.coerceAtLeast(0)
        return when {
            safe >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", safe / 1_000_000_000f)
            safe >= 1_000_000 -> String.format(Locale.US, "%.1fM", safe / 1_000_000f)
            safe >= 10_000 -> "${safe / 1_000}K"
            safe >= 1_000 -> String.format(Locale.US, "%.1fK", safe / 1_000f)
            else -> safe.toString()
        }
    }
}
