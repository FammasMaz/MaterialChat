package com.materialchat.ui.components

import androidx.compose.foundation.shape.CircleShape
import com.materialchat.ui.glass.glassSheen
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.glassScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.materialchat.ui.screens.conversations.EmptyStateAccent
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.MaterialChatExpressiveTitleFontFamily
import com.materialchat.ui.theme.MaterialChatMotion

@Composable
fun ExpressiveScreenBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        AmbientGradientField()
        content()
    }
}

@Composable
private fun AmbientGradientField(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val secondary = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)
    val tertiary = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f)
    // Brushes depend only on theme colors (which change rarely), so remember
    // them instead of rebuilding 3 RadialGradient shaders + 3 color lists on
    // every draw pass. The gradient center/radius resolve from draw bounds.
    val primaryBrush = remember(primary) {
        Brush.radialGradient(listOf(primary, Color.Transparent))
    }
    val secondaryBrush = remember(secondary) {
        Brush.radialGradient(listOf(secondary, Color.Transparent))
    }
    val tertiaryBrush = remember(tertiary) {
        Brush.radialGradient(listOf(tertiary, Color.Transparent))
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        drawOval(
            brush = primaryBrush,
            topLeft = Offset(size.width * 0.52f, -size.height * 0.18f),
            size = Size(size.width * 0.72f, size.height * 0.38f)
        )
        drawOval(
            brush = secondaryBrush,
            topLeft = Offset(-size.width * 0.24f, size.height * 0.12f),
            size = Size(size.width * 0.66f, size.height * 0.34f)
        )
        drawOval(
            brush = tertiaryBrush,
            topLeft = Offset(size.width * 0.24f, size.height * 0.74f),
            size = Size(size.width * 0.84f, size.height * 0.34f)
        )
    }
}

/**
 * Keeps content clear of a side navigation bar and the camera cutout, both only there on a phone
 * held sideways. The bodies of the screens only take the top inset from their
 * Scaffold, and the top bars already do this themselves.
 */
@Composable
internal fun Modifier.sideInsetsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

@Composable
fun ExpressiveContentSurface(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .padding(padding)
            .sideInsetsPadding(),
        // Same 28 dp top contour as the home list and the settings content surface.
        shape = ExpressiveShapes.ScreenContainer,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        content = content
    )
}

/**
 * The one top-bar title: headline-small in the expressive title face, bold, with an optional
 * one-line subtitle, scaling toward its start edge as [collapsedFraction] goes 0 -> 1.
 *
 * Top-bar rule (W7 orchestrator ruling; W6 audit #11 / seam note; pinned at the source level by
 * `HomeSettingsTopBarRuleTest`):
 * - **Home and Settings only** draw a large bar: `LargeTopAppBar` (or Home's own masthead) with
 *   `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()`, passing the behaviour's
 *   `state.collapsedFraction` here so the title shrinks as the bar collapses.
 * - **Every pushed screen** (model assignments, interaction settings, on-device models,
 *   workflows, builder, execution, insights, canvas, explore, chat, arena, bookmarks, memories,
 *   personas, mind map, search) draws a small `TopAppBar` with this title start-aligned and
 *   `collapsedFraction` left at 0. No `MediumTopAppBar`, no `CenterAlignedTopAppBar`.
 *
 * @param title The screen title; one line, ellipsised ([maxLines]).
 * @param subtitle Optional one-line secondary label under the title (a count, a model name).
 * @param collapsedFraction The large bar's collapse progress (0 = expanded); 0 on small bars.
 * @param maxLines Title line cap.
 */
@Composable
fun ExpressiveTopBarTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    collapsedFraction: Float = 0f,
    maxLines: Int = 1
) {
    val fraction = collapsedFraction.coerceIn(0f, 1f)
    val scale by animateFloatAsState(
        targetValue = 1f - 0.12f * fraction,
        animationSpec = ExpressiveMotion.Spatial.container(),
        label = "expressiveTopBarTitleScale"
    )
    // W6: the collapse scale pivots on the title's START edge, which is the right edge under
    // RTL (same defect the home masthead had, ConversationsScreen.kt:499). Pure function so the
    // JVM test can pin both directions.
    val origin = expressiveTitleTransformOrigin(LocalLayoutDirection.current)
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            transformOrigin = origin
        },
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = MaterialChatExpressiveTitleFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Pivot for [ExpressiveTopBarTitle]'s collapse scale: the title's start edge at mid height,
 * so the text shrinks toward the edge it is anchored to in both layout directions.
 */
