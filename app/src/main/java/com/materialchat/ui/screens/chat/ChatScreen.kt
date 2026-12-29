package com.materialchat.ui.screens.chat

import com.materialchat.domain.model.AiModel
import com.materialchat.ui.screens.chat.components.titleOf
import androidx.compose.runtime.CompositionLocalProvider
import com.materialchat.ui.screens.chat.components.MessageOrigin
import com.materialchat.ui.screens.chat.components.LocalMessageOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.unit.Dp
import com.materialchat.ui.glass.NoGlass
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.materialchat.ui.components.ErrorContent
import com.materialchat.ui.components.ErrorContentCopy
import com.materialchat.ui.components.ExpressiveSnackbar
import androidx.compose.runtime.Composable
import com.materialchat.ui.components.sideInsetsPadding
import com.materialchat.ui.glass.GlassHost
import com.materialchat.ui.theme.LocalGlassControls
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialchat.domain.model.Attachment
import com.materialchat.util.AttachmentImporter
import com.materialchat.util.AttachmentLimits
import com.materialchat.util.CameraCapture
import com.materialchat.domain.model.ChatVsPhase
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.util.normalizeStreamingTextBoundary
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.components.isShortScreen
import com.materialchat.ui.components.warmMarkdownCache
import com.materialchat.ui.screens.bookmarks.components.AddBookmarkSheet
import com.materialchat.ui.screens.chat.components.ChatEmptyState
import com.materialchat.ui.screens.chat.components.ChatErrorCopy
import com.materialchat.ui.screens.chat.components.ChatEmptyStateCopy
import com.materialchat.ui.screens.chat.components.ChatTopBar
import com.materialchat.ui.screens.chat.components.MessageArrivalTracker
import com.materialchat.ui.screens.chat.components.chatEmptyStateCopy
import com.materialchat.ui.screens.chat.components.rememberChatHeaderScrollState
import com.materialchat.ui.screens.chat.components.rememberChatListFlingBehavior
import com.materialchat.ui.screens.chat.components.ChatBackHandling
import com.materialchat.ui.screens.chat.components.chatBackTransform
import com.materialchat.ui.screens.chat.components.resolveChatBackHandling
import com.materialchat.ui.screens.chat.components.ExportBottomSheet
import com.materialchat.ui.screens.chat.components.FusionModelSelector
import com.materialchat.ui.screens.chat.components.FusionProgressView
import com.materialchat.ui.screens.chat.components.MessageBubble
import com.materialchat.ui.screens.chat.components.ModelCard
import com.materialchat.ui.screens.chat.components.VsActions
import com.materialchat.ui.screens.chat.components.VsQuestion
import com.materialchat.ui.screens.chat.components.VsReplySlot
import com.materialchat.ui.screens.chat.components.MessageInput
import com.materialchat.ui.screens.chat.components.DateSeparator
import com.materialchat.ui.screens.chat.components.ScrollToBottomFab
import com.materialchat.ui.screens.chat.components.HoldListPositionAcrossTopInset
import com.materialchat.ui.screens.chat.components.StreamingArrivalBar
import com.materialchat.ui.screens.chat.components.StreamingArrivalPhase
import com.materialchat.ui.screens.chat.components.shouldShowDateSeparator
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.layout.onSizeChanged

private const val TAG = "ChatScreen"

/** How long after a stream delta the arrival bar keeps its full wave. */
private const val ARRIVAL_WINDOW_MS = 650L
private const val REVEAL_FOLLOW_TAIL_MS = 5_000L

/**
 * Maximum number of image attachments per message.
 */
private const val MAX_ATTACHMENTS = AttachmentLimits.MAX_PER_MESSAGE

