package com.materialchat.ui.screens.conversations

import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleIn
import com.materialchat.ui.glass.GlassNeighbours
import com.materialchat.ui.components.AppAlertDialog
import androidx.compose.ui.semantics.selected
import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import androidx.compose.animation.EnterExitState
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.endlessDecorationAllowed
import android.os.SystemClock
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import com.materialchat.domain.usecase.ChatLabelLine
import com.materialchat.ui.components.sideInsetsPadding
import java.time.ZonedDateTime
import java.time.Duration
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import com.materialchat.ui.components.LoadErrorContent
import com.materialchat.ui.components.ErrorContent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import com.materialchat.ui.components.rememberDeviceTilt
import com.materialchat.ui.components.rememberShakeEnergy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveButtonStyle
import com.materialchat.ui.components.ExpressiveSnackbar
import com.materialchat.ui.components.dialogEntrance
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.materialchat.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialchat.ui.components.ExpressiveFastScrollBar
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.fastScrollDateLabel
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.screens.chat.components.TICK_HAPTIC_MIN_INTERVAL_MS
import com.materialchat.ui.screens.conversations.components.ConversationItem
import com.materialchat.ui.screens.conversations.components.ExpandableConversationGroup
import com.materialchat.ui.screens.conversations.components.SegmentedRowShapes
import com.materialchat.ui.screens.conversations.components.SwipeToDeleteBox
import com.materialchat.ui.screens.search.SearchUiState
import com.materialchat.ui.screens.search.SearchViewModel
import com.materialchat.ui.screens.search.components.ChatSearchBar
import com.materialchat.ui.screens.search.components.SearchResultItem
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.components.dialogActionButtonColors
import com.materialchat.ui.components.dialogDestructiveButtonColors
import com.materialchat.ui.components.isShortScreen
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveShapeToken
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.theme.dialogActionColor
import com.materialchat.ui.theme.LocalMainButtonShape
import com.materialchat.ui.theme.expressiveControlShape
import com.materialchat.ui.theme.toExpressiveShapeToken
import kotlin.math.roundToInt
import kotlin.random.Random
import java.text.DateFormat
import java.util.Date

