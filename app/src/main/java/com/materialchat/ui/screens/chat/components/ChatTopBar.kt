package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.glassReachOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import com.materialchat.ui.glass.glassContentAlpha
import com.materialchat.ui.glass.glassUnrolled
import com.materialchat.ui.glass.glassGrown
import com.materialchat.ui.glass.glassPourSpec
import com.materialchat.ui.glass.glassPiece
import com.materialchat.ui.glass.GlassNeighbours
import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.glass.GlassAppearance
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.glassScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.EnterExitState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.AiModel
import com.materialchat.ui.components.AppDropdownMenu
import com.materialchat.ui.components.ExpressiveFilledIconButton
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import com.materialchat.ui.screens.chat.ContextWindowUsage
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.MaterialChatExpressiveTitleFontFamily
import com.materialchat.ui.theme.readableMutedOn
import com.materialchat.ui.util.ModelNameParser
import kotlin.math.roundToInt

/**
 * The chat masthead.
 *
 * The conversation title is the subject of the screen, so when the header is expanded it sits on
 * its own line at headline scale under the control row, with the model and the conversation's
 * status (temporary, archived, context pressure, branches) as a row of chips beneath it. When the
 * user scrolls toward newer messages the masthead folds: the title springs up into the control
 * row at title scale and the chips fold away, leaving a compact bar. Scrolling back toward older
 * messages, or tapping the compact title, unfolds it again. Collapse thresholds live in
 * [ChatHeaderCollapseMachine]; the chip set in [resolveChatHeaderBadges].
 *
 * While a reply streams, a small pulse strip (the assistant's waveform idea at header scale) and
 * the working indicator's wording appear under the chips, or beside the compact title when folded.
 *
 * All motion uses the app's M3 Expressive springs: disclosure springs for the fold, the title
 * reveal spring for a freshly named chat, effects springs for colour.
 *
 * @param headerScrollState Scroll-driven fold state from [rememberChatHeaderScrollState]; null
 *   keeps the header permanently expanded.
 * @param canChangeMemory Offers to turn memory off, or on again, in the menu.
 * The header has no container of its own: the screen draws the colour behind it, and the page alone
 * once it is folded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatTopBar(
    title: String,
    icon: String? = null,
    isEphemeral: Boolean = false,
    isMemoryOff: Boolean = false,
    isArchived: Boolean = false,
    modelName: String,
    providerName: String,
    isStreaming: Boolean,
    availableModels: List<AiModel>,
    isLoadingModels: Boolean,
    showModel: Boolean = true,
    beautifulModelNamesEnabled: Boolean = false,
    hasBranches: Boolean = false,
    contextWindowUsage: ContextWindowUsage = ContextWindowUsage(),
    onNavigateBack: () -> Unit,
    onExportClick: () -> Unit,
    onModelSelected: (AiModel) -> Unit,
    onLoadModels: () -> Unit,
    onMindMapClick: () -> Unit = {},
    canChangeMemory: Boolean = false,
    onMemoryOffChange: (Boolean) -> Unit = {},
    headerScrollState: ChatHeaderScrollState? = null
) {
    val haptics = rememberHapticFeedback()
    val scheme = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    val isCollapsed = headerScrollState?.isCollapsed ?: false

    // Title reveal when the model names a fresh conversation.
    var previousTitle by remember { mutableStateOf(title) }
    val revealProgress = remember { Animatable(1f) }
    LaunchedEffect(title) {
        if (shouldRevealTitle(previous = previousTitle, next = title)) {
            revealProgress.snapTo(0f)
            revealProgress.animateTo(
                targetValue = 1f,
                // Slow spatial token: the title is a screen-level element being revealed.
                animationSpec = ExpressiveMotion.Spatial.screenSlide()
            )
        } else {
            revealProgress.snapTo(1f)
        }
        previousTitle = title
    }
    val shownTitle = revealedTitle(title, revealProgress.value)
    val titleAlpha = (revealProgress.value * 5f).coerceIn(0f, 1f)
    // Typography emphasis across the fold: the expressive display face eases from Bold on the
    // masthead to SemiBold in the compact row (and back) on the spatial spring. Upright only.
    val titleWeight by animateIntAsState(
        targetValue = if (isCollapsed) 600 else 700,
        animationSpec = ExpressiveMotion.Spatial.default(),
        label = "chatTitleWeight"
    )
    val titleFontWeight = FontWeight(titleWeight)

    val glass = glassScope()
    // The page's own colour would hide the buttons once the header is folded into the page.
    val buttonColor by animateColorAsState(
        targetValue = if (!isCollapsed) scheme.surfaceContainerLow
        else if (glass == null) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest,
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "chatHeaderButton"
    )
    val contentColor = if (isEphemeral) scheme.onTertiaryContainer else scheme.onSurface
    // Muted text on the ephemeral tertiary bar is resolved against that fill, never an on* role at alpha.
    val mutedColor = if (isEphemeral) scheme.readableMutedOn(scheme.tertiaryContainer) else scheme.onSurfaceVariant
    val badges = resolveChatHeaderBadges(
        isEphemeral = isEphemeral,
        isArchived = isArchived,
        hasBranches = hasBranches,
        contextLevel = contextWindowUsage.level,
        isMemoryOff = isMemoryOff
    )
    val streamingLabel = chatHeaderStreamingLabel(isStreaming)

    val cover by animateFloatAsState(
        targetValue = if (isCollapsed) 0f else 1f,
        animationSpec = ExpressiveMotion.Effects.reveal(),
        label = "chatHeaderCover"
    )
    Surface(
        color = Color.Transparent,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
        ) {
            // Control row: back, compact title (folded only), context ring, overflow.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = if (glass != null) 12.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The back button and the title. A glass title comes out of the button and goes back into it.
                val backAndTitle = remember { GlassNeighbours(2) }
                val onBack = { haptics.perform(HapticPattern.CLICK); onNavigateBack() }
                if (glass != null) {
                    glass.GlassButton(
                        onClick = onBack,
                        containerColor = buttonColor,
                        contentColor = contentColor,
                        neighbours = backAndTitle,
                        place = 0
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                } else {
                    ExpressiveFilledIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        containerColor = buttonColor,
                        contentColor = contentColor
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isCollapsed,
                        enter = fadeIn(ExpressiveMotion.Effects.reveal()) + if (glass != null) EnterTransition.None else
                            slideInVertically(ExpressiveMotion.Spatial.expand<IntOffset>()) { it / 2 },
                        exit = fadeOut(ExpressiveMotion.Effects.reveal()) + if (glass != null) ExitTransition.None else
                            slideOutVertically(ExpressiveMotion.Spatial.collapse<IntOffset>()) { it / 2 }
                    ) {
                        val shown = transition.animateFloat(
                            transitionSpec = { glassPourSpec(out = targetState == EnterExitState.Visible) },
                            label = "chatTitlePillShown"
                        ) { if (it == EnterExitState.Visible) 1f else 0f }
                        val pill = if (glass == null) Modifier.fillMaxWidth() else with(glass) {
                            Modifier
                                .padding(horizontal = 8.dp)
                                .offset { IntOffset(((shown.value - 1f) * 56.dp.toPx()).roundToInt(), 0) }
                                .glassShrink(aboutEachCenter = true) { glassGrown(shown.value) }
                                .glassPiece(
                                    neighbours = backAndTitle,
                                    index = 1,
                                    glass = Modifier.glass(
                                        cornerRadius = 24.dp,
                                        tint = rememberGlassTint(
                                            if (isEphemeral) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                                            contentColor,
                                            GLASS_TEXT_CONTRAST
                                        ),
                                        group = backAndTitle.group,
                                        appearance = GlassAppearance().sizedFor(48.dp),
                                        mergeRadius = glassReachOut(shown.value)
                                    ),
                                    contentStays = true
                                ) { end ->
                                    val rest = (backAndTitle.pieces[1].size.width - 48.dp.toPx()).coerceAtLeast(0f)
                                    if (end) -rest * (1f - glassUnrolled(shown.value)) else 0f
                                }
                                .graphicsLayer { alpha = glassContentAlpha(shown.value) }
                        }
                        Row(
                            modifier = pill
                                .clip(CustomShapes.Pill)
                                .clickable(role = Role.Button) {
                                    haptics.perform(HapticPattern.CLICK)
                                    headerScrollState?.reset(collapsed = false)
                                }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = if (glass != null) 16.dp else 8.dp)
                                .semantics { contentDescription = "$title. Tap to expand header" },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedVisibility(visible = isStreaming) {
                                ChatHeaderPulse(
                                    color = scheme.primary,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                            if (icon != null) {
                                Text(text = icon, style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = shownTitle,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MaterialChatExpressiveTitleFontFamily,
                                    fontWeight = titleFontWeight
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.alpha(titleAlpha)
                            )
                        }
                    }
                }
                ContextWindowIndicator(
                    usage = contextWindowUsage,
                    modifier = Modifier.padding(end = if (glass != null) 8.dp else 2.dp)
                )
                Box {
                    ExpressiveFilledIconButton(
                        onClick = { haptics.perform(HapticPattern.CLICK); showMenu = true },
                        icon = Icons.Filled.MoreVert,
                        contentDescription = "More options",
                        containerColor = buttonColor,
                        contentColor = if (isEphemeral) scheme.onTertiaryContainer else scheme.onSurfaceVariant
                    )
                    AppDropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Export") },
                            onClick = {
                                haptics.perform(HapticPattern.CLICK)
                                showMenu = false
                                onExportClick()
                            },
                            leadingIcon = {
                                Icon(imageVector = Icons.Outlined.CloudDownload, contentDescription = null)
                            }
                        )
                        if (hasBranches) {
                            DropdownMenuItem(
                                text = { Text("Mind map") },
                                onClick = {
                                    haptics.perform(HapticPattern.CLICK)
                                    showMenu = false
                                    onMindMapClick()
                                },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Outlined.AccountTree, contentDescription = null)
                                }
                            )
                        }
                        if (canChangeMemory) {
                            DropdownMenuItem(
                                text = { Text(if (isMemoryOff) "Use memory in this chat" else "Don't use memory in this chat") },
                                onClick = {
                                    haptics.perform(HapticPattern.CLICK)
                                    showMenu = false
                                    onMemoryOffChange(!isMemoryOff)
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isMemoryOff) Icons.Outlined.History else Icons.Outlined.HistoryToggleOff,
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // Masthead: headline title, chip row, streaming presence. Folds on scroll.
            AnimatedVisibility(
                visible = !isCollapsed,
                enter = expandVertically(
                    animationSpec = ExpressiveMotion.Disclosure.Expand,
                    expandFrom = Alignment.Top
                ) + fadeIn(ExpressiveMotion.Disclosure.FadeIn),
                exit = shrinkVertically(
                    animationSpec = ExpressiveMotion.Disclosure.Shrink,
                    shrinkTowards = Alignment.Top
                ) + fadeOut(ExpressiveMotion.Disclosure.FadeOut)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        if (icon != null) {
                            Text(
                                text = icon,
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .alpha(titleAlpha)
                            )
                        }
                        Text(
                            text = shownTitle,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = MaterialChatExpressiveTitleFontFamily,
                                fontWeight = titleFontWeight
                            ),
                            color = contentColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .alpha(titleAlpha)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // The chips' height, also before they are there.
                            .heightIn(min = 48.dp)
                            // Glass does not fade with the header; it shrinks away with it.
                            .glassShrink(aboutEachCenter = true) { ((cover - 0.2f) / 0.8f).coerceIn(0f, 1f) }
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!showModel) {
                            // Still loading: the model is not known yet.
                        } else if (beautifulModelNamesEnabled) {
                            val parsedModel = remember(modelName) { ModelNameParser.parse(modelName) }
                            BeautifulModelBadges(
                                parsedModel = parsedModel,
                                isStreaming = isStreaming,
                                availableModels = availableModels,
                                isLoadingModels = isLoadingModels,
                                onModelSelected = onModelSelected,
                                onLoadModels = onLoadModels
                            )
                        } else {
                            val brand = remember(modelName) { resolveModelBrand(modelName) }
                            if (brand != null) {
                                ModelBrandBadge(brand = brand)
                            }
                            ModelPickerDropdown(
                                currentModel = modelName,
                                availableModels = availableModels,
                                isLoadingModels = isLoadingModels,
                                isStreaming = isStreaming,
                                onModelSelected = onModelSelected,
                                onLoadModels = onLoadModels
                            )
                        }
                        badges.forEach { badge ->
                            HeaderStatusChip(
                                badge = badge,
                                contextWindowUsage = contextWindowUsage,
                                onClick = if (badge == ChatHeaderBadge.Branched) {
                                    { haptics.perform(HapticPattern.CLICK); onMindMapClick() }
                                } else null
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = streamingLabel != null,
                        enter = expandVertically(
                            animationSpec = ExpressiveMotion.Disclosure.Expand,
                            expandFrom = Alignment.Top
                        ) + fadeIn(ExpressiveMotion.Disclosure.FadeIn),
                        exit = shrinkVertically(
                            animationSpec = ExpressiveMotion.Disclosure.Shrink,
                            shrinkTowards = Alignment.Top
                        ) + fadeOut(ExpressiveMotion.Disclosure.FadeOut)
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .semantics { contentDescription = streamingLabel ?: "" },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChatHeaderPulse(color = scheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = streamingLabel ?: CHAT_WORKING_STATUS,
                                style = MaterialTheme.typography.labelLarge,
                                color = mutedColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The header's "a reply is streaming" glyph. Only composed while a reply streams.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatHeaderPulse(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp
) {
    // The stock M3 Expressive LoadingIndicator (morphing polygons) — the spec's "working"
    // motion — instead of the bespoke equaliser bars.
    LoadingIndicator(
        modifier = modifier.size(size),
        color = color
    )
}

@Composable
private fun HeaderStatusChip(
    badge: ChatHeaderBadge,
    contextWindowUsage: ContextWindowUsage,
    onClick: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    val percent = contextWindowUsage.fractionUsed?.let { (it * 100f).roundToInt() }
    val (iconVector, label, container, content) = when (badge) {
        ChatHeaderBadge.Temporary -> ChipLook(
            Icons.Outlined.Timer, "Temporary", scheme.surfaceContainerHigh, scheme.onSurfaceVariant
        )
        ChatHeaderBadge.MemoryOff -> ChipLook(
            Icons.Outlined.HistoryToggleOff, "Memory off", scheme.surfaceContainerHigh, scheme.onSurfaceVariant
        )
        ChatHeaderBadge.Archived -> ChipLook(
            Icons.Outlined.Archive, "Archived", scheme.secondaryContainer, scheme.onSecondaryContainer
        )
        ChatHeaderBadge.ContextHigh -> ChipLook(
            Icons.Outlined.DataUsage,
            if (percent != null) "Context $percent%" else "Context high",
            scheme.tertiaryContainer, scheme.onTertiaryContainer
        )
        ChatHeaderBadge.ContextCritical -> ChipLook(
            Icons.Outlined.DataUsage,
            if (percent != null) "Context $percent%" else "Context full",
            scheme.errorContainer, scheme.onErrorContainer
        )
        ChatHeaderBadge.Branched -> ChipLook(
            Icons.Outlined.AccountTree, "Branched", scheme.primaryContainer, scheme.onPrimaryContainer
        )
    }
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = iconVector, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
        }
    }
    // Expressive chip shapes: a state that needs attention (context full) squares off to a
    // 10dp "selected" shape so it is not read as one more neutral pill; the tappable Branched
    // chip morphs to the same shape while pressed, on the spatial spring.
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val restingCorner = if (badge == ChatHeaderBadge.ContextCritical) 10.dp else 14.dp
    val corner by animateDpAsState(
        targetValue = if (isPressed) 8.dp else restingCorner,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "headerChipCorner"
    )
    val chipShape = RoundedCornerShape(corner)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = chipShape,
            color = container,
            contentColor = content,
            interactionSource = interactionSource,
            modifier = Modifier.semantics { contentDescription = "$label. Open mind map" }
        ) { body() }
    } else {
        Surface(shape = chipShape, color = container, contentColor = content) { body() }
    }
}

private data class ChipLook(
    val icon: ImageVector,
    val label: String,
    val container: Color,
    val content: Color
)

private data class ModelBrand(
    val name: String,
    val symbol: String
)

private fun resolveModelBrand(modelName: String): ModelBrand? {
    if (modelName.isBlank()) return null
    val normalized = modelName.lowercase()
    return when {
        "claude" in normalized -> ModelBrand("Anthropic", "A")
        "gpt" in normalized || "openai" in normalized -> ModelBrand("OpenAI", "O")
        "gemini" in normalized -> ModelBrand("Google", "G")
        "mistral" in normalized || "mixtral" in normalized -> ModelBrand("Mistral", "M")
        "llama" in normalized || "meta" in normalized -> ModelBrand("Meta", "M")
        "deepseek" in normalized -> ModelBrand("DeepSeek", "D")
        "qwen" in normalized -> ModelBrand("Alibaba", "A")
        "cohere" in normalized || "command" in normalized -> ModelBrand("Cohere", "C")
        "perplexity" in normalized -> ModelBrand("Perplexity", "P")
        "grok" in normalized || "xai" in normalized -> ModelBrand("xAI", "x")
        else -> null
    }
}

@Composable
private fun ModelBrandBadge(
    brand: ModelBrand,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = brand.symbol,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}