/**
 * Main chat screen showing the conversation with the AI.
 *
 * Features:
 * - Message list with user and assistant bubbles
 * - Message input field with send button
 * - Streaming indicator during AI response
 * - Model picker in top bar
 * - Export functionality
 * - Image attachment support
 * - Branch conversation from any message
 *
 * @param onNavigateBack Callback to navigate back to conversations
 * @param onNavigateToBranch Callback to navigate to a branched conversation
 * @param viewModel The ViewModel for this screen
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onNavigateBack: () -> Unit,
    onNavigateToBranch: (String, Boolean, String?) -> Unit = { _, _, _ -> },
    onNavigateToCanvas: (com.materialchat.domain.model.CanvasArtifact) -> Unit = {},
    onNavigateToMindMap: (String) -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Started, not resumed: a page is resumed only when its opening animation ends, and a chat left
    // before that kept its "New answer" dot.
    LifecycleStartEffect(viewModel) {
        viewModel.onScreenShown()
        onStopOrDispose { viewModel.onScreenHidden() }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboardManager = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptics = rememberHapticFeedback()

    // Image picker launcher (multi-select, bounded by MAX_ATTACHMENTS)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_ATTACHMENTS)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val currentState = uiState
        val existing = (currentState as? ChatUiState.Success)?.pendingAttachments?.size ?: 0
        val room = AttachmentLimits.room(existing)
        if (room == 0) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(AttachmentLimits.limitNotice())
            }
            return@rememberLauncherForActivityResult
        }
        val accepted = uris.take(room)
        val dropped = uris.size - accepted.size
        coroutineScope.launch {
            var firstFailure: String? = null
            accepted.forEach { selectedUri ->
                when (val result = AttachmentImporter.import(context, selectedUri)) {
                    is AttachmentImporter.ImportResult.Success -> viewModel.addAttachment(result.attachment)
                    is AttachmentImporter.ImportResult.Failure -> if (firstFailure == null) firstFailure = result.reason
                }
            }
            when {
                firstFailure != null -> snackbarHostState.showSnackbar(firstFailure!!)
                dropped > 0 -> snackbarHostState.showSnackbar(AttachmentLimits.skippedNotice(dropped))
            }
        }
    }

    // Camera capture: the camera app writes into our attachment directory, so a successful
    // result is already a file we own. A cancelled capture deletes the empty target.
    // Saved: turning the phone inside the camera restarts this screen, and the photo was lost.
    var cameraTargetPath by rememberSaveable { mutableStateOf<String?>(null) }
    var isModelCardOpen by rememberSaveable { mutableStateOf(false) }
    // The provider whose chip was tapped, or null for the whole list.
    var modelCardProvider by rememberSaveable { mutableStateOf<String?>(null) }
    var modelCardOpensOnVs by rememberSaveable { mutableStateOf(false) }
    // The reply whose button opened the card, or null.
    var modelCardReplyId by rememberSaveable { mutableStateOf<String?>(null) }
    // Ids of the two models that both answer the next message.
    var nextVs by rememberSaveable { mutableStateOf<List<String>?>(null) }
    fun openModelCard(provider: String? = null, onVs: Boolean = false, replyId: String? = null) {
        modelCardProvider = provider
        modelCardOpensOnVs = onVs
        modelCardReplyId = replyId
        isModelCardOpen = true
    }
    val vsActions = remember(viewModel) {
        VsActions(
            onVote = viewModel::voteVs,
            onShown = viewModel::onVsAnswerShown,
            onRetry = viewModel::retryVs,
            onClose = viewModel::closeVs
        )
    }
    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { captured: Boolean ->
        val file = cameraTargetPath?.let(::File)
        cameraTargetPath = null
        if (!captured || file == null) {
            CameraCapture.discard(file)
            return@rememberLauncherForActivityResult
        }
        val currentState = uiState
        val existing = (currentState as? ChatUiState.Success)?.pendingAttachments?.size ?: 0
        if (!AttachmentLimits.hasRoom(existing)) {
            CameraCapture.discard(file)
            coroutineScope.launch {
                snackbarHostState.showSnackbar(AttachmentLimits.limitNotice())
            }
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            when (val result = AttachmentImporter.import(context, Uri.fromFile(file))) {
                is AttachmentImporter.ImportResult.Success -> viewModel.addAttachment(result.attachment)
                is AttachmentImporter.ImportResult.Failure -> {
                    CameraCapture.discard(file)
                    snackbarHostState.showSnackbar(result.reason)
                }
            }
        }
    }

    // Handle events
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ChatEvent.NavigateBack -> {
                    onNavigateBack()
                }
                is ChatEvent.ShowSnackbar -> {
                    coroutineScope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = event.message,
                            actionLabel = event.actionLabel,
                            duration = if (event.actionLabel != null) {
                                SnackbarDuration.Long
                            } else {
                                SnackbarDuration.Short
                            }
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            event.onAction?.invoke()
                        }
                    }
                }
                is ChatEvent.MessageCopied -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Message copied")
                    }
                }
                is ChatEvent.ModelChanged -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Switched to ${event.modelName}")
                    }
                }
                is ChatEvent.ShowExportOptions -> {
                    // Now handled via UI state
                    viewModel.showExportOptions()
                }
                is ChatEvent.HideExportOptions -> {
                    viewModel.hideExportOptions()
                }
                is ChatEvent.ShareContent -> {
                    // Create a temporary file and share it
                    try {
                        val cacheDir = File(context.cacheDir, "exports")
                        cacheDir.mkdirs()
                        val file = File(cacheDir, event.filename)
                        file.writeText(event.content)

                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )

                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = event.mimeType
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }

                        context.startActivity(
                            Intent.createChooser(shareIntent, "Export chat")
                        )
                    } catch (_: Exception) {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(ChatErrorCopy.COULD_NOT_SHARE)
                        }
                    }
                }
                is ChatEvent.ScrollToBottom -> {
                    val currentState = uiState
                    if (currentState is ChatUiState.Success && currentState.messages.isNotEmpty()) {
                        coroutineScope.launch {
                            listState.animateScrollToItem(currentState.messages.size - 1)
                        }
                    }
                }
                is ChatEvent.NavigateToBranch -> {
                    // Haptic feedback for successful branch
                    val currentState = uiState
                    val hapticsEnabled = (currentState as? ChatUiState.Success)?.hapticsEnabled ?: true
                    if (hapticsEnabled) {
                        haptics.perform(HapticPattern.CONFIRM, true)
                    }
                    if (!event.autoSend) {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Chat branched")
                        }
                    }
                    onNavigateToBranch(event.conversationId, event.autoSend, event.overrideModel)
                }
            }
        }
    }

    val isEphemeral = (uiState as? ChatUiState.Success)?.isEphemeral == true
    var composerHeightPx by remember { mutableIntStateOf(0) }
    // How much room a notice like "Message copied" takes above the composer; 0 without one.
    var noticeHeightPx by remember { mutableIntStateOf(0) }

    // Predictive back. A normal conversation never intercepts the gesture: the NavHost pops the
    // chat itself, so the system's native predictive-back animation plays. Only a temporary
    // conversation intercepts (it has to delete itself or, mid-stream, become a normal chat
    // before leaving); there the gesture drives the screen transform and the cleanup runs on
    // commit, with a spring back to rest on cancel.
    val backProgress = remember { Animatable(0f) }
    PredictiveBackHandler(
        enabled = resolveChatBackHandling(isEphemeral) == ChatBackHandling.InterceptForEphemeralCleanup
    ) { progress ->
        try {
            progress.collect { event -> backProgress.snapTo(event.progress) }
            viewModel.navigateBack()
        } catch (_: kotlin.coroutines.cancellation.CancellationException) {
            backProgress.animateTo(0f, animationSpec = ExpressiveMotion.Spatial.default())
        }
    }

    val shortScreen = isShortScreen()
    val headerScrollState = rememberChatHeaderScrollState(startCollapsed = shortScreen)
    val openConversationId = (uiState as? ChatUiState.Success)?.conversationId
    LaunchedEffect(openConversationId, shortScreen) {
        // A freshly opened conversation starts with the masthead unfolded, unless the phone lies
        // on its side: there it would take the room of the messages.
        headerScrollState.reset(collapsed = shortScreen)
    }

    val headerOpen = headerOpenness(headerScrollState.isCollapsed)
    val page = MaterialTheme.colorScheme.surfaceContainerLow
    val behindHeader = animateColorAsState(
        targetValue = if (isEphemeral) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "chatBehindHeader"
    )

    GlassHost(
        modifier = Modifier.graphicsLayer {
            val transform = chatBackTransform(backProgress.value)
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = size.width * transform.translationXFraction
            alpha = transform.alpha
        }
    ) { Scaffold(
        modifier = Modifier
            // Only an open header stands apart from the messages. Folded, all of it is one page.
            .drawBehind { drawRect(lerp(page, behindHeader.value, headerOpen.value)) }
            .nestedScroll(headerScrollState.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0), // Draw edge-to-edge
        topBar = {
            when (val state = uiState) {
                is ChatUiState.Success -> {
                    ChatTopBar(
                        title = state.conversationTitle,
                        icon = state.conversationIcon,
                        isEphemeral = state.isEphemeral,
                        isMemoryOff = state.isMemoryOff,
                        isArchived = state.isArchived,
                        modelName = state.modelName,
                        providerName = state.providerName,
                        isStreaming = state.isStreaming,
                        isModelCardOpen = isModelCardOpen,
                        beautifulModelNamesEnabled = state.beautifulModelNamesEnabled,
                        hasBranches = state.hasBranches,
                        contextWindowUsage = state.contextWindowUsage,
                        onNavigateBack = { viewModel.navigateBack() },
                        onExportClick = { viewModel.showExportOptions() },
                        onModelClick = { provider -> openModelCard(provider) },
                        onMindMapClick = { onNavigateToMindMap(state.conversationId) },
                        // A temporary chat never uses memory anyway.
                        canChangeMemory = state.messages.isEmpty() && !state.isEphemeral,
                        onMemoryOffChange = viewModel::setMemoryOff,
                        headerScrollState = headerScrollState
                    )
                }
                else -> {
                    ChatTopBar(
                        // Loading takes a moment; showing "Chat" first made the title flicker.
                        title = if (state is ChatUiState.Error) "Chat" else "",
                        isEphemeral = false,
                        isArchived = false,
                        modelName = "",
                        providerName = "",
                        isStreaming = false,
                        // A dead "Select model" chip stood here until the chat was loaded.
                        showModel = false,
                        onNavigateBack = { viewModel.navigateBack() },
                        onExportClick = { },
                        onModelClick = { },
                        headerScrollState = headerScrollState
                    )
                }
            }
        },
        snackbarHost = {
            // Same snackbar as home and settings (squircle, inverse surface, pill action with
            // the shared press physics) so chat no longer draws its own round variant.
            // Above the composer and the keyboard, which it used to cover or hide behind.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .padding(WindowInsets.ime.exclude(WindowInsets.navigationBars).asPaddingValues())
                    .then(
                        if (uiState is ChatUiState.Success && composerHeightPx > 0) {
                            Modifier.padding(bottom = with(LocalDensity.current) { composerHeightPx.toDp() })
                        } else {
                            Modifier.navigationBarsPadding()
                        }
                    )
                    .onSizeChanged { noticeHeightPx = it.height }
            ) { snackbarData ->
                ExpressiveSnackbar(snackbarData = snackbarData)
            }
        }
    ) { paddingValues ->
        when (val state = uiState) {
            is ChatUiState.Loading -> {
                LoadingContent(paddingValues = paddingValues)
            }
            is ChatUiState.Error -> {
                // Shared error card (W5 theme): error tile, headline, body, "Try again" first,
                // "Go back" second; the component pairs gate its colours on surfaceContainer.
                ErrorContent(
                    title = ErrorContentCopy.GENERIC_HEADLINE,
                    message = state.message,
                    onRetry = { viewModel.retry() },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    secondaryLabel = "Go back",
                    onSecondary = onNavigateBack
                )
            }
            is ChatUiState.Success -> {
                ChatContent(
                    state = state,
                    paddingValues = paddingValues,
                    listState = listState,
                    onInputChange = { viewModel.updateInputText(it) },
                    onSendMessage = {
                        val pair = nextVs
                        if (pair == null) viewModel.sendMessage()
                        else if (viewModel.startVs(pair[0], pair[1])) nextVs = null
                    },
                    onGenerateImage = { viewModel.generateImage() },
                    onCancelStreaming = { viewModel.cancelStreaming() },
                    vsActions = vsActions,
                    onCopyMessage = { content ->
                        clipboardManager.setText(AnnotatedString(content))
                        viewModel.copyMessage(content)
                    },
                    onRegenerateResponse = { viewModel.regenerateResponse() },
                    onBranchFromMessage = { messageId -> viewModel.branchFromMessage(messageId) },
                    onRedoWithModel = { messageId -> openModelCard(replyId = messageId) },
                    onCompareModels = { openModelCard(onVs = true) },
                    comparedModels = nextVs?.joinToString(" vs ") { id ->
                        val model = state.availableModels.find { it.id == id } ?: AiModel(id = id, providerId = "")
                        titleOf(model, state.beautifulModelNamesEnabled)
                    },
                    onClearCompared = { nextVs = null },
                    onBookmarkToggle = { messageId -> viewModel.toggleBookmark(messageId) },
                    onBookmarkLongPress = { messageId -> viewModel.showAddBookmarkSheet(messageId) },
                    bookmarkedMessageIds = state.bookmarkedMessageIds,
                    onNavigatePrevious = { siblingInfo ->
                        if (siblingInfo.currentIndex > 0) {
                            val prevId = siblingInfo.siblings[siblingInfo.currentIndex - 1].conversationId
                            viewModel.navigateToSibling(prevId, -1)
                        }
                    },
                    onNavigateNext = { siblingInfo ->
                        if (siblingInfo.currentIndex < siblingInfo.totalCount - 1) {
                            val nextId = siblingInfo.siblings[siblingInfo.currentIndex + 1].conversationId
                            viewModel.navigateToSibling(nextId, 1)
                        }
                    },
                    // At 4/4 the pills refuse before launching: the same limit notice the
                    // result handlers raise, without a round trip through the picker or the
                    // camera (W8 chat part 4; AttachmentLimits.hasRoom).
                    onAttachImage = {
                        val existing = (uiState as? ChatUiState.Success)?.pendingAttachments?.size ?: 0
                        if (!AttachmentLimits.hasRoom(existing)) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(AttachmentLimits.limitNotice())
                            }
                        } else {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    },
                    onTakePhoto = {
                        val existing = (uiState as? ChatUiState.Success)?.pendingAttachments?.size ?: 0
                        if (!AttachmentLimits.hasRoom(existing)) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(AttachmentLimits.limitNotice())
                            }
                        } else {
                            val capture = CameraCapture.prepare(context)
                            if (capture == null) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("No camera app available")
                                }
                            } else {
                                cameraTargetPath = capture.file.path
                                takePhotoLauncher.launch(capture.uri)
                            }
                        }
                    },
                    onRemoveAttachment = { attachment ->
                        viewModel.removeAttachment(attachment)
                        AttachmentImporter.discard(context, attachment)
                    },
                    reasoningEffort = state.reasoningEffort,
                    onReasoningEffortChange = { viewModel.updateReasoningEffort(it) },
                    editingMessageId = state.editingMessageId,
                    editingText = state.editingText,
                    onStartEditing = { viewModel.startEditingMessage(it) },
                    onUpdateEditingText = { viewModel.updateEditingText(it) },
                    onSubmitEdit = { viewModel.submitEditedMessage() },
                    onCancelEdit = { viewModel.cancelEditing() },
                    onOpenCanvas = onNavigateToCanvas,
                    onQuoteMessage = { messageId -> viewModel.quoteMessage(messageId) },
                    onClearQuote = { viewModel.clearQuote() },
                    quotedMessage = state.quotedMessage,
                    onComposerHeightChange = { composerHeightPx = it },
                    noticeHeightPx = { noticeHeightPx },
                    headerCollapsed = headerScrollState.isCollapsed
                )

                // Export bottom sheet
                ExportBottomSheet(
                    isVisible = state.showExportSheet,
                    isExporting = state.isExporting,
                    onDismiss = { viewModel.hideExportOptions() },
                    onExportFormat = { format -> viewModel.exportConversation(format) }
                )

                // The model card: another model for the chat or for one reply, or two at once
                if (isModelCardOpen) {
                    ModelCard(
                        currentModel = state.modelName,
                        models = state.availableModels,
                        usedModels = state.usedModels,
                        isLoading = state.isLoadingModels,
                        showsNiceNames = state.beautifulModelNamesEnabled,
                        provider = modelCardProvider,
                        question = when {
                            modelCardReplyId != null -> VsQuestion.LAST_QUESTION
                            state.canSend -> VsQuestion.DRAFT
                            else -> VsQuestion.NEXT_MESSAGE
                        },
                        opensOnVs = modelCardOpensOnVs,
                        onLoadModels = { viewModel.loadModels() },
                        onSwitch = { model ->
                            val replyId = modelCardReplyId
                            if (replyId == null) viewModel.changeModel(model) else viewModel.redoWithModel(replyId, model)
                        },
                        onStartVs = { first, second ->
                            val again = modelCardReplyId != null
                            if (again || state.canSend) viewModel.startVs(first.id, second.id, again)
                            else nextVs = listOf(first.id, second.id)
                        },
                        onDismiss = {
                            isModelCardOpen = false
                            // The header was only opened for its chip; the messages need the room.
                            if (shortScreen) headerScrollState.reset(collapsed = true)
                        }
                    )
                }

                // Add bookmark bottom sheet
                AddBookmarkSheet(
                    isVisible = state.showAddBookmarkSheet,
                    saved = state.savedBookmark,
                    onDismiss = { viewModel.hideAddBookmarkSheet() },
                    onSave = { category, tags, note ->
                        viewModel.addBookmarkWithDetails(category, tags, note)
                    }
                )

                // Fusion model selector bottom sheet
                FusionModelSelector(
                    isVisible = state.showFusionModelSelector,
                    models = state.availableModels,
                    usedModels = state.usedModels,
                    isLoading = state.isLoadingModels,
                    selectedModelIds = state.fusionConfig.selectedModels.map { it.modelName }.toSet(),
                    judgeModelId = state.fusionConfig.judgeModel?.modelName,
                    onModelToggle = { model -> viewModel.toggleFusionModel(model) },
                    onJudgeModelSelect = { model -> viewModel.setFusionJudgeModel(model) },
                    onStartFusion = { viewModel.confirmFusionConfig() },
                    onDismiss = { viewModel.hideFusionModelSelector() }
                )
            }
        }
    } }
}

/**
 * Loading state content with centered progress indicator.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingContent(paddingValues: PaddingValues) {
    // Most chats open well before this; a spinner for a few frames only reads as a flash.
    var showIndicator by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_INDICATOR_DELAY_MS)
        showIndicator = true
    }
    // Glass opens with the header already on its card; the card must not appear a moment later.
    if (LocalGlassControls.current) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .sideInsetsPadding()
                .background(MaterialTheme.colorScheme.surfaceContainerLow, ExpressiveShapes.ScreenContainer)
        )
    }
    if (!showIndicator) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues),
        contentAlignment = Alignment.Center
    ) {
        ContainedLoadingIndicator(
            modifier = Modifier.size(ExpressiveSizes.IndicatorHero)
        )
    }
}

/**
 * Main chat content with message list and input bar.
 * Wrapped in M3 Expressive rounded container.
 */