/**
 * Main conversations screen showing the list of all conversations.
 *
 * Features:
 * - Large collapsing top app bar with Material 3 Expressive styling
 * - Conversation list with swipe-to-delete
 * - Extended FAB for creating new conversations
 * - Empty state with illustration
 * - Settings navigation
 * - Search functionality for finding chats by title and content
 *
 * @param onNavigateToChat Callback to navigate to a chat screen
 * @param onNavigateToSettings Callback to navigate to settings
 * @param viewModel The ViewModel for this screen
 * @param searchViewModel The ViewModel for search functionality
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    onNavigateToChat: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    viewModel: ConversationsViewModel = hiltViewModel(),
    searchViewModel: SearchViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // Shared list state for scroll detection (M3 Expressive FAB behavior)
    val chatsListState = rememberLazyListState()
    val archiveListState = rememberLazyListState()

    // Search state
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    val searchQuery by searchViewModel.searchQuery.collectAsStateWithLifecycle()
    val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()

    // Rename dialog state
    // The id, not the chat itself, so the dialog always shows the chat as it is now.
    var renameConversationId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    var metadataConversation by remember { mutableStateOf<ConversationUiItem?>(null) }

    // Handle back gesture when search is active
    BackHandler(enabled = isSearchActive) {
        searchViewModel.clearSearch()
        isSearchActive = false
    }

    // Date labels depend on today's date, the time zone and the language.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.refreshDateLabels()
                val now = ZonedDateTime.now()
                val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, midnight).toMillis() + 1)
            }
        }
    }

    // A chat stays recoverable while its Undo is on screen. Leaving the app ends that, so the
    // deletion is final before the system can kill the process and bring the chat back.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        snackbarHostState.currentSnackbarData?.dismiss()
    }

    // Handle events
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ConversationsEvent.NavigateToChat -> {
                    onNavigateToChat(event.conversationId)
                }
                is ConversationsEvent.NavigateToSettings -> {
                    onNavigateToSettings()
                }
                is ConversationsEvent.ShowSnackbar -> {
                    coroutineScope.launch { snackbarHostState.show(event) }
                }
                is ConversationsEvent.ShowNoProviderError -> {
                    coroutineScope.launch {
                        snackbarHostState.show(
                            ConversationsEvent.ShowSnackbar(
                                message = "No provider configured",
                                actionLabel = "Settings",
                                onAction = onNavigateToSettings
                            )
                        )
                    }
                }
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val statusText = homeStatusText(uiState)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            AnimatedContent(
                targetState = isSearchActive,
                transitionSpec = {
                    fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn) + slideInVertically(animationSpec = ExpressiveMotion.Spatial.container()) togetherWith fadeOut(animationSpec = ExpressiveMotion.Disclosure.FadeOut) + slideOutVertically(animationSpec = ExpressiveMotion.Spatial.container())
                },
                label = "topBarTransition"
            ) { searchActive ->
                // Glass does not fade with this transition; it grows and shrinks with it.
                val shown = transition.animateFloat(label = "homeBarShown") { if (it == EnterExitState.Visible) 1f else 0f }
                if (searchActive) {
                    // Search mode - show search bar
                    Surface(
                        modifier = Modifier
                            .statusBarsPadding()
                            .sideInsetsPadding(),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        ChatSearchBar(
                            query = searchQuery,
                            onQueryChange = searchViewModel::onQueryChange,
                            onClear = searchViewModel::clearSearch,
                            onClose = {
                                searchViewModel.clearSearch()
                                isSearchActive = false
                            },
                            glassShown = { shown.value }
                        )
                    }
                } else {
                    // Normal mode - show regular top bar
                    ConversationsTopBar(
                        scrollBehavior = scrollBehavior,
                        statusText = statusText,
                        onSearchClick = { isSearchActive = true },
                        onTempChatClick = { viewModel.createTemporaryConversation() },
                        glassShown = { shown.value }
                    )
                }
            }
        },
        snackbarHost = {
            // The floating toolbar is overlaid by MainActivity, so the host must clear it
            // itself: toolbar height + its margin + the navigation-bar inset, not a constant.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = snackbarBottomClearance())
            ) { snackbarData ->
                ExpressiveSnackbar(snackbarData = snackbarData)
            }
        }
    ) { paddingValues ->
        // Show search results when search is active, otherwise show conversation list
        AnimatedContent(
            targetState = isSearchActive,
            transitionSpec = {
                (fadeIn(ExpressiveMotion.Effects.alpha()) + scaleIn(ExpressiveMotion.Spatial.container(), initialScale = 0.96f))
                    .togetherWith(fadeOut(ExpressiveMotion.Effects.fast()))
            },
            label = "homePage"
        ) { searching ->
            if (searching) {
                SearchContent(
                    searchState = remember(searchUiState, uiState) { searchUiState.onlyChatsOf(uiState) },
                    paddingValues = paddingValues,
                    onRetry = { searchViewModel.retry() },
                    onResultLongClick = { metadataConversation = uiState.findConversationItem(it) },
                    onResultClick = { conversationId ->
                        searchViewModel.clearSearch()
                        isSearchActive = false
                        onNavigateToChat(conversationId)
                    }
                )
            } else {
                ConversationsContent(
                    uiState = uiState,
                    paddingValues = paddingValues,
                    chatsListState = chatsListState,
                    archiveListState = archiveListState,
                    onConversationClick = { viewModel.openConversation(it) },
                    onConversationLongClick = { metadataConversation = it },
                    onConversationDelete = { viewModel.deleteConversation(it) },
                    onConversationArchiveToggle = { conversation ->
                        if (conversation.isArchived) {
                            viewModel.unarchiveConversation(conversation)
                        } else {
                            viewModel.archiveConversation(conversation)
                        }
                    },
                    onSelectFilter = { viewModel.selectFilter(it) },
                    onConversationSwipeRight = { conversation ->
                        renameConversationId = conversation.id
                        renameText = conversation.title
                    },
                    onCreateConversation = { viewModel.createNewConversation() },
                    onRetry = { viewModel.retry() },
                    onNavigateToSettings = { viewModel.navigateToSettings() },
                    onToggleGroupExpanded = { viewModel.toggleGroupExpanded(it) }
                )
            }
        }
    }

    metadataConversation?.let { item ->
        ConversationMetadataDialog(
            item = item,
            onTogglePinned = {
                viewModel.togglePinned(item.conversation)
                metadataConversation = null
            }.takeIf { uiState.canPin(item.conversation) },
            onDismiss = { metadataConversation = null }
        )
    }

    // Rename dialog
    renameConversationId?.let(uiState::findConversation)?.let { conv ->
        val dialogHaptics = rememberHapticFeedback()
        AppAlertDialog(
            onDismissRequest = {
                renameConversationId = null
            },
            modifier = Modifier.dialogEntrance(),
            shape = ExpressiveShapes.Dialog,
            title = { Text("Edit title") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        colors = dialogActionButtonColors(),
                        onClick = {
                            dialogHaptics.perform(HapticPattern.CLICK)
                            viewModel.retryTitleGeneration(conv)
                            renameConversationId = null
                        }
                    ) {
                        Text("Try again with AI")
                    }
                    TextButton(
                        colors = dialogDestructiveButtonColors(),
                        onClick = {
                            dialogHaptics.perform(HapticPattern.CONFIRM)
                            viewModel.deleteConversation(conv)
                            renameConversationId = null
                        }
                    ) {
                        Text("Delete")
                    }
                    if (uiState.canPin(conv)) {
                        TextButton(
                            colors = dialogActionButtonColors(),
                            onClick = {
                                dialogHaptics.perform(HapticPattern.CLICK)
                                viewModel.togglePinned(conv)
                                renameConversationId = null
                            }
                        ) {
                            Text(if (conv.isPinned) "Unpin" else "Pin to top")
                        }
                    }
                    TextButton(
                        colors = dialogActionButtonColors(),
                        onClick = {
                            dialogHaptics.perform(HapticPattern.CLICK)
                            if (conv.isArchived) {
                                viewModel.unarchiveConversation(conv)
                            } else {
                                viewModel.archiveConversation(conv)
                            }
                            renameConversationId = null
                        }
                    ) {
                        Text(if (conv.isArchived) "Restore" else "Archive")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    colors = dialogActionButtonColors(),
                    onClick = {
                        dialogHaptics.perform(HapticPattern.CLICK)
                        if (renameText.isNotBlank()) {
                            viewModel.renameConversation(conv.id, renameText.trim())
                        }
                        renameConversationId = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    colors = dialogActionButtonColors(),
                    onClick = {
                        dialogHaptics.perform(HapticPattern.CLICK)
                        renameConversationId = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConversationsTopBar(
    scrollBehavior: TopAppBarScrollBehavior,
    statusText: String?,
    onSearchClick: () -> Unit = {},
    onTempChatClick: () -> Unit = {},
    glassShown: () -> Float = { 1f }
) {
    val expandedHeight = 152.dp
    val collapsedHeight = 72.dp
    // On a phone held sideways the full bar left room for barely two chats.
    val alwaysCollapsed = isShortScreen()
    val collapseFraction = if (alwaysCollapsed) 1f else scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f)
    val barHeight = expandedHeight - (expandedHeight - collapsedHeight) * collapseFraction
    
    val titleScaleTarget = 1f - 0.22f * collapseFraction
    val materialWidthTarget = (1f - collapseFraction * 1.25f).coerceIn(0f, 1f)
    val suffixWidthTarget = ((collapseFraction - 0.2f) / 0.8f).coerceIn(0f, 1f)

    val spatialFloatSpec = ExpressiveMotion.Spatial.container<Float>()
    val alphaFloatSpec = ExpressiveMotion.Effects.alpha<Float>()
    
    val titleScale by animateFloatAsState(
        targetValue = titleScaleTarget,
        animationSpec = spatialFloatSpec,
        label = "titleScale"
    )
    val materialWidth by animateFloatAsState(
        targetValue = materialWidthTarget,
        animationSpec = spatialFloatSpec,
        label = "materialWidth"
    )
    val materialAlpha by animateFloatAsState(
        targetValue = materialWidthTarget,
        animationSpec = alphaFloatSpec,
        label = "materialAlpha"
    )
    val suffixWidth by animateFloatAsState(
        targetValue = suffixWidthTarget,
        animationSpec = spatialFloatSpec,
        label = "suffixWidth"
    )
    val suffixAlpha by animateFloatAsState(
        targetValue = suffixWidthTarget,
        animationSpec = alphaFloatSpec,
        label = "suffixAlpha"
    )

    // M3 Expressive shape art — a dense, layered composition that fills the bar.
    // Two meshing gears counter-rotate, a burst breathes against them, an orbit
    // trio drifts across the middle, and a clover bobs by the title. Motion is
    // deliberately visible (fast enough to notice, slow enough to stay calm).
    val decorAlpha = (1f - collapseFraction * 2.5f).coerceIn(0f, 1f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface

    // Physical tilt drives layered parallax so the art answers your hand.
    val tiltPose = rememberDeviceTilt(maxDegrees = 10f)
    val shakeEnergy = rememberShakeEnergy()

    val density = LocalDensity.current
    // The title scales from its leading edge: the start edge in LTR, the end edge in RTL.
    val titleOriginX = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else 0f
    val haptics = rememberHapticFeedback()
    SideEffect {
        scrollBehavior.state.heightOffsetLimit = with(density) {
            if (alwaysCollapsed) 0f else (collapsedHeight - expandedHeight).toPx()
        }
        if (alwaysCollapsed) scrollBehavior.state.heightOffset = 0f
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box(
            modifier = Modifier
                // Inside the surface, which clips: outside, the gear was cut flat below the status bar.
                .statusBarsPadding()
                .sideInsetsPadding()
                .height(barHeight)
                .padding(horizontal = 16.dp)
        ) {
            val baseBottomPadding = 12.dp

            if (decorAlpha > 0f) {
                // Three shapes, top-right only: the left half belongs to the status line and the
                // wordmark, so nothing decorative ever sits under them.
                val motion = endlessDecorationAllowed()

                val gears = if (motion) rememberInfiniteTransition(label = "bannerGears") else null
                // Read only while drawing: reading it here recomposed the whole bar every frame.
                val gearLarge = gears?.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = ExpressiveMotion.Spatial.decorativeSpin(),
                    label = "gearLarge"
                )

                // Staggered spring pop-in
                @Composable
                fun entrance(
                    delayMs: Long,
                    stiffness: Float
                ): Animatable<Float, AnimationVector1D> {
                    val anim = remember(delayMs, stiffness) { Animatable(0f) }
                    LaunchedEffect(anim, delayMs, stiffness) {
                        delay(delayMs)
                        anim.animateTo(1f, ExpressiveMotion.Spatial.playful())
                    }
                    return anim
                }
                val popGearLarge = entrance(0L, 140f)

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = decorAlpha }
                ) {
                    // Large cookie rising behind the status bar at the top-right edge
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 14.dp, y = (-18).dp)
                            .size(92.dp)
                            .graphicsLayer {
                                val tilt = tiltPose.value
                                translationX = tilt.roll * -1.0f
                                translationY = tilt.pitch * -0.5f
                                translationX += kotlin.math.sin(shakeEnergy.value * 19f) * shakeEnergy.value * 14f
                                rotationZ = (gearLarge?.value ?: 0f) + tilt.roll * 0.35f
                                scaleX = popGearLarge.value
                                scaleY = popGearLarge.value
                            }
                            .background(
                                color = primaryColor.copy(alpha = 0.13f),
                                shape = MaterialShapes.Cookie12Sided.toShape()
                            )
                    )
                }
            }


            // Live status line above the title; fades out with the shape art on collapse.
            if (statusText != null && decorAlpha > 0f) {
                HomeStatusChip(
                    text = statusText,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = baseBottomPadding + 50.dp)
                        .graphicsLayer { alpha = decorAlpha }
                )
            }

            // Title row - aligned to bottom left with fixed padding
            Row(
                modifier = Modifier
                    // Matches the 44dp icon buttons at font scale 1.0 but may grow: headlineLarge
                    // is a 40sp line (52dp at scale 1.3) and the wordmark clips to its bounds.
                    .heightIn(min = ExpressiveSizes.CompactTarget)
                    .align(Alignment.BottomStart)
                    // Keeps clear of the two buttons at the other end of this row.
                    .padding(bottom = baseBottomPadding, end = ExpressiveSizes.Target * 2 + 16.dp)
                    .scaleDownToFit(titleOriginX)
                    .graphicsLayer {
                        scaleX = titleScale
                        scaleY = titleScale
                        transformOrigin = TransformOrigin(titleOriginX, 0.5f)
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    // NBSP keeps the final glyph clear of the animated clip edge.
                    text = "material\u00A0",
                    modifier = Modifier
                        .clipToBounds()
                        .shrinkWidth(materialWidth)
                        .graphicsLayer { alpha = materialAlpha.coerceIn(0f, 1f) },
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Chat",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "s",
                    modifier = Modifier
                        .clipToBounds()
                        .shrinkWidth(suffixWidth)
                        .graphicsLayer { alpha = suffixAlpha.coerceIn(0f, 1f) },
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Temp chat & Search buttons - aligned bottom-end
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = baseBottomPadding)
                    .glassShrink(aboutEachCenter = true, scale = glassShown),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopBarShapeAction(
                    icon = Icons.Outlined.AutoDelete,
                    contentDescription = "Temporary chat",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shapeToken = ExpressiveShapeToken.Clover,
                    startAngle = 45,
                    onClick = {
                        haptics.perform(HapticPattern.MORPH_TRANSITION)
                        onTempChatClick()
                    }
                )

                TopBarShapeAction(
                    icon = Icons.Default.Search,
                    contentDescription = "Search",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shapeToken = ExpressiveShapeToken.CookieSoft,
                    startAngle = 30,
                    onClick = {
                        haptics.perform(HapticPattern.CLICK)
                        onSearchClick()
                    }
                )
            }
        }
    }
}

@Composable
private fun TopBarShapeAction(
    icon: ImageVector,
    contentDescription: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    shapeToken: ExpressiveShapeToken,
    startAngle: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = onClick,
            containerColor = containerColor,
            contentColor = contentColor,
            size = ExpressiveSizes.Target,
            shape = LocalMainButtonShape.current.toExpressiveShapeToken(shapeToken),
            startAngle = startAngle,
            modifier = modifier
        ) {
            Icon(imageVector = icon, contentDescription = contentDescription)
        }
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val preferredShape = LocalMainButtonShape.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "topBarActionScale"
    )
    val shape = expressiveControlShape(
        token = preferredShape.toExpressiveShapeToken(shapeToken),
        pressed = isPressed,
        startAngle = startAngle
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(ExpressiveSizes.Target)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 3.dp,
        shadowElevation = 0.dp,
        interactionSource = interactionSource
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor
            )
        }
    }
}

/**
 * One-line status for the header chip: chat count plus the active provider,
 * or a setup hint while the list is empty. Null while loading or in error.
 */
