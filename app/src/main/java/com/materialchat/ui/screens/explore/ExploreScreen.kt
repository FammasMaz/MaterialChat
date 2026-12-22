package com.materialchat.ui.screens.explore

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import com.materialchat.ui.components.ExpressiveTopBarTitle
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.HomeSettingsSlot
import com.materialchat.ui.components.rememberHomeSettingsPalette
import com.materialchat.ui.components.rememberDeviceTilt
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.screens.conversations.listBottomClearance
import com.materialchat.ui.screens.conversations.sideInsetsPadding
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.MaterialChatMotion
import com.materialchat.ui.theme.particles.rememberParticleMotionGate
import kotlinx.coroutines.delay
import com.materialchat.ui.theme.ExpressiveShapes

private data class ExploreFeature(
    val title: String,
    val eyebrow: String,
    val description: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val tone: ExploreTone,
    val isWide: Boolean = false
)

private enum class ExploreTone { Primary, Secondary, Tertiary, Neutral }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    onNavigateToArena: () -> Unit,
    onNavigateToInsights: () -> Unit,
    onNavigateToBookmarks: () -> Unit,
    onNavigateToGeneratedImages: () -> Unit,
    onNavigateToWorkflows: () -> Unit,
    onNavigateToPersonas: () -> Unit,
    modifier: Modifier = Modifier
) {
    val features = remember(
        onNavigateToInsights,
        onNavigateToBookmarks,
        onNavigateToGeneratedImages,
        onNavigateToWorkflows,
        onNavigateToPersonas
    ) {
        listOf(
            ExploreFeature(
                title = "Generated Images",
                eyebrow = "Library",
                description = "Browse every image, save it, share it, or return to the source thread.",
                icon = Icons.Filled.Image,
                onClick = onNavigateToGeneratedImages,
                tone = ExploreTone.Primary,
                isWide = true
            ),
            ExploreFeature(
                title = "Insights",
                eyebrow = "Signals",
                description = "Usage patterns, model speed, and conversation intelligence.",
                icon = Icons.Filled.Insights,
                onClick = onNavigateToInsights,
                tone = ExploreTone.Secondary
            ),
            ExploreFeature(
                title = "Bookmarks",
                eyebrow = "Knowledge",
                description = "Saved answers and reusable fragments.",
                icon = Icons.Filled.Bookmark,
                onClick = onNavigateToBookmarks,
                tone = ExploreTone.Tertiary
            ),
            ExploreFeature(
                title = "Workflows",
                eyebrow = "Automation",
                description = "Run prompt chains for repeatable tasks.",
                icon = Icons.Filled.AccountTree,
                onClick = onNavigateToWorkflows,
                tone = ExploreTone.Neutral
            ),
            ExploreFeature(
                title = "Personas",
                eyebrow = "Style",
                description = "Shape how assistants answer across chats.",
                icon = Icons.Filled.Face,
                onClick = onNavigateToPersonas,
                tone = ExploreTone.Secondary
            )
        )
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            TopAppBar(
                title = {
                    ExpressiveTopBarTitle(
                        title = "Explore",
                        subtitle = "Tools, memory, and creative output"
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .sideInsetsPadding(),
            shape = ExpressiveShapes.ScreenContainer,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = listBottomClearance()
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ArenaHeroCard(onClick = onNavigateToArena)
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Create and organize",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                }

                itemsIndexed(
                    items = features,
                    key = { _, feature -> feature.title },
                    span = { _, feature -> if (feature.isWide) GridItemSpan(maxLineSpan) else GridItemSpan(1) }
                ) { index, feature ->
                    StaggeredFeatureCard(index = index, feature = feature)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArenaHeroCard(onClick: () -> Unit) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Physical 3D tilt: the card leans subtly with the hand holding the phone.
    val tilt = rememberDeviceTilt(maxDegrees = 10f)

    // M3E hero art: the backdrop shape slowly rotates — alive even at rest. Same backdrop
    // spin token and host gate as the home empty-state cluster: no frames while the window
    // is stopped, the device is in power saver, or animations are switched off.
    val burstRotation = if (rememberParticleMotionGate().motionAllowed) {
        val heroRotation = rememberInfiniteTransition(label = "heroShapeRotation")
        val spin by heroRotation.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = ExpressiveMotion.Spatial.decorativeSpin(MaterialChatMotion.Durations.BackdropSpin),
            label = "burstRotation"
        )
        spin
    } else {
        0f
    }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = ExpressiveMotion.Spatial.scale(),
        label = "arenaHeroScale"
    )

    ElevatedCard(
        onClick = {
            haptics.perform(HapticPattern.CLICK)
            onClick()
        },
        interactionSource = interactionSource,
        shape = ExpressiveShapes.Sheet,
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 196.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                // Perspective tilt from device orientation. Damped so it reads
                // as depth, never as a gimmick.
                val tiltScale = if (isPressed) 0.4f else 1f
                rotationX = -tilt.value.pitch * 0.45f * tiltScale
                rotationY = tilt.value.roll * 0.45f * tiltScale
                cameraDistance = 24f * density
            }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Layered M3E shape art: giant soft burst bleeding off the top-right,
            // rotating almost imperceptibly so the card feels alive at rest.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 46.dp, y = (-58).dp)
                    .size(210.dp)
                    .graphicsLayer { rotationZ = burstRotation }
                    .background(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                        shape = MaterialShapes.SoftBurst.toShape()
                    )
            )
            // Cookie accent anchored bottom-right, counter-weighting the burst.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 26.dp, y = 30.dp)
                    .size(96.dp)
                    .background(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        shape = MaterialShapes.Cookie9Sided.toShape()
                    )
            )
            // Clover tucked bottom-left for depth without noise.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-24).dp, y = 26.dp)
                    .size(120.dp)
                    .graphicsLayer { alpha = 0.45f }
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = MaterialShapes.Clover8Leaf.toShape()
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
                // The 45% primary clover reaches under this column: title/body are gated as
                // HomeSettingsSlot.ExploreHero* against that composite (W7 #6).
                Text(
                    text = "Arena",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = rememberHomeSettingsPalette()[HomeSettingsSlot.ExploreHeroTitle]
                )
                Text(
                    text = "Compare models head-to-head and vote on the better answer.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = rememberHomeSettingsPalette()[HomeSettingsSlot.ExploreHeroBody],
                    // Three lines: at 360dp x font scale 1.3 the sentence needs them inside 62%.
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.62f)
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                contentColor = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.NorthEast,
                    contentDescription = null,
                    modifier = Modifier.padding(9.dp).size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun StaggeredFeatureCard(index: Int, feature: ExploreFeature) {
    val alpha = remember { Animatable(0f) }
    val offset = remember { Animatable(18f) }

    LaunchedEffect(Unit) {
        delay(index * 45L)
        alpha.animateTo(1f, animationSpec = ExpressiveMotion.Effects.alpha())
    }
    LaunchedEffect(Unit) {
        delay(index * 45L)
        offset.animateTo(0f, animationSpec = ExpressiveMotion.Spatial.listEntrance())
    }

    AnimatedVisibility(
        visible = alpha.value > 0f,
        enter = fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn) + slideInVertically(animationSpec = ExpressiveMotion.Spatial.container()) { it / 8 }
    ) {
        ExploreFeatureCard(
            feature = feature,
            modifier = Modifier.graphicsLayer {
                this.alpha = alpha.value
                translationY = offset.value
            }
        )
    }
}

@Composable
private fun ExploreFeatureCard(feature: ExploreFeature, modifier: Modifier = Modifier) {
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = ExpressiveMotion.Spatial.scale(),
        label = "featureScale_${feature.title}"
    )
    val colors = feature.colors()

    ElevatedCard(
        onClick = {
            haptics.perform(HapticPattern.CLICK)
            feature.onClick()
        },
        interactionSource = interactionSource,
        shape = ExpressiveShapes.Card,
        colors = CardDefaults.elevatedCardColors(containerColor = colors.first),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (feature.isWide) 3.dp else 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (feature.isWide) 144.dp else 156.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (feature.isWide) 18.dp else 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = ExpressiveShapes.Tile,
                    color = colors.second.copy(alpha = 0.18f),
                    contentColor = colors.second
                ) {
                    Icon(
                        imageVector = feature.icon,
                        contentDescription = null,
                        modifier = Modifier.padding(10.dp).size(if (feature.isWide) 26.dp else 22.dp)
                    )
                }
                Text(
                    text = feature.eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.second,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = feature.title,
                    style = if (feature.isWide) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.second,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = feature.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.second,
                    maxLines = if (feature.isWide) 2 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ExploreFeature.colors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (tone) {
        ExploreTone.Primary -> scheme.primaryContainer to scheme.onPrimaryContainer
        ExploreTone.Secondary -> scheme.secondaryContainer to scheme.onSecondaryContainer
        ExploreTone.Tertiary -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        ExploreTone.Neutral -> scheme.surfaceContainerHighest to scheme.onSurface
    }
}