@Composable
internal fun ChatContent(
    state: ChatUiState.Success,
    paddingValues: PaddingValues,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onInputChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onGenerateImage: () -> Unit,
    onCancelStreaming: () -> Unit,
    onCopyMessage: (String) -> Unit,
    onRegenerateResponse: () -> Unit,
    onBranchFromMessage: (String) -> Unit,
    onRedoWithModel: (String) -> Unit,
    onBookmarkToggle: (String) -> Unit,
    onBookmarkLongPress: (String) -> Unit,
    bookmarkedMessageIds: Set<String>,
    onNavigatePrevious: (SiblingInfo) -> Unit,
    onNavigateNext: (SiblingInfo) -> Unit,
    onAttachImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    reasoningEffort: ReasoningEffort,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    editingMessageId: String?,
    editingText: String,
    onStartEditing: (String) -> Unit,
    onUpdateEditingText: (String) -> Unit,
    onSubmitEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onOpenCanvas: (com.materialchat.domain.model.CanvasArtifact) -> Unit = {},
    onQuoteMessage: (String) -> Unit = {},
    vsActions: VsActions = VsActions(),
    onCompareModels: () -> Unit = {},
    comparedModels: String? = null,
    onClearCompared: () -> Unit = {},
    onClearQuote: () -> Unit = {},
    quotedMessage: com.materialchat.domain.model.Message? = null,
    onComposerHeightChange: (Int) -> Unit = {},
    noticeHeightPx: () -> Int = { 0 },
    headerCollapsed: Boolean = false
) {
    val haptics = rememberHapticFeedback()
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    // Read during layout, not here: reading the height in composition recomposed the whole chat
    // on every frame of the keyboard animation. The composer pads the navigation bar itself.
    val imePadding = WindowInsets.ime.exclude(WindowInsets.navigationBars).asPaddingValues()

    // Open a chat at its end in the very first frame. The list used to start at the oldest
    // message and scroll down afterwards, which showed as a jump. The id is saved, so coming
    // back from Canvas or the mind map stays where the user was reading.
    var openedConversationId by rememberSaveable { mutableStateOf<String?>(null) }
    val isFreshOpen = remember(state.conversationId) { openedConversationId != state.conversationId }
    SideEffect { openedConversationId = state.conversationId }
    // Saved, so a reply that is still arriving is followed on after the phone is turned.
    var autoScrollEnabled by rememberSaveable(state.conversationId) {
        mutableStateOf(isFreshOpen && state.openAboveMessageId == null)
    }
    remember(state.conversationId) {
        val openAbove = if (!isFreshOpen) -1 else {
            state.messages.indexOfFirst { it.message.id == state.openAboveMessageId }
        }
        if (openAbove > 0) {
            // The switched answer ends low on the screen, with its "1/2" switcher in view.
            listState.requestScrollToItem(openAbove, -listState.layoutInfo.viewportSize.height * 3 / 4)
        } else if (autoScrollEnabled && state.messages.isNotEmpty()) {
            val isChoosing = state.messages.last().vs?.phase == ChatVsPhase.READY
            listState.requestScrollToItem(state.messages.lastIndex, if (isChoosing) 0 else END_OF_ITEM)
        }
        Unit
    }
    val replyColor = MaterialTheme.colorScheme.onSurface
    val replyLinkColor = MaterialTheme.colorScheme.primary
    LaunchedEffect(state.conversationId, replyColor, replyLinkColor) {
        val replies = state.messages.asReversed().asSequence()
            .map { it.message }
            .filter { it.role == MessageRole.ASSISTANT && !it.isStreaming }
            // The same text the bubble shows, or the prepared result is never found.
            .map { normalizeStreamingTextBoundary(it.content, it.thinkingContent).content }
        withContext(Dispatchers.Default) { warmMarkdownCache(replies, replyColor, replyLinkColor) }
    }
    var inputHeightPx by remember { mutableIntStateOf(0) }
    // Everything below the list. With glass controls the messages pass behind it, so the list is this
    // much taller and keeps the same amount free after its last message. Read during layout.
    var belowListPx by remember { mutableIntStateOf(0) }
    val glassControls by rememberUpdatedState(LocalGlassControls.current)
    val coveredPx = remember { { if (glassControls) belowListPx else 0 } }
    // They pass behind the header too: the list starts at the top of the screen.
    val headerPadding by rememberUpdatedState(paddingValues)
    val listPadding = remember(density) {
        MessageListPadding(density, coveredPx) {
            if (glassControls) headerPadding.calculateTopPadding() + 12.dp else 0.dp
        }
    }
    val bottomThresholdPx = remember(density) { with(density) { 24.dp.toPx() } }

    // Sibling switching slide animation (M3 Expressive spring physics)
    // Starts at the edge in the frame that shows the other answer; snapping there from the
    // effect let it appear in place for one frame first.
    val slideOffset = remember(state.conversationId) { Animatable(state.slideDirection.toFloat()) }
    LaunchedEffect(state.conversationId) {
        if (slideOffset.value != 0f) {
            slideOffset.animateTo(
                0f,
                animationSpec = ExpressiveMotion.Spatial.screenSlide()
            )
        }
    }

    // Fix 1: Visual buffer during streaming (20dp to prevent bottom cutoff)
    val scrollBufferPx = remember(density) { with(density) { 20.dp.toPx() } }
    // Settle buffer when streaming ends. The action row is part of the last item, so only a
    // small breathing margin is needed above the composer (was 56dp of dead space).
    val actionButtonHeightPx = remember(density) { with(density) { 12.dp.toPx() } }

    // Fix 3: NestedScrollConnection to detect upward scroll gestures immediately
    val autoScrollConnection = remember(state.conversationId) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // User scrolling UP (positive y in scroll coordinates means upward gesture)
                if (source == NestedScrollSource.UserInput && available.y > 0) {
                    autoScrollEnabled = false
                }
                return Offset.Zero  // Don't consume scroll, just observe
            }
        }
    }
    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) {
                true
            } else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
                val lastIndex = totalItems - 1
                if (lastVisible.index < lastIndex) {
                    return@derivedStateOf false
                }
                val itemEnd = lastVisible.offset + lastVisible.size
                val viewportEnd = layoutInfo.viewportEndOffset - coveredPx()
                itemEnd <= viewportEnd + bottomThresholdPx
            }
        }
    }
    // Unread count for the scroll FAB badge: messages that appeared while the user was
    // scrolled away. Cleared the moment the list is back at the bottom. Shrinks (regenerate,
    // sibling swap) never count.
    var unreadCount by remember { mutableIntStateOf(0) }
    var seenMessageCount by remember { mutableIntStateOf(state.messages.size) }
    LaunchedEffect(state.messages.size, isAtBottom) {
        val size = state.messages.size
        if (isAtBottom) {
            unreadCount = 0
        } else if (size > seenMessageCount) {
            unreadCount += size - seenMessageCount
        }
        seenMessageCount = size
    }

    // Two answers to choose from are read from the top. Following the end of the chat would jump
    // to the last line whenever a swipe brings up a longer answer.
    val openVsId = state.messages.lastOrNull()?.vs?.takeIf { it.phase == ChatVsPhase.READY }?.replyId
    val isChoosing by rememberUpdatedState(openVsId != null)
    var wasChoosing by remember(state.conversationId) { mutableStateOf(false) }
    var followRevealTail by remember { mutableStateOf(false) }
    LaunchedEffect(openVsId) {
        if (openVsId != null) {
            wasChoosing = true
            autoScrollEnabled = false
            listState.scrollIgnoringInterruption { animateScrollToItem(state.messages.lastIndex) }
        } else if (wasChoosing) {
            // The line that says who was who comes below the answer, where the buttons were.
            wasChoosing = false
            autoScrollEnabled = true
            followRevealTail = true
            delay(REVEAL_FOLLOW_TAIL_MS)
            followRevealTail = false
        }
    }

    // Only re-enable auto-scroll when user returns to bottom (after scroll stops)
    LaunchedEffect(listState, state.conversationId) {
        // Before the first layout the empty list counts as "at the bottom"; that is not the user
        // returning there.
        snapshotFlow {
            listState.isScrollInProgress to (isAtBottom && listState.layoutInfo.totalItemsCount > 0)
        }
            .collect { (isScrolling, atBottom) ->
                if (!isScrolling && atBottom && !isChoosing) {
                    autoScrollEnabled = true
                }
            }
    }

    // Opening a section inside a message is a wish to read it: staying glued to the end pushed
    // the tapped header off the top. Closing one again at the end keeps following.
    val onSectionToggled: () -> Unit = {
        autoScrollEnabled = false
        coroutineScope.launch {
            delay(SECTION_SETTLE_MS)
            if (isAtBottom) autoScrollEnabled = true
        }
    }

    // Streaming haptics are now handled by SmoothStreamingText (per-word dripping)
    // rather than here (per-provider-chunk). This gives consistent tactile rhythm
    // regardless of provider chunk granularity.

    val lastMessage = state.messages.lastOrNull()?.message
    // Use lengths instead of hashCode() to avoid O(n) work on every recomposition
    // while very large assistant messages are streaming or being scrolled.
    val lastContentVersion = lastMessage?.content?.length ?: 0
    val lastThinkingVersion = lastMessage?.thinkingContent?.length ?: 0
    val lastAttachmentCount = lastMessage?.attachments?.size ?: 0
    // Fix 2: Track streaming state to scroll when it ends (to reveal action buttons)
    val isLastMessageStreaming = lastMessage?.isStreaming ?: false

    // "Something is actively arriving": true for a short window after every token/thinking
    // delta, false while the model is between chunks. Drives the wavy arrival bar's
    // amplitude only; no layout, scroll or haptic logic depends on it.
    var tokensArriving by remember { mutableStateOf(false) }
    LaunchedEffect(isLastMessageStreaming, lastContentVersion, lastThinkingVersion) {
        if (!isLastMessageStreaming || (lastContentVersion == 0 && lastThinkingVersion == 0)) {
            tokensArriving = false
            return@LaunchedEffect
        }
        tokensArriving = true
        delay(ARRIVAL_WINDOW_MS)
        tokensArriving = false
    }
    val arrivalPhase = when {
        !state.isStreaming -> StreamingArrivalPhase.Idle
        tokensArriving -> StreamingArrivalPhase.Arriving
        else -> StreamingArrivalPhase.Waiting
    }

    // The keyboard and a growing composer take room from the bottom of the list. Give the same
    // amount back at once, so the end of the chat rises with them instead of being covered and
    // caught up with later.
    LaunchedEffect(listState, autoScrollEnabled) {
        if (!autoScrollEnabled) return@LaunchedEffect
        var previousHeight = 0
        snapshotFlow { listState.layoutInfo.viewportSize.height - coveredPx() }
            .collect { height ->
                val lost = previousHeight - height
                previousHeight = height
                if (lost > 0) listState.scrollIgnoringInterruption { scrollBy(lost.toFloat()) }
            }
    }

    // Continuous layout-driven auto-scroll during streaming.
    // Eliminates the frame-delay jitter by reacting to layout changes directly
    // rather than waiting for content hash changes in a LaunchedEffect.
    // snapshotFlow fires immediately after layout measurement, so scroll
    // happens in the same frame as content growth — no "cut off then fix" flicker.
    // The on-screen reveal trails the stream: when the DB flag drops, the bubble can still be
    // revealing (a big final chunk, or a regenerate that clears the flag right after the final
    // write). Stopping the follow at the flag left the last lines below the viewport, so keep
    // following the layout for a short tail after the stream ends.
    LaunchedEffect(isLastMessageStreaming) {
        if (isLastMessageStreaming) {
            followRevealTail = true
        } else if (followRevealTail) {
            delay(REVEAL_FOLLOW_TAIL_MS)
            followRevealTail = false
        }
    }
    val followLayout = isLastMessageStreaming || followRevealTail
    LaunchedEffect(autoScrollEnabled, followLayout) {
        if (!autoScrollEnabled || !followLayout) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo }
            .collect { layoutInfo ->
                if (!autoScrollEnabled) return@collect
                val totalItems = layoutInfo.totalItemsCount
                if (totalItems == 0) return@collect
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull() ?: return@collect
                val lastIndex = totalItems - 1
                if (lastVisible.index < lastIndex) {
                    listState.scrollIgnoringInterruption { scrollToItem(lastIndex, END_OF_ITEM) }
                } else {
                    val overflow = (lastVisible.offset + lastVisible.size) -
                        (layoutInfo.viewportEndOffset - coveredPx()) + scrollBufferPx
                    if (overflow > 2) {
                        listState.scrollIgnoringInterruption { scrollBy(overflow.toFloat()) }
                    }
                }
            }
    }

    // Discrete auto-scroll for non-streaming events (new message, streaming end, etc.)
    LaunchedEffect(
        lastContentVersion,
        lastThinkingVersion,
        lastAttachmentCount,
        state.messages.size,
        inputHeightPx,
        isAtBottom,
        autoScrollEnabled,
        isLastMessageStreaming  // triggers scroll when streaming ends to reveal action buttons
    ) {
        // During streaming, the snapshotFlow above handles scrolling — skip here
        if (isLastMessageStreaming) return@LaunchedEffect

        if (autoScrollEnabled && state.messages.isNotEmpty()) {
            val lastIndex = state.messages.lastIndex
            val layoutInfo = listState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
            if (lastVisible == null || lastVisible.index < lastIndex) {
                listState.scrollToItem(lastIndex, END_OF_ITEM)
            } else {
                // After streaming ends: larger buffer (~56dp) to reveal action buttons
                val overflow = (lastVisible.offset + lastVisible.size) -
                    (layoutInfo.viewportEndOffset - coveredPx()) + actionButtonHeightPx
                // Only animate when there is somewhere to scroll: a no-op animateScrollBy at
                // the end of the list still holds the scroll session open for its whole
                // duration, during which every tap inside the bubbles is swallowed.
                if (overflow > 0 && listState.canScrollForward) {
                    listState.animateScrollBy(
                        overflow.toFloat(),
                        // Fast effects token: critically damped and the quickest to settle, so
                        // the scroll session (which swallows bubble taps) is held open briefly.
                        animationSpec = ExpressiveMotion.Effects.fast()
                    )
                }
            }
        }
    }

    // Messages hold still while the masthead folds/unfolds (see HoldListPositionAcrossTopInset).
    HoldListPositionAcrossTopInset(listState) {
        with(density) { paddingValues.calculateTopPadding().toPx() }
    }

    // The messages are a card with round corners under an open header. As it folds the corners go
    // and, with glass controls, the card grows up to the top of the screen, behind the buttons.
    val headerOpen = headerOpenness(headerCollapsed)
    val statusBars = WindowInsets.statusBars
    val headerPx = { with(density) { headerPadding.calculateTopPadding().toPx() } }
    val card = MaterialTheme.colorScheme.surfaceContainerLow

    val messageOrigin = remember { MessageOrigin() }

    // M3 Expressive: Rounded container wrapping main content
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = if (glassControls) 0.dp else paddingValues.calculateTopPadding())
            .sideInsetsPadding()
            .graphicsLayer {
                val open = headerOpen.value
                shape = ChatCardShape(if (glassControls) headerPx() * open else 0f, CHAT_CARD_CORNER.toPx() * open)
                clip = true
            }
            .drawWithContent {
                drawContent()
                // Quiets the messages behind the clock and the folded header. Without glass they
                // end below the header; there it only softens the edge.
                val folded = 1f - headerOpen.value
                if (folded > 0f) {
                    val clock = if (glassControls) statusBars.getTop(density).toFloat() else 0f
                    val end = (if (glassControls) headerPx() else 0f) + 16.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to card.copy(alpha = 0.92f * folded),
                            (clock / end).coerceIn(0f, 1f) to card.copy(alpha = 0.8f * folded),
                            1f to card.copy(alpha = 0f),
                            startY = 0f,
                            endY = end
                        ),
                        size = Size(size.width, end)
                    )
                }
            },
        color = card
    ) {
        // Fix 3: Apply nestedScroll to detect upward scroll gestures immediately
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(imePadding)
                    .nestedScroll(autoScrollConnection)
            ) {
            val listModifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val covered = coveredPx()
                    val list = measurable.measure(
                        constraints.copy(
                            minHeight = constraints.minHeight + covered,
                            maxHeight = constraints.maxHeight + covered
                        )
                    )
                    layout(list.width, list.height - covered) { list.place(0, 0) }
                }
                .graphicsLayer {
                    translationX = slideOffset.value * size.width * 0.3f
                    alpha = 1f - (kotlin.math.abs(slideOffset.value) * 0.2f)
                }
            // Message list with sibling slide animation
            CompositionLocalProvider(LocalMessageOrigin provides messageOrigin) { NoGlass { MessageList(
                messages = state.messages,
                listState = listState,
                onCopyMessage = onCopyMessage,
                onRegenerateResponse = onRegenerateResponse,
                onBranchFromMessage = onBranchFromMessage,
                onRedoWithModel = onRedoWithModel,
                onBookmarkToggle = onBookmarkToggle,
                onBookmarkLongPress = onBookmarkLongPress,
                bookmarkedMessageIds = bookmarkedMessageIds,
                onNavigatePrevious = onNavigatePrevious,
                onNavigateNext = onNavigateNext,
                alwaysShowThinking = state.alwaysShowThinking,
                editingMessageId = editingMessageId,
                editingText = editingText,
                onStartEditing = { messageId ->
                    // The edited message stays in place when the keyboard opens.
                    autoScrollEnabled = false
                    onStartEditing(messageId)
                },
                onUpdateEditingText = onUpdateEditingText,
                onSubmitEdit = onSubmitEdit,
                onCancelEdit = {
                    onSectionToggled()
                    onCancelEdit()
                },
                onOpenCanvas = onOpenCanvas,
                vsActions = vsActions,
                onQuoteMessage = onQuoteMessage,
                contentPadding = listPadding,
                isReplying = state.isStreaming,
                onSectionToggled = onSectionToggled,
                hapticsEnabled = state.hapticsEnabled,
                // The errored bubble names the failure class (401/403/429/5xx/connectivity)
                // from the typed streaming state; after a reload it falls back to the generic line.
                errorNotice = (state.streamingState as? StreamingState.Error)?.let { ChatErrorCopy.notice(it) },
                emptyStateCopy = if (state.messages.isEmpty()) {
                    chatEmptyStateCopy(modelName = state.modelName)
                } else {
                    null
                },
                modifier = listModifier
            ) } }

            val page = MaterialTheme.colorScheme.surfaceContainerLow
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { belowListPx = it.height }
                    .drawBehind {
                        // Quiets the messages behind the glass, most at the very bottom.
                        if (glassControls) {
                            drawRect(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page.copy(alpha = 0.7f))))
                        }
                    }
            ) {
            // Fusion progress view - shows real-time per-model streaming during fusion
            FusionProgressView(
                fusionResult = state.fusionResult,
                isFusionRunning = state.isFusionRunning
            )

            // Its own row, so it never covers the end of a reply.
            StreamingArrivalBar(
                phase = arrivalPhase,
                modifier = Modifier.padding(horizontal = 24.dp)
            )

            // Input area
            CompositionLocalProvider(LocalMessageOrigin provides messageOrigin) { MessageInput(
                inputText = state.inputText,
                isStreaming = state.isStreaming,
                canSend = state.canSend,
                pendingAttachments = state.pendingAttachments,
                onInputChange = onInputChange,
                onSend = onSendMessage,
                onCancel = onCancelStreaming,
                onAttachImage = onAttachImage,
                onTakePhoto = onTakePhoto,
                onGenerateImage = onGenerateImage,
                onCompareModels = onCompareModels,
                comparedModels = comparedModels,
                onClearCompared = onClearCompared,
                onRemoveAttachment = onRemoveAttachment,
                reasoningEffort = reasoningEffort,
                onReasoningEffortChange = onReasoningEffortChange,
                hapticsEnabled = state.hapticsEnabled,
                shouldAutoFocus = state.messages.isEmpty(),
                quotedMessage = quotedMessage,
                onClearQuote = onClearQuote,
                showTokenCounter = state.showTokenCounter,
                modifier = Modifier.onSizeChanged {
                    inputHeightPx = it.height
                    onComposerHeightChange(it.height)
                }
            ) }
            }
        }

            // M3 Expressive: Scroll-to-bottom FAB overlay
            ScrollToBottomFab(
                visible = !isAtBottom && state.messages.isNotEmpty()
                    && !(state.isStreaming && autoScrollEnabled),
                hasNewContent = !isAtBottom && state.isStreaming,
                unreadCount = unreadCount,
                onClick = {
                    coroutineScope.launch {
                        autoScrollEnabled = true
                        if (state.messages.isNotEmpty()) {
                            val lastIdx = state.messages.lastIndex
                            listState.animateScrollToItem(lastIdx)
                            // Scroll extra to ensure the bottom of the last item is visible
                            val li = listState.layoutInfo
                            val last = li.visibleItemsInfo.lastOrNull()
                            if (last != null && last.index == lastIdx) {
                                val overflow = (last.offset + last.size) - (li.viewportEndOffset - coveredPx())
                                if (overflow > 0) {
                                    listState.animateScrollBy(overflow.toFloat())
                                }
                            }
                        }
                    }
                },
                hapticsEnabled = state.hapticsEnabled,
                noticeHeightPx = noticeHeightPx,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(imePadding)
                    .padding(bottom = with(density) { inputHeightPx.toDp() } + 16.dp)
            )
        }
    }
}