@Composable
private fun homeStatusText(uiState: ConversationsUiState): String? = when (uiState) {
    is ConversationsUiState.Success -> {
        val count = uiState.conversationGroups.size.takeIf { it > 0 } ?: uiState.conversations.size
        val countText = pluralStringResource(R.plurals.home_status_chat_count, count, count)
        uiState.activeProvider?.let { "$countText \u00B7 ${it.name}" } ?: countText
    }
    is ConversationsUiState.Empty -> stringResource(
        if (uiState.hasActiveProvider) R.string.home_status_ready else R.string.home_status_no_provider
    )
    else -> null
}

/** Shows [event] until it is over, then runs what belongs to how it ended. */
internal suspend fun SnackbarHostState.show(event: ConversationsEvent.ShowSnackbar) {
    // Snackbars queue. One with an action must not wait behind the previous one; a confirmation
    // must not end an Undo early, as that makes its delete final, and would be stale after it.
    if (event.actionLabel != null) {
        currentSnackbarData?.dismiss()
    } else if (event.isConfirmation && currentSnackbarData?.visuals?.actionLabel != null) {
        return
    }
    var actionTaken = false
    try {
        actionTaken = showSnackbar(
            message = event.message,
            actionLabel = event.actionLabel,
            duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
        ) == SnackbarResult.ActionPerformed
    } finally {
        // Also reached when the screen, and the snackbar with it, goes away.
        if (actionTaken) event.onAction?.invoke() else event.onDismissed?.invoke()
    }
}

