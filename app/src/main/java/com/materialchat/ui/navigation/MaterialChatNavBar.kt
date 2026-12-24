package com.materialchat.ui.navigation

import androidx.compose.ui.graphics.lerp
import com.materialchat.ui.glass.glassSheen
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Explore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.LocalNavigationHapticsEnabled
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.components.rememberHapticFeedback
import kotlinx.coroutines.withTimeoutOrNull

/**
 * M3 Expressive floating toolbar navigation for MaterialChat.
 *
 * Uses HorizontalFloatingToolbar with VibrantFloatingActionButton for "New Chat",
 * collapse-to-FAB behavior on scroll, and spring-animated
 * color transitions per M3 Expressive guidelines.
 *
 * @param currentRoute The current navigation route for highlighting the active tab
 * @param onTabSelected Callback when a tab is selected
 * @param onNewChat Callback to create a new conversation
 * @param onNewChatWithoutMemory Callback of the menu that opens when the New Chat FAB is held
 * @param onTemporaryChat Callback of the same menu
 * @param expanded Whether the toolbar is expanded (showing icons) or collapsed (FAB only)
 * @param modifier Optional modifier
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun MaterialChatNavBar(
    currentRoute: String?,
    onTabSelected: (TopLevelTab) -> Unit,
    onNewChat: () -> Unit,
    onNewChatWithoutMemory: () -> Unit = {},
    onTemporaryChat: () -> Unit = {},
    expanded: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticFeedback()
    val navigationHapticsEnabled = LocalNavigationHapticsEnabled.current
    val tabs = TopLevelTab.entries

    // M3 Expressive: Slide FAB toward end position (thumb zone) on toolbar collapse
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val endMarginPx = with(density) { 32.dp.toPx() } // Slightly inset from M3 ScreenOffset

    // Spatial spring for smooth FAB repositioning on collapse
    val collapseProgress by animateFloatAsState(
        targetValue = if (expanded) 0f else 1f,
        animationSpec = ExpressiveMotion.Spatial.fabExpand(),
        label = "fabCollapseProgress"
    )

    HorizontalFloatingToolbar(
        expanded = expanded,
        modifier = modifier
            .graphicsLayer {
                // M3 Expressive: Slide FAB toward bottom-end position on collapse
                // Aligns with M3 standard FAB placement (ScreenOffset from end edge)
                val endAlignShift = (screenWidthPx / 2f - endMarginPx - size.width / 2f)
                    .coerceAtLeast(0f)
                translationX = endAlignShift * collapseProgress * if (isRtl) -1f else 1f
            },
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        floatingActionButton = {
            val fabInteractionSource = remember { MutableInteractionSource() }
            val isFabPressed by fabInteractionSource.collectIsPressedAsState()
            val fabScale by animateFloatAsState(
                targetValue = if (isFabPressed) 0.92f else 1f,
                animationSpec = ExpressiveMotion.Spatial.playful(),
                label = "fabScale"
            )

            // Shared element transition: FAB morphs into MessageInput text field
            val sharedTransitionScope = LocalSharedTransitionScope.current
            val animatedVisibilityScope = LocalAnimatedVisibilityScope.current
            // sharedBounds (not sharedElement): FAB icon and input field are different
            // content; container morph is the M3 Expressive hero moment for new chat.
            val fabModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier
                        .sharedBounds(
                            sharedContentState = rememberSharedContentState(key = SHARED_ELEMENT_FAB_TO_INPUT),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> ExpressiveMotion.Spatial.sharedElement() },
                            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds
                        )
                        .graphicsLayer {
                            scaleX = fabScale
                            scaleY = fabScale
                        }
                }
            } else {
                Modifier.graphicsLayer {
                    scaleX = fabScale
                    scaleY = fabScale
                }
            }

            var menuOpen by remember { mutableStateOf(false) }
            // The menu opens at the button; the toolbar still sets the button's size.
            Box(propagateMinConstraints = true) {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = { haptics.perform(HapticPattern.CLICK, navigationHapticsEnabled); onNewChat() },
                    interactionSource = fabInteractionSource,
                    modifier = fabModifier.semantics {
                        // The long press below is a raw gesture, which a screen reader cannot see.
                        onLongClick(label = NEW_CHAT_MENU_LABEL) { menuOpen = true; true }
                    }.pointerInput(navigationHapticsEnabled) {
                        awaitEachGesture {
                            // Observe down at Initial pass (parent first) without consuming
                            val first = awaitPointerEvent(PointerEventPass.Initial)
                            if (first.changes.none { it.pressed }) return@awaitEachGesture

                            // Race: release before timeout = tap (let FAB handle), timeout = long press
                            val timeout = viewConfiguration.longPressTimeoutMillis
                            val releasedBeforeTimeout = withTimeoutOrNull(timeout) {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    if (ev.changes.all { !it.pressed }) break
                                }
                                true
                            }

                            if (releasedBeforeTimeout == null) {
                                // Long press detected — fire callback with LONG_PRESS haptic
                                haptics.perform(HapticPattern.LONG_PRESS, navigationHapticsEnabled)
                                menuOpen = true
                                // Consume remaining events at Initial pass to prevent FAB onClick
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    ev.changes.forEach { it.consume() }
                                    if (ev.changes.all { !it.pressed }) break
                                }
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "New chat"
                    )
                }
                NewChatMenu(
                    expanded = menuOpen,
                    onDismiss = { menuOpen = false },
                    onStart = { kind ->
                        when (kind) {
                            NewChatKind.Plain -> onNewChat()
                            NewChatKind.WithoutMemory -> onNewChatWithoutMemory()
                            NewChatKind.Temporary -> onTemporaryChat()
                        }
                    }
                )
            }
        },
        content = {
            tabs.forEach { tab ->
                ToolbarDestinationPill(
                    tab = tab,
                    selected = currentRoute == tab.route,
                    expanded = expanded,
                    onClick = { onTabSelected(tab) }
                )
            }
        }
    )
}

/** @param covered how much of it the bar's own sliding pill covers; null: the tab is its own pill. */
@Composable
internal fun ToolbarDestinationPill(
    tab: TopLevelTab,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    covered: Float? = null
) {
    val haptics = rememberHapticFeedback()
    val navigationHapticsEnabled = LocalNavigationHapticsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val icon = tabIcon(tab)

    val scale by animateFloatAsState(
        targetValue = if (!isPressed) 1f else if (covered != null) 1.1f else 0.92f,
        animationSpec = ExpressiveMotion.Spatial.scale(),
        label = "toolbarDestinationScale_${tab.name}"
    )
    // M3's selected colours for a vibrant toolbar; primaryContainer is the toolbar itself.
    val container by animateColorAsState(
        targetValue = if (selected && covered == null) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent,
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "toolbarDestinationContainer_${tab.name}"
    )
    val contentColor by animateColorAsState(
        // Unselected glyph sits on the primaryContainer bar: full-opacity on-role, no alpha on an icon.
        targetValue = with(MaterialTheme.colorScheme) { if (selected) onSurface else onPrimaryContainer },
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "toolbarDestinationTint_${tab.name}"
    )
    val pillWidth by animateDpAsState(
        targetValue = if (selected && expanded) 116.dp else ExpressiveSizes.Target,
        animationSpec = ExpressiveMotion.Spatial.fabExpand(),
        label = "toolbarDestinationWidth_${tab.name}"
    )

    Surface(
        selected = selected,
        onClick = {
            haptics.perform(
                if (selected) HapticPattern.MORPH_TRANSITION else HapticPattern.CLICK,
                navigationHapticsEnabled
            )
            onClick()
        },
        modifier = modifier
            .semantics { role = Role.Tab }
            // A minimum, so the label still fits at large font sizes.
            .widthIn(min = pillWidth)
            .defaultMinSize(minHeight = ExpressiveSizes.Target)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (selected && covered == null) Modifier.glassSheen(ExpressiveShapes.Chip, interactionSource) else Modifier),
        shape = ExpressiveShapes.Chip,
        color = container,
        contentColor = if (covered == null) contentColor else with(MaterialTheme.colorScheme) {
            lerp(onPrimaryContainer, onSurface, covered)
        },
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = if (selected && expanded) null else tab.label,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
            }

            AnimatedVisibility(
                visible = selected && expanded,
                // The word stays put and is uncovered from its first letter on.
                enter = expandHorizontally(ExpressiveMotion.Spatial.fabExpand(), expandFrom = Alignment.Start) +
                    fadeIn(animationSpec = ExpressiveMotion.Effects.alpha()),
                exit = shrinkHorizontally(ExpressiveMotion.Spatial.fabExpand(), shrinkTowards = Alignment.Start) +
                    fadeOut(animationSpec = ExpressiveMotion.Effects.alpha())
            ) {
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Returns the icon for a given top-level tab.
 */
private fun tabIcon(tab: TopLevelTab): ImageVector = when (tab) {
    TopLevelTab.CHAT -> Icons.AutoMirrored.Filled.Chat
    TopLevelTab.EXPLORE -> Icons.Filled.Explore
    TopLevelTab.SETTINGS -> Icons.Filled.Settings
}