/** 1 under the open chat header, 0 once it is folded. */
@Composable
private fun headerOpenness(collapsed: Boolean): State<Float> = animateFloatAsState(
    targetValue = if (collapsed) 0f else 1f,
    animationSpec = ExpressiveMotion.Effects.reveal(),
    label = "chatHeaderOpen"
)

/** [ExpressiveShapes.ScreenContainer]'s corner. */
private val CHAT_CARD_CORNER = 28.dp

/**
 * The chat's card from [top] down. All four corners are round, which phones clip the fastest; the
 * bottom two are below the screen.
 */
private data class ChatCardShape(val top: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(0f, top, size.width, size.height + corner, CornerRadius(corner)))
}

/**
 * The message list's own margins (symmetric, so bubble edges are never clipped unevenly) plus the part
 * of the list that lies [covered] behind the message box and behind the [header], read while the list
 * is measured.
 */
private class MessageListPadding(
    private val density: Density,
    private val covered: () -> Int,
    private val header: () -> Dp
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 16.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = 16.dp
    override fun calculateTopPadding() = 4.dp + header()
    override fun calculateBottomPadding() = 4.dp + with(density) { covered().toDp() }
}

/** Scroll offset past the end of any message: the list stops at the last line. */
private const val END_OF_ITEM = 1_000_000