/** Rows of the main list can be pinned; branches nested under a chat and archived chats cannot. */
private fun ConversationsUiState.canPin(conversation: com.materialchat.domain.model.Conversation): Boolean =
    this is ConversationsUiState.Success &&
        conversationGroups.any { it.parent.conversation.id == conversation.id }

/** The chat with this [id] as the list shows it now, among chats, archived chats and their branches. */
private fun ConversationsUiState.findConversation(id: String): com.materialchat.domain.model.Conversation? =
    findConversationItem(id)?.conversation

private fun ConversationsUiState.findConversationItem(id: String): ConversationUiItem? {
    if (this !is ConversationsUiState.Success) return null
    return (conversationGroups + archivedConversationGroups)
        .flatMap { it.branches + it.parent }
        .find { it.conversation.id == id }
}

/**
 * The results that [home] lists too: a chat hidden while its delete can still be undone, or
 * deleted since the search ran, must not be opened from here.
 */
internal fun SearchUiState.onlyChatsOf(home: ConversationsUiState): SearchUiState {
    if (this !is SearchUiState.Results) return this
    if (home !is ConversationsUiState.Success && home !is ConversationsUiState.Empty) return this
    val listed = results.filter { home.findConversation(it.conversationId) != null }
    return when {
        listed.size == results.size -> this
        listed.isEmpty() -> SearchUiState.Empty(query)
        else -> copy(results = listed, totalResults = listed.size)
    }
}

/** Scales content that is wider than its place (large text, a narrow phone) down to it, instead of cutting it. */
private fun Modifier.scaleDownToFit(originX: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
    val fit = if (placeable.width > constraints.maxWidth) constraints.maxWidth.toFloat() / placeable.width else 1f
    val width = minOf(placeable.width, constraints.maxWidth)
    layout(width, placeable.height) {
        placeable.placeWithLayer(((width - placeable.width) * originX).roundToInt(), 0) {
            scaleX = fit
            scaleY = fit
            transformOrigin = TransformOrigin(originX, 0.5f)
        }
    }
}