internal fun expressiveTitleTransformOrigin(direction: LayoutDirection): TransformOrigin =
    TransformOrigin(pivotFractionX = if (direction == LayoutDirection.Rtl) 1f else 0f, pivotFractionY = 0.5f)

@Composable
fun ExpressiveFilledIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = onClick,
            containerColor = containerColor,
            contentColor = contentColor,
            modifier = modifier,
            enabled = enabled
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) contentColor else contentColor.copy(alpha = MaterialChatMotion.Alphas.Disabled)
            )
        }
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.9f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "expressiveIconButtonScale"
    )
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .glassSheen(CircleShape, interactionSource),
        interactionSource = interactionSource,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            // Decision (W5 theme, audit F15): disabled content stays at the M3 disabled alpha
            // (0.38, MaterialChatMotion.Alphas.Disabled), ungated. WCAG 1.4.3 exempts inactive
            // controls from the contrast minimum, and 0.38 is what every stock M3 disabled
            // control in the app draws; gating it would mean a disabled icon reading as enabled.
            disabledContainerColor = containerColor.copy(alpha = 0.42f),
            disabledContentColor = contentColor.copy(alpha = MaterialChatMotion.Alphas.Disabled)
        )
    ) {
        Icon(icon, contentDescription = contentDescription)
    }
}

@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ExpressiveCardSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "expressiveCardScale"
    )
    val color by animateColorAsState(
        targetValue = if (pressed) MaterialTheme.colorScheme.surfaceContainerHigh else containerColor,
        animationSpec = ExpressiveMotion.Press.Tint,
        label = "expressiveCardColor"
    )
    ElevatedCard(
        onClick = onClick,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .glassSheen(ExpressiveShapes.Card, interactionSource),
        shape = ExpressiveShapes.Card,
        colors = CardDefaults.elevatedCardColors(containerColor = color),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
        interactionSource = interactionSource
    ) {
        content()
    }
}

/**
 * Empty state for every secondary screen (bookmarks, memories, workflows, generated images,
 * the leaderboard): a leading tile, `headlineSmall` Bold headline, `bodyMedium` supporting
 * line and one optional action, on [ExpressiveShapes.Card] with 24dp padding, the same card,
 * type pair and padding as the chat empty state and [ErrorContent] (W4 audit F11). The home
 * list keeps its own hero (`HomeEmptyState`) but shares the type pair.
 *
 * [accent] picks the tile pair: `primaryContainer` / `onPrimaryContainer` or
 * `secondaryContainer` / `onSecondaryContainer`, both gated role pairs.
 */
@Composable
fun ExpressiveEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    accent: EmptyStateAccent = EmptyStateAccent.Primary
) {
    val scheme = MaterialTheme.colorScheme
    val (tileColor, tileContentColor) = when (accent) {
        EmptyStateAccent.Primary -> scheme.primaryContainer to scheme.onPrimaryContainer
        EmptyStateAccent.Secondary -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
    ExpressiveStateCard(
        icon = icon,
        tileColor = tileColor,
        tileContentColor = tileContentColor,
        title = title,
        message = message,
        modifier = modifier,
        actions = if (actionText != null && onAction != null) {
            { ExpressiveButton(onClick = onAction, text = actionText, style = ExpressiveButtonStyle.FilledTonal) }
        } else {
            null
        }
    )
}

@Composable
fun ExpressiveListItemContainer(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp),
        // Same 24 dp row shape as the home conversation rows.
        shape = CustomShapes.ConversationItem,
        color = containerColor,
        tonalElevation = 1.dp,
        content = content
    )
}
