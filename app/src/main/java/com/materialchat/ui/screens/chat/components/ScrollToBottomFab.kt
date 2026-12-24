package com.materialchat.ui.screens.chat.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.animation.animateContentSize
import kotlin.math.roundToInt
import com.materialchat.ui.glass.GlassScopeImpl
import com.materialchat.ui.theme.ExpressiveShapeToken
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.materialchat.R
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.GlassScope
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveSpacing
import com.materialchat.ui.theme.particles.rememberParticleMotionGate

/** Resting corner of the scroll FAB (M3E small FAB: 16dp). */
internal val ScrollFabRestingCorner: Dp = 16.dp

/** Corner the FAB arrives with and leaves to: a full circle, so appearance is a shape morph. */
internal val ScrollFabArrivalCorner: Dp = 24.dp

/** Corner while pressed. */
internal val ScrollFabPressedCorner: Dp = 10.dp

/** Badge text for an unread count; capped so the badge never widens past the FAB. */
internal fun scrollFabBadgeLabel(unreadCount: Int): String? = when {
    unreadCount <= 0 -> null
    unreadCount > 99 -> "99+"
    else -> unreadCount.toString()
}

/**
 * M3 Expressive scroll-to-bottom affordance: a [SmallExtendedFloatingActionButton] that
 * morphs its shape on appear/disappear (circle -> 16dp small-FAB corners on the spatial
 * shape-morph spring, back to a circle on exit), tightens to 10dp on press, and extends
 * with a "New" label when content arrived while the user was scrolled away. Messages that
 * arrived while the user was away are counted in an unread [Badge].
 *
 * - primaryContainer tone, zero drop shadow (tonal only, no shadow-before-icon artifacts)
 * - slide + fade + scale entrance; critically damped exit
 * - subtle bobbing arrow to suggest "scroll down"
 * - haptic feedback on tap
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScrollToBottomFab(
    visible: Boolean,
    hasNewContent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true,
    unreadCount: Int = 0,
    noticeHeightPx: () -> Int = { 0 }
) {
    val haptics = rememberHapticFeedback()
    // A notice opens where this button stands, so the button makes room for it.
    val noticeMargin = with(LocalDensity.current) { ExpressiveSpacing.Inset.roundToPx() }
    val lift = animateIntAsState(
        targetValue = (noticeHeightPx() - noticeMargin).coerceAtLeast(0),
        animationSpec = ExpressiveMotion.Spatial.default(),
        label = "scroll_button_lift"
    )
    val place = modifier.offset { IntOffset(0, -lift.value) }
    val glass = glassScope()
    if (glass != null) {
        glass.GlassScrollButton(
            visible = visible,
            hasNewContent = hasNewContent,
            badgeLabel = scrollFabBadgeLabel(unreadCount),
            onClick = {
                haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                onClick()
            },
            modifier = place
        )
        return
    }

    AnimatedVisibility(
        visible = visible,
        modifier = place,
        enter = slideInVertically(
            animationSpec = ExpressiveMotion.Spatial.playful(),
            initialOffsetY = { it }
        ) + scaleIn(
            animationSpec = ExpressiveMotion.Spatial.playful(),
            initialScale = 0.7f
        ) + fadeIn(
            animationSpec = ExpressiveMotion.Effects.alpha()
        ),
        exit = slideOutVertically(
            animationSpec = ExpressiveMotion.Spatial.collapse(),
            targetOffsetY = { it }
        ) + scaleOut(
            animationSpec = ExpressiveMotion.Spatial.collapse(),
            targetScale = 0.8f
        ) + fadeOut(
            animationSpec = ExpressiveMotion.Effects.alpha()
        )
    ) {
        // Gentle bobbing on the arrow — suggests "scroll down". Continuous motion, so it
        // honours the decoration motion gate (power saver, animator scale 0, stopped host):
        // the arrow then rests at its centre instead of running an infinite transition.
        val bobAmplitude = with(LocalDensity.current) { 2.dp.toPx() }
        val motionGate = rememberParticleMotionGate()
        val bobOffset = if (motionGate.motionAllowed) {
            val infiniteTransition = rememberInfiniteTransition(label = "scroll_hint")
            infiniteTransition.animateFloat(
                initialValue = -bobAmplitude,
                targetValue = bobAmplitude,
                // Shared bob token (Durations.Bob half period, reversing); identical spec.
                animationSpec = ExpressiveMotion.Spatial.bob(),
                label = "bobOffset"
            )
        } else {
            null
        }

        // Shape morph on appearance: the FAB lands as a circle and settles into its small-FAB
        // corners on the spatial spring (the exit transition scales it back down).
        val arrival = remember { Animatable(ScrollFabArrivalCorner, Dp.VectorConverter) }
        LaunchedEffect(Unit) {
            arrival.animateTo(ScrollFabRestingCorner, ExpressiveMotion.Spatial.shapeMorph())
        }

        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val pressCorner by animateDpAsState(
            targetValue = if (pressed) ScrollFabPressedCorner else ScrollFabRestingCorner,
            animationSpec = ExpressiveMotion.Press.Shape,
            label = "scrollFabCorner"
        )
        val corner = if (pressed) pressCorner else maxOf(pressCorner, arrival.value)
        val badgeLabel = scrollFabBadgeLabel(unreadCount)

        BadgedBox(
            badge = {
                if (badgeLabel != null) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.semantics {
                            contentDescription = "$badgeLabel unread messages"
                        }
                    ) {
                        Text(text = badgeLabel, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        ) {
            SmallExtendedFloatingActionButton(
                text = {
                    Text(text = stringResource(R.string.chat_new_messages))
                },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.chat_scroll_to_bottom),
                        modifier = Modifier
                            // Read here, not above: the button used to recompose on every frame.
                            .graphicsLayer { translationY = bobOffset?.value ?: 0f }
                    )
                },
                onClick = {
                    haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                    onClick()
                },
                expanded = hasNewContent,
                shape = RoundedCornerShape(corner),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    focusedElevation = 0.dp,
                    hoveredElevation = 0.dp
                ),
                interactionSource = interactionSource
            )
        }
    }
}

/** The button as glass: it rises out of the message box and goes back in, also while a menu is open there. */
@Composable
private fun GlassScope.GlassScrollButton(
    visible: Boolean,
    hasNewContent: Boolean,
    badgeLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val showing = visible && (this as GlassScopeImpl).menu == null
    val shown = animateFloatAsState(
        targetValue = if (showing) 1f else 0f,
        animationSpec = spring(dampingRatio = if (showing) 0.6f else 1f, stiffness = 380f),
        label = "glassScrollButtonShown"
    )
    val gone by remember { derivedStateOf { shown.value < 0.01f } }
    if (!showing && gone) return
    Box(modifier.offset { IntOffset(0, ((1f - shown.value) * 56.dp.toPx()).roundToInt()) }) {
        GlassButton(
            onClick = onClick,
            enabled = showing,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            // With its label it is a pill, and a pill has no round shape.
            shape = if (hasNewContent) null else ExpressiveShapeToken.CookieSoft,
            modifier = Modifier.glassShrink { shown.value }
        ) {
            Row(
                modifier = Modifier
                    .animateContentSize(ExpressiveMotion.Spatial.contentSize())
                    // The badge stays inside, where the size change does not cut it off.
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .padding(horizontal = if (hasNewContent) 16.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgedBox(
                    badge = {
                        if (badgeLabel != null) {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.semantics {
                                    contentDescription = "$badgeLabel unread messages"
                                }
                            ) {
                                Text(text = badgeLabel, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.chat_scroll_to_bottom)
                    )
                }
                if (hasNewContent) {
                    Text(text = stringResource(R.string.chat_new_messages), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