/** Long enough for a section inside a message to finish opening or closing. */
private const val SECTION_SETTLE_MS = 600L

/** How long a chat may take to open before a loading indicator appears. */
private const val LOADING_INDICATOR_DELAY_MS = 300L

/**
 * Runs a scroll that another scroll may take over. Being taken over cancels the scroll, and that
 * used to end the whole "follow the reply" loop with it.
 */
private suspend fun LazyListState.scrollIgnoringInterruption(scroll: suspend LazyListState.() -> Unit) {
    try {
        scroll()
    } catch (interrupted: kotlin.coroutines.cancellation.CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}

/**
 * Scrollable message list with proper styling.
 */
@Composable
internal fun MessageList(
    messages: List<MessageUiItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onCopyMessage: (String) -> Unit,
    onRegenerateResponse: () -> Unit,
    onBranchFromMessage: (String) -> Unit,
    onRedoWithModel: (String) -> Unit,
    onBookmarkToggle: (String) -> Unit,
    onBookmarkLongPress: (String) -> Unit,
    bookmarkedMessageIds: Set<String>,
    onNavigatePrevious: (SiblingInfo) -> Unit,
    onNavigateNext: (SiblingInfo) -> Unit,
    alwaysShowThinking: Boolean = false,
    editingMessageId: String? = null,
    editingText: String = "",
    onStartEditing: (String) -> Unit = {},
    onUpdateEditingText: (String) -> Unit = {},
    onSubmitEdit: () -> Unit = {},
    onCancelEdit: () -> Unit = {},
    onOpenCanvas: (com.materialchat.domain.model.CanvasArtifact) -> Unit = {},
    onQuoteMessage: (String) -> Unit = {},
    vsActions: VsActions = VsActions(),
    isReplying: Boolean = false,
    onSectionToggled: () -> Unit = {},
    hapticsEnabled: Boolean = true,
    emptyStateCopy: ChatEmptyStateCopy? = null,
    errorNotice: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    modifier: Modifier = Modifier
) {
    // Which bubbles arrive with the entrance animation: only ids created after the first
    // composition, never the initial load, bulk swaps, or items scrolled back into view.
    val arrivalTracker = remember { MessageArrivalTracker() }
    remember(messages) {
        arrivalTracker.sync(messages.map { it.message.id })
        Unit
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Empty thread: expressive hero card instead of a blank list.
        if (messages.isEmpty() && emptyStateCopy != null) {
            // The shared state card carries its own screen gutter (ExpressiveSpacing.Gutter).
            ChatEmptyState(
                copy = emptyStateCopy,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding())
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            // Settles instead of trailing off: an open scroll session makes the list consume
            // every tap and cancel every table drag inside the bubbles (see tapThroughScroll).
            flingBehavior = rememberChatListFlingBehavior(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
        itemsIndexed(
            items = messages,
            key = { _, item -> item.message.id },
            contentType = { _, item -> item.message.role }
        ) { index, messageItem ->
            val topSpacing = when (messageItem.groupPosition) {
                MessageGroupPosition.Middle,
                MessageGroupPosition.Last -> 4.dp
                MessageGroupPosition.First,
                MessageGroupPosition.Single -> 10.dp
            }

            // Date separator: show when day changes between messages
            val previousTimestamp = messages.getOrNull(index - 1)?.message?.createdAt
            if (shouldShowDateSeparator(messageItem.message.createdAt, previousTimestamp)) {
                DateSeparator(timestampMs = messageItem.message.createdAt)
            }

            val arriving = remember(messageItem.message.id) { arrivalTracker.shouldAnimate(messageItem.message.id) }
            VsReplySlot(
                vs = messageItem.vs,
                result = messageItem.vsResult,
                actions = vsActions,
                onOpenCanvas = onOpenCanvas,
                modifier = Modifier
                    .animateItem(
                        // A new message comes from somewhere, solid: see MessageBubble's arrival.
                        fadeInSpec = if (arriving && messageItem.vs == null) null else ExpressiveMotion.ListItem.FadeIn,
                        // The actively streaming bubble changes height constantly; placement
                        // animation fights the resize/auto-scroll and reads as vertical jitter.
                        placementSpec = if (messageItem.message.isStreaming) {
                            null
                        } else {
                            ExpressiveMotion.ListItem.Placement
                        },
                        fadeOutSpec = null // Instant removal to prevent ghost overlap during regeneration
                    )
                    .padding(top = topSpacing)
            ) { bubbleModifier ->
                MessageBubble(
                    messageItem = messageItem,
                    onCopy = { onCopyMessage(messageItem.message.content) },
                    onRegenerate = if (messageItem.isLastAssistantMessage && !messageItem.message.isStreaming) {
                        { onRegenerateResponse() }
                    } else {
                        null
                    },
                    onBranch = if (!messageItem.message.isStreaming) {
                        { onBranchFromMessage(messageItem.message.id) }
                    } else {
                        null
                    },
                    onRedoWithModel = if (messageItem.isLastAssistantMessage && !messageItem.message.isStreaming) {
                        { onRedoWithModel(messageItem.message.id) }
                    } else {
                        null
                    },
                    onBookmarkToggle = if (!messageItem.message.isStreaming &&
                        (messageItem.message.content.isNotEmpty() || messageItem.message.hasAttachments)
                    ) {
                        { onBookmarkToggle(messageItem.message.id) }
                    } else {
                        null
                    },
                    onBookmarkLongPress = if (!messageItem.message.isStreaming &&
                        (messageItem.message.content.isNotEmpty() || messageItem.message.hasAttachments)
                    ) {
                        { onBookmarkLongPress(messageItem.message.id) }
                    } else {
                        null
                    },
                    isBookmarked = bookmarkedMessageIds.contains(messageItem.message.id),
                    onNavigatePrevious = messageItem.siblingInfo?.takeUnless { isReplying || messageItem.message.isStreaming }?.let { siblingInfo ->
                        if (siblingInfo.currentIndex > 0) {
                            { onNavigatePrevious(siblingInfo) }
                        } else null
                    },
                    onNavigateNext = messageItem.siblingInfo?.takeUnless { isReplying || messageItem.message.isStreaming }?.let { siblingInfo ->
                        if (siblingInfo.currentIndex < siblingInfo.totalCount - 1) {
                            { onNavigateNext(siblingInfo) }
                        } else null
                    },
                    alwaysShowThinking = alwaysShowThinking,
                    onRetry = if (messageItem.isLastAssistantMessage && messageItem.isErrored && !messageItem.message.isStreaming) {
                        { onRegenerateResponse() }
                    } else null,
                    errorNotice = if (messageItem.isLastAssistantMessage && messageItem.isErrored) errorNotice else null,
                    // Editing asks again, so it waits until the reply on its way is finished.
                    onEdit = if (messageItem.message.role == MessageRole.USER && !isReplying) {
                        { onStartEditing(messageItem.message.id) }
                    } else null,
                    isEditing = editingMessageId == messageItem.message.id,
                    editingText = if (editingMessageId == messageItem.message.id) editingText else "",
                    onEditingTextChange = onUpdateEditingText,
                    onSubmitEdit = onSubmitEdit,
                    onCancelEdit = onCancelEdit,
                    onOpenCanvas = onOpenCanvas,
                    onQuoteMessage = if (!messageItem.message.isStreaming && messageItem.message.content.isNotEmpty()) {
                        { onQuoteMessage(messageItem.message.id) }
                    } else null,
                    onSectionToggled = onSectionToggled,
                    hapticsEnabled = hapticsEnabled,
                    // The answer kept from a vs was already here, in its card.
                    animateArrival = arriving && messageItem.vsResult == null,
                    modifier = bubbleModifier
                )
            }
        }
    }

    }
}