private fun Modifier.shrinkWidth(factor: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val width = (placeable.width * factor.coerceIn(0f, 1f)).roundToInt()
    layout(width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

@Composable
private fun ConversationsContent(
    uiState: ConversationsUiState,
    paddingValues: PaddingValues,
    chatsListState: androidx.compose.foundation.lazy.LazyListState,
    archiveListState: androidx.compose.foundation.lazy.LazyListState,
    onConversationClick: (String) -> Unit,
    onConversationLongClick: (ConversationUiItem) -> Unit = {},
    onConversationDelete: (com.materialchat.domain.model.Conversation) -> Unit,
    onConversationArchiveToggle: (com.materialchat.domain.model.Conversation) -> Unit,
    onSelectFilter: (ConversationListFilter) -> Unit,
    onConversationSwipeRight: (com.materialchat.domain.model.Conversation) -> Unit = {},
    onCreateConversation: () -> Unit,
    onRetry: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onToggleGroupExpanded: (String) -> Unit = {}
) {
    // M3 Expressive: Rounded container wrapping main content
    // Fill entire screen and use content padding inside
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = paddingValues.calculateTopPadding())
            .sideInsetsPadding(),
        shape = ExpressiveShapes.ScreenContainer,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            when (uiState) {
                is ConversationsUiState.Loading -> {
                    LoadingContent(modifier = Modifier.weight(1f))
                }
                is ConversationsUiState.Empty -> {
                    EmptyContent(
                        hasActiveProvider = uiState.hasActiveProvider,
                        onCreateConversation = onCreateConversation,
                        onNavigateToSettings = onNavigateToSettings,
                        modifier = Modifier.weight(1f)
                    )
                }
                is ConversationsUiState.Success -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ConversationFilterBar(
                            selectedFilter = uiState.selectedFilter,
                            archivedCount = uiState.archivedConversationGroups.size,
                            onSelectFilter = onSelectFilter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                        // The two lists lie next to each other, like their pills.
                        AnimatedContent(
                            targetState = uiState.selectedFilter,
                            transitionSpec = {
                                val side = if (targetState == ConversationListFilter.ARCHIVED) 1 else -1
                                (fadeIn(ExpressiveMotion.Effects.alpha()) +
                                    slideInHorizontally(ExpressiveMotion.Spatial.container()) { side * it / 5 })
                                    .togetherWith(
                                        fadeOut(ExpressiveMotion.Effects.fast()) +
                                            slideOutHorizontally(ExpressiveMotion.Spatial.container()) { -side * it / 5 }
                                    )
                            },
                            label = "homeList",
                            modifier = Modifier.weight(1f)
                        ) { filter ->
                            val showingArchived = filter == ConversationListFilter.ARCHIVED
                            val listState = if (showingArchived) archiveListState else chatsListState
                            val displayedGroups = if (showingArchived) {
                                uiState.archivedConversationGroups
                            } else {
                                uiState.conversationGroups
                            }
                            val displayedConversations = if (showingArchived) {
                                uiState.archivedConversations
                            } else {
                                uiState.conversations
                            }

                            if (displayedGroups.isNotEmpty()) {
                                GroupedConversationList(
                                    groups = displayedGroups,
                                    listState = listState,
                                    onConversationClick = onConversationClick,
                                    onConversationLongClick = onConversationLongClick,
                                    onConversationDelete = onConversationDelete,
                                    onConversationArchiveToggle = onConversationArchiveToggle,
                                    onConversationSwipeRight = onConversationSwipeRight,
                                    onToggleGroupExpanded = onToggleGroupExpanded,
                                    hapticsEnabled = uiState.hapticsEnabled,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (displayedConversations.isNotEmpty()) {
                                ConversationList(
                                    conversations = displayedConversations,
                                    listState = listState,
                                    onConversationClick = onConversationClick,
                                    onConversationLongClick = onConversationLongClick,
                                    onConversationDelete = onConversationDelete,
                                    onConversationArchiveToggle = onConversationArchiveToggle,
                                    onConversationSwipeRight = onConversationSwipeRight,
                                    hapticsEnabled = uiState.hapticsEnabled,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                FilteredEmptyContent(
                                    filter = filter,
                                    hasActiveProvider = uiState.activeProvider != null,
                                    hasArchivedChats = uiState.archivedConversationGroups.isNotEmpty(),
                                    onCreateConversation = onCreateConversation,
                                    onNavigateToSettings = onNavigateToSettings,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
                is ConversationsUiState.Error -> {
                    LoadErrorContent(
                        title = "Chats could not be loaded",
                        message = "Something went wrong while reading your chats",
                        onRetry = onRetry,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConversationMetadataDialog(
    item: ConversationUiItem,
    onTogglePinned: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val conversation = item.conversation
    val titleModel = conversation.titleGeneratedByModel
    val titleSource = if (!titleModel.isNullOrBlank()) {
        listOfNotNull(item.titleProviderName, titleModel).joinToString(" · ")
    } else {
        "Not recorded yet. Generate the title again to capture the source"
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        shape = ExpressiveShapes.Dialog,
        title = { Text("Chat info") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetadataRow("Title", listOfNotNull(conversation.icon, conversation.title).joinToString(" "))
                conversation.summary?.let { MetadataRow("About", ChatLabelLine.shownSummary(it)) }
                MetadataRow("Provider", item.providerName)
                MetadataRow("Chat model", conversation.modelName)
                MetadataRow("Title generated by", titleSource)
                conversation.titleGeneratedAt?.let {
                    MetadataRow("Title generated", formatMetadataTime(it))
                }
                MetadataRow("Created", formatMetadataTime(conversation.createdAt))
                MetadataRow("Updated", formatMetadataTime(conversation.updatedAt))
                MetadataRow("State", when {
                    conversation.isArchived -> "Archived"
                    conversation.isBranch -> "Branch chat"
                    conversation.isEphemeral -> "Temporary chat"
                    else -> "Active chat"
                })
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, colors = dialogActionButtonColors()) {
                Text("Done")
            }
        },
        dismissButton = onTogglePinned?.let { toggle ->
            {
                TextButton(onClick = toggle, colors = dialogActionButtonColors()) {
                    Text(if (conversation.isPinned) "Unpin" else "Pin to top")
                }
            }
        }
    )
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            // Theme-resolved against the dialog container: primary reads 4.1:1 on light VIOLET/CITRUS.
            color = MaterialTheme.colorScheme.dialogActionColor()
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun formatMetadataTime(timestamp: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
}

/**
 * Chats / Archive switch as one M3 Expressive connected button group: the selected
 * segment morphs its shape and the pressed one its width on the shared spatial spring.
 * The archived count stays in the label so no information is lost.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConversationFilterBar(
    selectedFilter: ConversationListFilter,
    archivedCount: Int,
    onSelectFilter: (ConversationListFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticFeedback()
    val activeSelected = selectedFilter == ConversationListFilter.ACTIVE
    val archivedSelected = selectedFilter == ConversationListFilter.ARCHIVED
    val archiveLabel = if (archivedCount > 0) "Archive ($archivedCount)" else "Archive"
    val glass = glassScope()
    if (glass != null) {
        // One pass for both; they do not merge, because merging glass costs more on every scroll frame.
        val neighbours = remember { GlassNeighbours(2) }
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                Triple(ConversationListFilter.ACTIVE, "Chats", Icons.Outlined.ChatBubbleOutline),
                Triple(ConversationListFilter.ARCHIVED, archiveLabel, Icons.Outlined.Archive)
            ).forEachIndexed { place, (filter, label, icon) ->
                val chosen = selectedFilter == filter
                glass.GlassButton(
                    onClick = {
                        if (!chosen) {
                            haptics.perform(HapticPattern.CLICK)
                            onSelectFilter(filter)
                        }
                    },
                    containerColor = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    cornerRadius = if (chosen) 24.dp else 14.dp,
                    neighbours = neighbours,
                    place = place,
                    minContrast = GLASS_TEXT_CONTRAST,
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            role = Role.RadioButton
                            selected = chosen
                        }
                ) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        return
    }
    val activeSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val archivedSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

    androidx.compose.material3.ButtonGroup(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(
            androidx.compose.material3.ButtonGroupDefaults.ConnectedSpaceBetween
        )
    ) {
        androidx.compose.material3.ToggleButton(
            checked = activeSelected,
            onCheckedChange = {
                if (!activeSelected) {
                    haptics.perform(HapticPattern.CLICK)
                    onSelectFilter(ConversationListFilter.ACTIVE)
                }
            },
            modifier = Modifier
                .weight(1f)
                .semantics { role = Role.RadioButton }
                .animateWidth(activeSource),
            shapes = androidx.compose.material3.ButtonGroupDefaults.connectedLeadingButtonShapes(),
            interactionSource = activeSource,
            colors = androidx.compose.material3.ToggleButtonDefaults.toggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(
                imageVector = Icons.Outlined.ChatBubbleOutline,
                contentDescription = null,
                modifier = Modifier.size(androidx.compose.material3.ToggleButtonDefaults.IconSize)
            )
            Spacer(modifier = Modifier.width(androidx.compose.material3.ToggleButtonDefaults.IconSpacing))
            Text(text = "Chats", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        androidx.compose.material3.ToggleButton(
            checked = archivedSelected,
            onCheckedChange = {
                if (!archivedSelected) {
                    haptics.perform(HapticPattern.CLICK)
                    onSelectFilter(ConversationListFilter.ARCHIVED)
                }
            },
            modifier = Modifier
                .weight(1f)
                .semantics { role = Role.RadioButton }
                .animateWidth(archivedSource),
            shapes = androidx.compose.material3.ButtonGroupDefaults.connectedTrailingButtonShapes(),
            interactionSource = archivedSource,
            colors = androidx.compose.material3.ToggleButtonDefaults.toggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(
                imageVector = Icons.Outlined.Archive,
                contentDescription = null,
                modifier = Modifier.size(androidx.compose.material3.ToggleButtonDefaults.IconSize)
            )
            Spacer(modifier = Modifier.width(androidx.compose.material3.ToggleButtonDefaults.IconSpacing))
            Text(
                text = archiveLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingContent(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        LoadingIndicator(
            modifier = Modifier.size(ExpressiveSizes.IndicatorHero),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun EmptyContent(
    hasActiveProvider: Boolean,
    onCreateConversation: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    HomeEmptyState(
        headline = "No chats yet",
        supportingText = if (hasActiveProvider) {
            "Tap the button below to start a new chat"
        } else {
            "Add an AI provider in settings to get started"
        },
        icon = Icons.Outlined.ChatBubbleOutline,
        accent = EmptyStateAccent.Primary,
        action = if (hasActiveProvider) {
            EmptyStateAction(stringResource(R.string.home_empty_action_start_chat), onCreateConversation)
        } else {
            EmptyStateAction("Go to settings", onNavigateToSettings)
        },
        modifier = modifier
    )
}

@Composable
private fun FilteredEmptyContent(
    filter: ConversationListFilter,
    hasActiveProvider: Boolean,
    hasArchivedChats: Boolean,
    onCreateConversation: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val archived = filter == ConversationListFilter.ARCHIVED
    val body = when {
        archived -> "Swipe any chat and tap Archive to keep it out of your main list."
        hasArchivedChats -> "Your archived chats are tucked away. Start a new chat or switch to Archive."
        hasActiveProvider -> "Tap the button below to start a new chat"
        else -> "Add an AI provider in settings to get started"
    }
    val action = when {
        archived -> null
        hasActiveProvider -> EmptyStateAction(
            label = stringResource(R.string.home_empty_action_start_chat),
            onClick = onCreateConversation
        )
        else -> EmptyStateAction(label = "Go to settings", onClick = onNavigateToSettings)
    }

    HomeEmptyState(
        headline = if (archived) "No archived chats" else "No active chats",
        supportingText = body,
        icon = if (archived) Icons.Outlined.Archive else Icons.Outlined.ChatBubbleOutline,
        accent = if (archived) EmptyStateAccent.Secondary else EmptyStateAccent.Primary,
        action = action,
        modifier = modifier
    )
}

@Composable
private fun ConversationScrollHaptics(
    listState: androidx.compose.foundation.lazy.LazyListState,
    hapticsEnabled: Boolean
) {
    val haptics = rememberHapticFeedback()
    val density = LocalDensity.current
    val tickPx = remember(density) {
        with(density) { 28.dp.toPx().roundToInt().coerceAtLeast(1) }
    }
    var lastTickBucket by remember(listState) { mutableIntStateOf(Int.MIN_VALUE) }

    LaunchedEffect(listState, hapticsEnabled, tickPx) {
        var lastTickAt = 0L
        snapshotFlow {
            if (!listState.isScrollInProgress) {
                null
            } else {
                val firstVisibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull()
                val approximateItemSize = firstVisibleItem?.size?.coerceAtLeast(tickPx) ?: tickPx * 3
                ((listState.firstVisibleItemIndex * approximateItemSize) +
                    listState.firstVisibleItemScrollOffset) / tickPx
            }
        }.collect { bucket ->
            if (bucket == null) {
                lastTickBucket = Int.MIN_VALUE
                return@collect
            }
            if (lastTickBucket == Int.MIN_VALUE) {
                lastTickBucket = bucket
                return@collect
            }
            if (bucket != lastTickBucket) {
                lastTickBucket = bucket
                // In a fling this would be one vibrator call per frame.
                val now = SystemClock.elapsedRealtime()
                if (now - lastTickAt >= TICK_HAPTIC_MIN_INTERVAL_MS) {
                    lastTickAt = now
                    haptics.perform(HapticPattern.SEGMENT_TICK, hapticsEnabled)
                }
            }
        }
    }
}

@Composable
private fun ConversationList(
    conversations: List<ConversationUiItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onConversationClick: (String) -> Unit,
    onConversationLongClick: (ConversationUiItem) -> Unit = {},
    onConversationDelete: (com.materialchat.domain.model.Conversation) -> Unit,
    onConversationArchiveToggle: (com.materialchat.domain.model.Conversation) -> Unit,
    onConversationSwipeRight: (com.materialchat.domain.model.Conversation) -> Unit = {},
    hapticsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticFeedback()
    val entrance = rememberStaggeredEntranceState()
    ConversationScrollHaptics(listState = listState, hapticsEnabled = hapticsEnabled)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 24.dp,
                top = 16.dp,
                bottom = listBottomClearance() // clears the floating toolbar and its "+"
            ),
            verticalArrangement = Arrangement.spacedBy(SegmentedRowShapes.Gap)
        ) {
            itemsIndexed(
                items = conversations,
                key = { _, item -> item.conversation.id },
                contentType = { _, item -> item.conversation.isArchived }
            ) { index, conversationItem ->
            val baseCorners = SegmentedRowShapes.corners(index = index, count = conversations.size)
            SwipeToDeleteBox(
                onDelete = { onConversationDelete(conversationItem.conversation) },
                hapticsEnabled = hapticsEnabled,
                onArchive = { onConversationArchiveToggle(conversationItem.conversation) },
                isArchived = conversationItem.conversation.isArchived,
                onSwipeRight = { onConversationSwipeRight(conversationItem.conversation) },
                baseCorners = baseCorners,
                activeCorners = SegmentedRowShapes.Pressed,
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(index = index, state = entrance)
                    .animateItem(
                        fadeInSpec = ExpressiveMotion.ListItem.FadeIn,
                        fadeOutSpec = ExpressiveMotion.ListItem.FadeOut,
                        placementSpec = ExpressiveMotion.ListItem.Placement
                    )
            ) {
                ConversationItem(
                    conversationItem = conversationItem,
                    onClick = {
                        haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                        onConversationClick(conversationItem.conversation.id)
                    },
                    onLongClick = { onConversationLongClick(conversationItem) },
                    corners = baseCorners
                )
            }
            }
        }

        ExpressiveFastScrollBar(
            listState = listState,
            dragLabelProvider = { index ->
                conversations.getOrNull(index)?.conversation?.let { fastScrollDateLabel(it.archiveTime ?: it.updatedAt) }
            },
            dragLabelMinWidth = 124.dp,
            dragLabelMaxWidth = 228.dp,
            dragLabelMinHeight = 64.dp,
            hapticsEnabled = hapticsEnabled,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = 16.dp, bottom = listBottomClearance(), end = 2.dp)
        )
    }
}

/**
 * Shows a chat that becomes the first row (pinned, restored, just answered) to a reader who is at
 * the top. A keyed list otherwise stays on the row that used to be first, hiding the new one above.
 */
@Composable
private fun KeepListAtTop(listState: androidx.compose.foundation.lazy.LazyListState, firstId: String?) {
    val shownFirst = remember(listState) { arrayOf(firstId) }
    // After composition but before the list is measured, which is when it would move away.
    SideEffect {
        if (shownFirst[0] != firstId) {
            shownFirst[0] = firstId
            if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
                listState.requestScrollToItem(0)
            }
        }
    }
}

/**
 * Displays a grouped list of conversations with expandable branch sections.
 * Uses M3 Expressive animations for expand/collapse.
 */
@Composable
internal fun GroupedConversationList(
    groups: List<ConversationGroupUiItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onConversationClick: (String) -> Unit,
    onConversationLongClick: (ConversationUiItem) -> Unit = {},
    onConversationDelete: (com.materialchat.domain.model.Conversation) -> Unit,
    onConversationArchiveToggle: (com.materialchat.domain.model.Conversation) -> Unit,
    onConversationSwipeRight: (com.materialchat.domain.model.Conversation) -> Unit = {},
    onToggleGroupExpanded: (String) -> Unit,
    hapticsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val entrance = rememberStaggeredEntranceState()
    ConversationScrollHaptics(listState = listState, hapticsEnabled = hapticsEnabled)
    KeepListAtTop(listState = listState, firstId = groups.firstOrNull()?.parent?.conversation?.id)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 24.dp,
                top = 16.dp,
                bottom = listBottomClearance() // clears the floating toolbar and its "+"
            ),
            verticalArrangement = Arrangement.spacedBy(SegmentedRowShapes.Gap)
        ) {
            itemsIndexed(
                items = groups,
                key = { _, group -> group.parent.conversation.id },
                contentType = { _, group -> group.parent.conversation.isArchived }
            ) { index, group ->
            // Pinned chats form their own stack above the rest (the archive keeps one stack).
            fun pinnedAt(i: Int) =
                groups.getOrNull(i)?.parent?.conversation?.let { it.isPinned && !it.isArchived } ?: false
            val startsUnpinned = !pinnedAt(index) && pinnedAt(index - 1)
            val isFirst = index == 0 || startsUnpinned
            val isLast = index == groups.lastIndex || (pinnedAt(index) && !pinnedAt(index + 1))

            ExpandableConversationGroup(
                group = group,
                onParentClick = onConversationClick,
                onBranchClick = onConversationClick,
                onParentLongClick = onConversationLongClick,
                onBranchLongClick = onConversationLongClick,
                onExpandToggle = onToggleGroupExpanded,
                onDelete = onConversationDelete,
                onArchiveToggle = onConversationArchiveToggle,
                onSwipeRight = onConversationSwipeRight,
                cornerRadius = SegmentedRowShapes.OuterRadius,
                seamRadius = SegmentedRowShapes.InnerRadius,
                showDivider = false,
                isFirst = isFirst,
                isLast = isLast,
                hapticsEnabled = hapticsEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(index = index, state = entrance)
                    .animateItem(
                        fadeInSpec = ExpressiveMotion.ListItem.FadeIn,
                        fadeOutSpec = ExpressiveMotion.ListItem.FadeOut,
                        placementSpec = ExpressiveMotion.ListItem.Placement
                    )
                    .padding(top = if (startsUnpinned) 12.dp else 0.dp)
            )
            }
        }

        // Chats and Archive scroll separately; the bar follows one list for its whole life.
        key(listState) {
            ExpressiveFastScrollBar(
                listState = listState,
                dragLabelProvider = { index ->
                    groups.getOrNull(index)?.parent?.conversation?.let { fastScrollDateLabel(it.archiveTime ?: it.updatedAt) }
                },
                dragLabelMinWidth = 124.dp,
                dragLabelMaxWidth = 228.dp,
                dragLabelMinHeight = 64.dp,
                hapticsEnabled = hapticsEnabled,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 16.dp, bottom = listBottomClearance(), end = 2.dp)
            )
        }
    }
}

/**
 * Content displayed when search is active.
 * Shows search results, loading state, or empty state.
 */
@Composable
internal fun SearchContent(
    searchState: SearchUiState,
    paddingValues: PaddingValues,
    onResultClick: (String) -> Unit,
    onRetry: () -> Unit,
    onResultLongClick: (String) -> Unit = {}
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = paddingValues.calculateTopPadding())
            .sideInsetsPadding(),
        shape = ExpressiveShapes.ScreenContainer,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        when (searchState) {
            is SearchUiState.Idle -> {
                SearchNotice(
                    icon = Icons.Default.Search,
                    title = "Search your chats",
                    body = "Find them by title or message content"
                )
            }
            is SearchUiState.Loading -> {
                SearchLoadingContent()
            }
            is SearchUiState.Results -> {
                SearchResultsList(
                    results = searchState.results,
                    onResultClick = onResultClick,
                    onResultLongClick = onResultLongClick
                )
            }
            is SearchUiState.Empty -> {
                SearchNotice(
                    icon = Icons.Outlined.SearchOff,
                    title = "No results found",
                    body = "No chats match \"${searchState.query}\""
                )
            }
            is SearchUiState.Error -> {
                // The one error family (W6 audit #10): the same card every load error draws.
                ErrorContent(
                    title = SEARCH_ERROR_HEADLINE,
                    message = searchState.message,
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxSize().padding(bottom = listBottomClearance())
                )
            }
        }
    }
}

/** The search screen when it has nothing to list: same tonal shape as the home empty state. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchNotice(icon: ImageVector, title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            // Centre in what is left above the keyboard, or above the bottom bar when it is closed.
            .windowInsetsPadding(WindowInsets(bottom = listBottomClearance()).union(WindowInsets.ime))
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, top = 32.dp, end = 32.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchLoadingContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        LoadingIndicator(
            modifier = Modifier.size(ExpressiveSizes.IndicatorHero),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SearchResultsList(
    results: List<com.materialchat.ui.screens.search.SearchResultUiItem>,
    onResultClick: (String) -> Unit,
    onResultLongClick: (String) -> Unit
) {
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // The keyboard covers the toolbar and the last results while it is open. As insets, its
        // height is read during layout, so the results are not recomposed while it moves.
        contentPadding = WindowInsets(16.dp, 16.dp, 16.dp, listBottomClearance())
            .union(WindowInsets.ime.add(WindowInsets(bottom = HomeListInsets.RowGap)))
            .asPaddingValues(),
        verticalArrangement = Arrangement.spacedBy(SegmentedRowShapes.Gap)
    ) {
        itemsIndexed(
            items = results,
            key = { _, item -> item.id },
            contentType = { _, _ -> "searchResult" }
        ) { index, item ->
            SearchResultItem(
                item = item,
                corners = SegmentedRowShapes.corners(index, results.size),
                onClick = { onResultClick(item.conversationId) },
                onLongClick = { onResultLongClick(item.conversationId) },
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = ExpressiveMotion.ListItem.FadeIn,
                        fadeOutSpec = ExpressiveMotion.ListItem.FadeOut,
                        placementSpec = ExpressiveMotion.ListItem.Placement
                    )
            )
        }
    }
}

/** Headline of the search error card; the body is `SearchViewModel.SEARCH_UNAVAILABLE`. */
private const val SEARCH_ERROR_HEADLINE = "Could not search"
