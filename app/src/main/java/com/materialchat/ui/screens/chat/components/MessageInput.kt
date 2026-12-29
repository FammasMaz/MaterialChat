package com.materialchat.ui.screens.chat.components

import kotlinx.coroutines.flow.first
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.saveable.rememberSaveable
import com.materialchat.ui.glass.glassContentAlpha
import com.materialchat.ui.glass.glassPourSpec
import com.materialchat.ui.glass.glassLeaving
import com.materialchat.ui.glass.glassPiece
import com.materialchat.ui.glass.rememberGlassPour
import com.materialchat.ui.glass.glassPourButton
import com.materialchat.ui.glass.GlassPourMenu
import com.materialchat.ui.glass.GlassPourItem
import com.materialchat.ui.glass.GlassPour
import com.materialchat.ui.glass.GlassNeighbours
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import androidx.compose.runtime.snapshotFlow
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.GlassScope
import com.materialchat.ui.glass.GlassScopeImpl
import com.materialchat.ui.glass.GlassHost
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.glass.GLASS_FROSTED_TINT
import com.materialchat.ui.glass.GlassMenuAppearance
import com.materialchat.ui.glass.glassPageBehind
import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import com.materialchat.ui.glass.GlassAppearance
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.GlassGroup
import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.navigation.LocalAnimatedVisibilityScope
import com.materialchat.ui.navigation.LocalSharedTransitionScope
import com.materialchat.ui.navigation.SHARED_ELEMENT_FAB_TO_INPUT
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapeToken
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.LocalChatButtonShape
import com.materialchat.ui.theme.MaterialChatMotion
import com.materialchat.ui.theme.SquircleShape
import com.materialchat.ui.theme.expressiveControlShape
import com.materialchat.ui.theme.toExpressiveShapeToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The pieces of the message box row, from start to end. */
internal const val COMPOSER_PLUS = 0
internal const val COMPOSER_FIELD = 1
internal const val COMPOSER_EFFORT = 2
internal const val COMPOSER_SEND = 3

/**
 * Message input bar component for the chat screen.
 *
 * Features:
 * - Multi-line text input with rounded corners
 * - Animated send/stop button based on streaming state
 * - Keyboard action support (Enter to send)
 * - Disabled state during streaming
 * - Material 3 Expressive styling with spring animations
 * - Haptic feedback on button interactions
 * - Image attachment support with preview
 *
 * @param inputText Current text in the input field
 * @param isStreaming Whether a message is currently streaming
 * @param canSend Whether the send button should be enabled
 * @param pendingAttachments List of pending image attachments
 * @param onInputChange Callback when input text changes
 * @param onSend Callback when send button is clicked
 * @param onCancel Callback when stop button is clicked (during streaming)
 * @param onAttachImage Callback when the attach image button is clicked
 * @param onRemoveAttachment Callback when an attachment is removed
 * @param comparedModels The two models that both answer the next message, or null
 * @param modifier Modifier for the input bar container
 * @param hapticsEnabled Whether haptic feedback is enabled
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MessageInput(
    inputText: String,
    isStreaming: Boolean,
    canSend: Boolean,
    pendingAttachments: List<Attachment> = emptyList(),
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onAttachImage: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onGenerateImage: () -> Unit = {},
    onCompareModels: () -> Unit = {},
    onRemoveAttachment: (Attachment) -> Unit = {},
    reasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
    onReasoningEffortChange: (ReasoningEffort) -> Unit = {},
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true,
    shouldAutoFocus: Boolean = false,
    quotedMessage: Message? = null,
    onClearQuote: () -> Unit = {},
    comparedModels: String? = null,
    onClearCompared: () -> Unit = {},
    showTokenCounter: Boolean = false
) {
    val haptics = rememberHapticFeedback()
    val density = LocalDensity.current
    val textScrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var imageActionMenuExpanded by remember { mutableStateOf(false) }
    val chatButtonShape = LocalChatButtonShape.current

    // Auto-focus after shared element animation completes for new chats
    // Delay allows the FAB-to-input morph animation to finish smoothly
    LaunchedEffect(shouldAutoFocus) {
        if (shouldAutoFocus) {
            // Wait for shared element animation to complete
            // Spring animation with dampingRatio=0.65, stiffness=340 settles in ~400ms
            delay(420L)
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // Two models were picked for the next message, so on with writing it. The card has its own
    // window; the keyboard only comes up once that is gone.
    val windowInfo = LocalWindowInfo.current
    var writingFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(comparedModels) {
        if (comparedModels == writingFor) return@LaunchedEffect
        writingFor = comparedModels
        if (comparedModels == null) return@LaunchedEffect
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    LaunchedEffect(inputText) {
        if (textScrollState.maxValue > 0) {
            textScrollState.scrollTo(textScrollState.maxValue)
        }
    }

    // With "Glass controls" the row is one piece of glass per control, sharing one surface.
    val glass = glassScope()
    val origin = LocalMessageOrigin.current
    // In a new chat the box rolls out from where the + button was, and the buttons come out of the box.
    var rolledOut by rememberSaveable { mutableStateOf(glass == null || !shouldAutoFocus) }
    val glassRow = remember { GlassNeighbours(4, gathered = !rolledOut) }
    LaunchedEffect(glassRow) {
        if (rolledOut) return@LaunchedEffect
        rolledOut = true
        glassRow.pieces.forEachIndexed { index, piece ->
            launch {
                // The page is on its way in for the first moments.
                delay(120L + if (index == COMPOSER_FIELD) 0L else 60L + 30L * index)
                piece.out.animateTo(1f, glassPourSpec(out = true))
            }
        }
    }
    val plusPour = rememberGlassPour(count = 4)

    // M3 Expressive: Transparent container, edge-to-edge with nav bar padding
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 6.dp)
    ) {
        // Quote reply preview. The last quote stays in it while it closes; it used to turn into an
        // empty "System" quote first.
        var shownQuote by remember { mutableStateOf(quotedMessage) }
        if (quotedMessage != null && quotedMessage != shownQuote) shownQuote = quotedMessage
        QuoteReplyPreview(
            quotedText = shownQuote?.content?.take(200) ?: "",
            quotedRole = when (shownQuote?.role) {
                MessageRole.USER -> "You"
                MessageRole.ASSISTANT -> "Assistant"
                else -> "System"
            },
            visible = quotedMessage != null,
            onDismiss = onClearQuote,
            hapticsEnabled = hapticsEnabled
        )

        var shownPair by remember { mutableStateOf(comparedModels) }
        if (comparedModels != null && comparedModels != shownPair) shownPair = comparedModels
        ComposerNote(
            label = "Both answer your next message",
            text = shownPair.orEmpty(),
            closeDescription = "Stop comparing",
            visible = comparedModels != null,
            onDismiss = onClearCompared,
            hapticsEnabled = hapticsEnabled
        )

        // Attachment preview row (shown when there are pending attachments)
        AnimatedVisibility(
            visible = pendingAttachments.isNotEmpty(),
            enter = expandVertically(
                animationSpec = ExpressiveMotion.Disclosure.Expand
            ) + fadeIn(
                animationSpec = ExpressiveMotion.Disclosure.FadeIn
            ),
            exit = shrinkVertically(
                animationSpec = ExpressiveMotion.Disclosure.Shrink
            ) + fadeOut(
                animationSpec = ExpressiveMotion.Disclosure.FadeOut
            )
        ) {
            AttachmentPreviewRow(
                attachments = pendingAttachments,
                onRemoveAttachment = onRemoveAttachment,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // M3 Expressive: Row with separate circular buttons + pill input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Add menu - photos, pictures and comparing models, kept behind the familiar plus affordance.
            // The + turns into a × on the spatial spring while the menu is open.
            val plusOpen = imageActionMenuExpanded || plusPour.open
            val plusRotation by animateFloatAsState(
                targetValue = if (plusOpen) 45f else 0f,
                animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
                label = "imageActionPlusRotation"
            )
            val plusMenuPlace = rememberMenuPlace(
                offset = popupOffset(with(density) { (48.dp + 12.dp).roundToPx() }, glass != null, endAligned = false),
                endAligned = false,
                open = imageActionMenuExpanded
            )
            Box(Modifier.glassPourButton(plusPour).menuButton(plusMenuPlace)) {
                InputShapeButton(
                    icon = Icons.Filled.Add,
                    contentDescription = "Photos and models",
                    iconRotation = plusRotation,
                    enabled = !isStreaming,
                    containerColor = if (!isStreaming) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (!isStreaming) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    shapeToken = if (plusOpen) {
                        chatButtonShape.toExpressiveShapeToken(ExpressiveShapeToken.Flower)
                    } else {
                        chatButtonShape.toExpressiveShapeToken(ExpressiveShapeToken.CookieSoft)
                    },
                    startAngle = if (plusOpen) 12 else 30,
                    glassRow = glassRow,
                    pour = plusPour,
                    active = plusOpen,
                    onClick = {
                        haptics.perform(HapticPattern.MORPH_TRANSITION, hapticsEnabled)
                        if (glass != null && (plusPour.open || plusPour.fits(density))) {
                            plusPour.open = !plusPour.open
                        } else {
                            imageActionMenuExpanded = !imageActionMenuExpanded
                        }
                    }
                )
                fun poured(action: () -> Unit): () -> Unit = {
                    haptics.perform(HapticPattern.CLICK, hapticsEnabled)
                    plusPour.open = false
                    action()
                }
                val scheme = MaterialTheme.colorScheme
                glass?.GlassPourMenu(
                    pour = plusPour,
                    items = listOf(
                        GlassPourItem(scheme.secondaryContainer, scheme.onSecondaryContainer, poured(onTakePhoto)) {
                            PourLabel(Icons.Filled.PhotoCamera, "Take photo")
                        },
                        GlassPourItem(scheme.tertiaryContainer, scheme.onTertiaryContainer, poured(onAttachImage)) {
                            PourLabel(Icons.Filled.AddPhotoAlternate, "Attach photo")
                        },
                        GlassPourItem(scheme.primaryContainer, scheme.onPrimaryContainer, poured(onGenerateImage)) {
                            PourLabel(Icons.Filled.AutoAwesome, "Create image")
                        },
                        GlassPourItem(scheme.secondaryContainer, scheme.onSecondaryContainer, poured(onCompareModels)) {
                            PourLabel(Icons.AutoMirrored.Filled.CompareArrows, "Compare models")
                        }
                    ),
                    fromEnd = false,
                    onTick = { haptics.perform(HapticPattern.SEGMENT_TICK, hapticsEnabled) }
                )

                ImageActionMenu(
                    expanded = imageActionMenuExpanded,
                    place = plusMenuPlace,
                    onDismiss = { imageActionMenuExpanded = false },
                    onAttachImage = {
                        imageActionMenuExpanded = false
                        onAttachImage()
                    },
                    onTakePhoto = {
                        imageActionMenuExpanded = false
                        onTakePhoto()
                    },
                    onGenerateImage = {
                        imageActionMenuExpanded = false
                        onGenerateImage()
                    },
                    onCompareModels = {
                        imageActionMenuExpanded = false
                        onCompareModels()
                    }
                )
            }

            // Text input pill - shared element for FAB morph
            val sharedTransitionScope = LocalSharedTransitionScope.current
            val animatedVisibilityScope = LocalAnimatedVisibilityScope.current
            
            val sharedContentState = sharedTransitionScope?.let {
                with(it) {
                    rememberSharedContentState(key = SHARED_ELEMENT_FAB_TO_INPUT)
                }
            }
            
            val basePillModifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
            
            // Container morph only for brand-new chats (empty thread). Existing chats
            // skip it so predictive-back does not fight the shared bounds transition.
            val pillModifier = if (glass == null && shouldAutoFocus && sharedTransitionScope != null && animatedVisibilityScope != null && sharedContentState != null) {
                with(sharedTransitionScope) {
                    basePillModifier
                        .sharedBounds(
                            sharedContentState = sharedContentState,
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> ExpressiveMotion.Spatial.sharedElement() },
                            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds
                        )
                }
            } else {
                basePillModifier
            }

            // Squircle contour (the app's card contour) instead of a plain rounded rect;
            // the container lifts one tone while the field has focus.
            val fieldInteractionSource = remember { MutableInteractionSource() }
            val fieldFocused by fieldInteractionSource.collectIsFocusedAsState()
            val fieldColor by animateColorAsState(
                targetValue = if (fieldFocused && !isStreaming) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = ExpressiveMotion.Effects.color(),
                label = "composerFieldColor"
            )
            // Expressive focus morph: the squircle tightens from ComposerFieldRadius (28dp, the
            // composer ruling recorded on that constant) to ComposerFieldFocusedRadius (20dp) on
            // the spatial shape spring while the field has focus, alongside the tonal lift above.
            val fieldRadius by animateDpAsState(
                targetValue = if (fieldFocused && !isStreaming) ComposerFieldFocusedRadius else ComposerFieldRadius,
                animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
                label = "composerFieldRadius"
            )
            val fieldShape = remember(fieldRadius) { SquircleShape(fieldRadius) }
            ComposerField(
                modifier = pillModifier.onGloballyPositioned { origin?.box = it },
                shape = fieldShape,
                radius = fieldRadius,
                color = fieldColor,
                glassRow = glassRow
            ) {
                BasicTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    enabled = !isStreaming,
                    interactionSource = fieldInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = 168.dp)
                        .verticalScroll(textScrollState)
                        .focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 6,
                    minLines = 1,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend && !isStreaming) {
                                haptics.perform(HapticPattern.CONFIRM, hapticsEnabled)
                                origin?.send()
                                onSend()
                            }
                        }
                    ),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = if (comparedModels != null) "Ask both" else "Ask anything",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // One line, so the empty composer keeps its height on
                                    // narrow screens and with large text.
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            ReasoningEffortSelector(
                reasoningEffort = reasoningEffort,
                enabled = !isStreaming,
                onReasoningEffortChange = onReasoningEffortChange,
                glassRow = glassRow,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )

            // M3 Expressive send / stop button: real filled Button with ButtonDefaults.shapes()
            // press morph; idle / ready / streaming state machine (see ComposerSendButton).
            ComposerSendButton(
                isStreaming = isStreaming,
                canSend = canSend,
                onSend = {
                    haptics.perform(HapticPattern.CONFIRM, hapticsEnabled)
                    origin?.send()
                    onSend()
                },
                onCancel = {
                    haptics.perform(HapticPattern.GESTURE_END, hapticsEnabled)
                    onCancel()
                },
                glassRow = glassRow
            )
        }

        // Live token counter (shown when enabled and there is input text)
        if (showTokenCounter) {
            TokenCounter(
                text = inputText,
                modifier = if (glass == null) Modifier.fillMaxWidth() else {
                    // Messages pass behind the glass message box, so the count brings its own page.
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                }
            )
        }
    }
}

/** The container of the message box: solid, or glass. */
@Composable
private fun ComposerField(
    shape: Shape,
    radius: androidx.compose.ui.unit.Dp,
    color: androidx.compose.ui.graphics.Color,
    glassRow: GlassNeighbours,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val glass = glassScope()
    if (glass == null) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            // Match FAB elevation so the morph does not pop flat after landing.
            tonalElevation = 3.dp,
            shadowElevation = 0.dp,
            content = content
        )
        return
    }
    val tint = rememberGlassTint(color, MaterialTheme.colorScheme.onSurfaceVariant, GLASS_TEXT_CONTRAST)
    // The corner's spring dips below its target; a corner cannot.
    val corner = radius.coerceAtLeast(0.dp)
    val piece = glassRow.pieces[COMPOSER_FIELD]
    Box(
        modifier = with(glass) {
            modifier.glassPiece(
                neighbours = glassRow,
                index = COMPOSER_FIELD,
                glass = Modifier.glass(
                    cornerRadius = corner,
                    tint = tint,
                    group = glassRow.group,
                    appearance = GlassAppearance().sizedFor(48.dp)
                ),
                contentStays = true
            ) { end ->
                // It rolls out towards the start; a little too far, but not into the button there.
                val rest = (piece.size.width - 48.dp.toPx()).coerceAtLeast(0f)
                if (end) 0f else -rest * (1f - piece.out.value).coerceAtLeast(-0.01f)
            }
        }.graphicsLayer {
            alpha = glassContentAlpha(piece.out.value)
            this.shape = RoundedCornerShape(corner)
            clip = true
        }
    ) { content() }
}

@Composable
private fun InputShapeButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    shapeToken: ExpressiveShapeToken,
    startAngle: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRotation: Float = 0f,
    glassRow: GlassNeighbours,
    pour: GlassPour,
    active: Boolean = false
) {
    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = onClick,
            enabled = enabled,
            containerColor = containerColor,
            contentColor = contentColor,
            cornerRadius = if (active) 14.dp else 24.dp,
            shape = shapeToken,
            startAngle = startAngle,
            neighbours = glassRow,
            place = COMPOSER_PLUS,
            group = pour.buttonGroup,
            appearance = pour.buttonAppearance,
            modifier = modifier
                .glassLeaving(glassRow.pieces[COMPOSER_PLUS], from = 56.dp)
                .semantics { this.contentDescription = contentDescription }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { rotationZ = iconRotation }
            )
        }
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animatedContainerColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "inputShapeButtonContainer"
    )
    val animatedContentColor by animateColorAsState(
        targetValue = contentColor,
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "inputShapeButtonContent"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "inputShapeButtonScale"
    )
    val shape = expressiveControlShape(
        token = shapeToken,
        pressed = isPressed,
        startAngle = startAngle
    )

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = shape,
        color = animatedContainerColor,
        contentColor = animatedContentColor,
        tonalElevation = 3.dp,
        shadowElevation = 0.dp,
        interactionSource = interactionSource
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedContentColor,
                modifier = Modifier.graphicsLayer { rotationZ = iconRotation }
            )
        }
    }
}

@Composable
private fun PourLabel(icon: ImageVector, label: String) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Text(text = label, maxLines = 1)
}

/** The + button's menu as a window of its own: without glass, and where there is no room to pour it out. */
@Composable
private fun ImageActionMenu(
    expanded: Boolean,
    place: MenuPlace,
    onDismiss: () -> Unit,
    onAttachImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onGenerateImage: () -> Unit,
    onCompareModels: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            visible = true
        } else {
            delay(MaterialChatMotion.Durations.Short.toLong())
            visible = false
        }
    }
    if (!visible) return

    // Starts closed, so the menu grows out of the button; it used to pop in at full size.
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { open = expanded }

    val density = LocalDensity.current
    // Reveal reads as the menu growing out of the + button: it scales from the button's
    // bottom-start corner on the spatial spring, and the group's outer corner relaxes from the
    // button's roundness to the group's 20dp as it lands.
    val menuScale by animateFloatAsState(
        targetValue = if (open) 1f else 0.6f,
        animationSpec = ExpressiveMotion.Spatial.playful(),
        label = "imageActionMenuScale"
    )
    val menuOuterCorner by animateDpAsState(
        targetValue = if (open) 20.dp else 24.dp,
        animationSpec = ExpressiveMotion.Spatial.shapeMorph(),
        label = "imageActionMenuCorner"
    )
    val menuAlpha by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = ExpressiveMotion.Effects.alpha(),
        label = "imageActionMenuAlpha"
    )
    val menuOffset by animateFloatAsState(
        targetValue = if (open) 0f else 10f,
        animationSpec = ExpressiveMotion.Spatial.playful(),
        label = "imageActionMenuOffset"
    )
    val menuOffsetPx = with(density) { menuOffset.dp.toPx() }

    val pageHasGlass = glassScope() != null
    val page = glassPageBehind()
    Popup(
        popupPositionProvider = place,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        // One connected vertical group (2dp joins, per-position corners) instead of four
        // floating pills.
        val innerCorner = 8.dp
        val reveal = Modifier.graphicsLayer {
            alpha = menuAlpha
            scaleX = menuScale
            scaleY = menuScale
            translationY = menuOffsetPx
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)
        }
        PopupGlass(pageHasGlass, page, reveal) { menuGlass ->
        val menuGroup = remember { GlassGroup(mergeRadius = 6.dp) }
        Column(
            verticalArrangement = Arrangement.spacedBy(if (menuGlass != null) 4.dp else 2.dp),
            horizontalAlignment = Alignment.Start,
            modifier = Modifier
                .wrapContentWidth(Alignment.Start)
                .then(if (menuGlass == null) reveal else Modifier)
        ) {
            ImageActionPill(
                icon = Icons.Filled.PhotoCamera,
                label = "Take photo",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                restingShape = RoundedCornerShape(
                    topStart = menuOuterCorner, topEnd = menuOuterCorner,
                    bottomStart = innerCorner, bottomEnd = innerCorner
                ),
                glassGroup = menuGroup,
                onClick = onTakePhoto
            )
            ImageActionPill(
                icon = Icons.Filled.AddPhotoAlternate,
                label = "Attach photo",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                restingShape = RoundedCornerShape(innerCorner),
                glassGroup = menuGroup,
                onClick = onAttachImage
            )
            ImageActionPill(
                icon = Icons.Filled.AutoAwesome,
                label = "Create image",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                restingShape = RoundedCornerShape(innerCorner),
                glassGroup = menuGroup,
                onClick = onGenerateImage
            )
            ImageActionPill(
                icon = Icons.AutoMirrored.Filled.CompareArrows,
                label = "Compare models",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                restingShape = RoundedCornerShape(
                    topStart = innerCorner, topEnd = innerCorner,
                    bottomStart = menuOuterCorner, bottomEnd = menuOuterCorner
                ),
                glassGroup = menuGroup,
                onClick = onCompareModels
            )
        }
        }
    }
}

@Composable
private fun ImageActionPill(
    icon: ImageVector,
    label: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    restingShape: Shape = CustomShapes.Pill,
    glassGroup: GlassGroup? = null
) {
    val haptics = rememberHapticFeedback()
    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = { haptics.perform(HapticPattern.CLICK); onClick() },
            containerColor = containerColor,
            contentColor = contentColor,
            cornerRadius = 20.dp,
            group = glassGroup,
            minContrast = GLASS_TEXT_CONTRAST,
            minTint = GLASS_FROSTED_TINT,
            appearance = GlassMenuAppearance
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(text = label, style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    // Press morph: the item squares to 12dp on every corner and compresses slightly.
    val pressedCorner by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 0.dp,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "imageActionPillPressCorner"
    )
    val shape = if (isPressed || pressedCorner > 0.dp) CustomShapes.ButtonPressed else restingShape
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "imageActionPillScale"
    )
    Surface(
        onClick = {
            haptics.perform(HapticPattern.CLICK)
            onClick()
        },
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 3.dp,
        interactionSource = interactionSource,
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            modifier = Modifier
                .animateContentSize(animationSpec = ExpressiveMotion.Spatial.playful())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = contentColor
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReasoningEffortSelector(
    reasoningEffort: ReasoningEffort,
    enabled: Boolean,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    glassRow: GlassNeighbours,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var menuVisible by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val options = remember { ReasoningEffort.values().toList() }
    val itemAnimations = remember { options.map { Animatable(0f) } }
    val pour = rememberGlassPour(options.size)
    val isOpen = expanded || pour.open
    val scope = rememberCoroutineScope()
    var selectedEffort by remember { mutableStateOf(reasoningEffort) }
    val haptics = rememberHapticFeedback()

    LaunchedEffect(reasoningEffort) {
        selectedEffort = reasoningEffort
    }

    LaunchedEffect(expanded) {
        if (expanded) {
            menuVisible = true
            itemAnimations.forEachIndexed { index, animatable ->
                launch {
                    delay((options.size - 1 - index) * 45L)
                    animatable.animateTo(
                        targetValue = 1f,
                        animationSpec = ExpressiveMotion.Spatial.playful()
                    )
                }
            }
        } else {
            itemAnimations.forEachIndexed { index, animatable ->
                launch {
                    delay(index * 25L)
                    animatable.animateTo(
                        targetValue = 0f,
                        animationSpec = ExpressiveMotion.Spatial.playful()
                    )
                }
            }
            delay(MaterialChatMotion.Durations.Short.toLong())
            menuVisible = false
        }
    }

    val menuScale by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.92f,
        animationSpec = ExpressiveMotion.Spatial.playful(),
        label = "reasoningMenuScale"
    )

    val menuAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = ExpressiveMotion.Effects.alpha(),
        label = "reasoningMenuAlpha"
    )

    val menuOffset by animateFloatAsState(
        targetValue = if (expanded) 0f else 12f,
        animationSpec = ExpressiveMotion.Spatial.playful(),
        label = "reasoningMenuOffset"
    )

    val menuOffsetPx = with(density) { menuOffset.dp.toPx() }
    val itemOffsetPx = with(density) { 18.dp.toPx() }
    val cascadeStepPx = with(density) { 6.dp.toPx() }
    val menuPlace = rememberMenuPlace(
        offset = popupOffset(with(density) { (48.dp + 8.dp).roundToPx() }, glassScope() != null, endAligned = true),
        endAligned = true,
        open = menuVisible
    )

    val isActive = selectedEffort != ReasoningEffort.NONE
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val buttonSize = 48.dp
    val reasoningToken = when {
        isOpen -> ExpressiveShapeToken.Flower
        isActive -> ExpressiveShapeToken.Puffy
        else -> ExpressiveShapeToken.Cookie
    }
    val reasoningAngle = if (isOpen) 12 else if (isActive) 8 else 45
    val reasoningShape = expressiveControlShape(
        token = reasoningToken,
        pressed = isPressed,
        startAngle = reasoningAngle
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.9f else 1f,
        animationSpec = ExpressiveMotion.Press.Scale,
        label = "reasoningButtonScale"
    )
    // M3 Expressive: Container color reflects reasoning effort intensity. While the selector
    // is disabled (a reply is streaming) it drops to the same neutral fill as the plus button,
    // so the stop button is the only accented control in the composer row (ChatContrastTest).
    val baseContainerColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> when (selectedEffort) {
            ReasoningEffort.NONE -> MaterialTheme.colorScheme.surfaceContainerHigh
            ReasoningEffort.LOW -> MaterialTheme.colorScheme.tertiaryContainer
            ReasoningEffort.MEDIUM -> MaterialTheme.colorScheme.secondaryContainer
            ReasoningEffort.HIGH -> MaterialTheme.colorScheme.primaryContainer
            ReasoningEffort.XHIGH -> MaterialTheme.colorScheme.primaryContainer
            ReasoningEffort.MAX -> MaterialTheme.colorScheme.primaryContainer
        }
    }
    val containerColor by animateColorAsState(
        targetValue = if (isPressed) {
            baseContainerColor.copy(alpha = 0.85f)
        } else {
            baseContainerColor
        },
        animationSpec = ExpressiveMotion.SpringSpecs.ColorTransition,
        label = "reasoningButtonColor"
    )
    // Content color matches container style
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> when (selectedEffort) {
            ReasoningEffort.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
            ReasoningEffort.LOW -> MaterialTheme.colorScheme.onTertiaryContainer
            ReasoningEffort.MEDIUM -> MaterialTheme.colorScheme.onSecondaryContainer
            ReasoningEffort.HIGH -> MaterialTheme.colorScheme.onPrimaryContainer
            ReasoningEffort.XHIGH -> MaterialTheme.colorScheme.onPrimaryContainer
            ReasoningEffort.MAX -> MaterialTheme.colorScheme.onPrimaryContainer
        }
    }

    // Use filled icon for higher thinking intensity, outlined for lower
    val reasoningIcon = when (selectedEffort) {
        ReasoningEffort.NONE, ReasoningEffort.LOW -> Icons.Outlined.Lightbulb
        else -> Icons.Filled.Lightbulb
    }
    val glass = glassScope()
    val onToggle = {
        if (enabled) {
            haptics.perform(HapticPattern.CLICK)
            if (glass != null && (pour.open || pour.fits(density))) pour.open = !pour.open else expanded = !expanded
        }
    }

    Box(modifier = modifier.glassPourButton(pour).menuButton(menuPlace)) {
        glass?.GlassButton(
            onClick = onToggle,
            enabled = enabled,
            containerColor = baseContainerColor,
            contentColor = contentColor,
            cornerRadius = if (isOpen) 14.dp else 24.dp,
            shape = reasoningToken,
            startAngle = reasoningAngle,
            neighbours = glassRow,
            place = COMPOSER_EFFORT,
            group = pour.buttonGroup,
            appearance = pour.buttonAppearance,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .glassLeaving(glassRow.pieces[COMPOSER_EFFORT], from = (-56).dp)
        ) {
            Icon(reasoningIcon, contentDescription = "Reasoning: ${selectedEffort.displayName}")
        }
        val scheme = MaterialTheme.colorScheme
        glass?.GlassPourMenu(
            pour = pour,
            items = options.map { option ->
                val chosen = option == selectedEffort
                GlassPourItem(
                    containerColor = if (chosen) scheme.primaryContainer else scheme.tertiaryContainer,
                    contentColor = if (chosen) scheme.onPrimaryContainer else scheme.onTertiaryContainer,
                    onClick = {
                        haptics.perform(HapticPattern.CLICK)
                        selectedEffort = option
                        onReasoningEffortChange(option)
                        pour.open = false
                    },
                    selected = chosen
                ) {
                    Text(text = option.displayName, maxLines = 1)
                    if (chosen) Icon(imageVector = Icons.Filled.Check, contentDescription = null)
                }
            },
            fromEnd = true,
            onTick = { haptics.perform(HapticPattern.SEGMENT_TICK) }
        )
        if (glass == null) Surface(
            onClick = onToggle,
            enabled = enabled,
            shape = reasoningShape,
            color = containerColor,
            contentColor = contentColor,
            interactionSource = interactionSource,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(buttonSize)
                .graphicsLayer {
                    scaleX = buttonScale
                    scaleY = buttonScale
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = reasoningIcon,
                    contentDescription = "Reasoning: ${selectedEffort.displayName}"
                )
            }
        }

        val page = glassPageBehind()
        if (menuVisible) {
            Popup(
                popupPositionProvider = menuPlace,
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true)
            ) {
                val reveal = Modifier.graphicsLayer {
                    scaleX = menuScale
                    scaleY = menuScale
                    alpha = menuAlpha
                    translationX = menuOffsetPx
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)
                }
                PopupGlass(glass != null, page, reveal) { menuGlass ->
                // Drops of one piece of glass while they come out, separate values once they are there.
                val menuGroup = remember { GlassGroup(mergeRadius = 0.dp) }
                if (menuGlass != null) LaunchedEffect(menuGroup) {
                    snapshotFlow { itemAnimations.sumOf { it.value.toDouble() }.toFloat() / itemAnimations.size }
                        .collect { p -> val e = p.coerceIn(0f, 1f); menuGroup.mergeRadius = 24.dp * (4f * e * (1f - e)) }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .wrapContentWidth(Alignment.End)
                        .then(if (menuGlass == null) reveal else Modifier)
                ) {
                    options.forEachIndexed { index, option ->
                        val progress = itemAnimations[index].value
                        val cascadeOffsetPx = itemOffsetPx +
                            (options.size - index - 1) * cascadeStepPx
                        ReasoningOptionPill(
                            option = option,
                            selected = option == selectedEffort,
                            onClick = {
                                selectedEffort = option
                                onReasoningEffortChange(option)
                                scope.launch {
                                    delay(MaterialChatMotion.Durations.Short.toLong() / 2)
                                    expanded = false
                                }
                            },
                            glassGroup = menuGroup,
                            modifier = if (menuGlass != null) Modifier
                                .align(Alignment.End)
                                .offset { IntOffset(((1f - itemAnimations[index].value) * cascadeOffsetPx).roundToInt(), 0) }
                                .glassShrink(aboutEachCenter = true) { itemAnimations[index].value.coerceAtLeast(0f) }
                            else Modifier
                                .align(Alignment.End)
                                .graphicsLayer {
                                    alpha = progress
                                    scaleX = 0.9f + (0.1f * progress)
                                    scaleY = 0.9f + (0.1f * progress)
                                    translationX = (1f - progress) * cascadeOffsetPx
                                }
                        )
                    }
                }
                }
            }
        }
    }
}

/** Room around a glass menu, so a pressed value can grow. */
private val PopupGlassRoom = 16.dp

@Composable
private fun popupOffset(aboveAnchor: Int, glass: Boolean, endAligned: Boolean): IntOffset {
    val room = if (glass) with(LocalDensity.current) { PopupGlassRoom.roundToPx() } else 0
    return IntOffset(if (endAligned) room else -room, room - aboveAnchor)
}

/** A menu is a window of its own; its glass bends the page under it. */
@Composable
private fun PopupGlass(on: Boolean, behind: GlassScopeImpl?, reveal: Modifier, content: @Composable (GlassScope?) -> Unit) {
    if (!on) {
        content(null)
        return
    }
    // The reveal moves the whole host: glass does not follow a scale or a fade between it and the host.
    GlassHost(modifier = reveal, behind = behind) { Box(Modifier.padding(PopupGlassRoom)) { content(glassScope()) } }
}

@Composable
private fun ReasoningOptionPill(
    option: ReasoningEffort,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glassGroup: GlassGroup? = null
) {
    val haptics = rememberHapticFeedback()
    // M3 Expressive: Use tertiary container for unselected to create better contrast
    // and primary container for selected state
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        animationSpec = ExpressiveMotion.SpringSpecs.ColorTransition,
        label = "reasoningPillColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onTertiaryContainer
        },
        animationSpec = ExpressiveMotion.SpringSpecs.ColorTransition,
        label = "reasoningPillContent"
    )

    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = { haptics.perform(HapticPattern.CLICK); onClick() },
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            cornerRadius = if (selected) 16.dp else 24.dp,
            group = glassGroup,
            minContrast = GLASS_TEXT_CONTRAST,
            minTint = GLASS_FROSTED_TINT,
            appearance = GlassMenuAppearance,
            modifier = modifier
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(text = option.displayName, style = MaterialTheme.typography.labelLarge)
                if (selected) Icon(imageVector = Icons.Filled.Check, contentDescription = null)
            }
        }
        return
    }

    // M3 Expressive: Use tonal differentiation without shadows
    Surface(
        onClick = { haptics.perform(HapticPattern.CLICK); onClick() },
        shape = CustomShapes.Pill,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .animateContentSize(animationSpec = ExpressiveMotion.Spatial.playful())
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = option.displayName,
                style = MaterialTheme.typography.labelLarge
            )
            AnimatedVisibility(
                visible = selected,
                enter = scaleIn(
                    animationSpec = ExpressiveMotion.Spatial.scale(),
                    initialScale = 0.6f
                ) + fadeIn(
                    animationSpec = ExpressiveMotion.Effects.alpha()
                ),
                exit = scaleOut(
                    animationSpec = ExpressiveMotion.Spatial.scale(),
                    targetScale = 0.6f
                ) + fadeOut(
                    animationSpec = ExpressiveMotion.Effects.alpha()
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null
                )
            }
        }
    }
}

/**
 * Row of attachment previews with remove buttons. Shared with the assistant overlay so pending
 * photos look the same in both composers.
 */
@Composable
internal fun AttachmentPreviewRow(
    attachments: List<Attachment>,
    onRemoveAttachment: (Attachment) -> Unit,
    modifier: Modifier = Modifier
) {
    // Pending attachments read as one connected group: per-position corners (16dp outer,
    // 8dp joins) on the thumbnails, close joins between them.
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        attachments.forEachIndexed { index, attachment ->
            AttachmentPreviewItem(
                attachment = attachment,
                onRemove = { onRemoveAttachment(attachment) },
                shape = positionCorners(
                    index = index,
                    count = attachments.size,
                    outer = 16.dp,
                    inner = 8.dp
                ).toShape()
            )
        }
    }
}

/**
 * Single attachment preview with remove button.
 */
@Composable
private fun AttachmentPreviewItem(
    attachment: Attachment,
    onRemove: () -> Unit,
    shape: Shape = ExpressiveShapes.ContentBlock
) {
    val haptics = rememberHapticFeedback()
    val context = LocalContext.current
    val imageRequest = remember(attachment.uri, context) {
        ImageRequest.Builder(context)
            .data(attachment.uri)
            .crossfade(true)
            .build()
    }
    Box(
        modifier = Modifier.size(72.dp)
    ) {
        // Image thumbnail
        AsyncImage(
            model = imageRequest,
            contentDescription = "Attached image",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(shape)
                .align(Alignment.BottomStart)
        )

        // Remove button - 48dp touch target with 24dp visual
        Box(
            modifier = Modifier
                .size(48.dp)
                .align(Alignment.TopEnd)
                .offset(x = 12.dp, y = (-12).dp)
                // Round, like the button it belongs to; the ripple used to be a square.
                .clip(CircleShape)
                .clickable(role = Role.Button) { haptics.perform(HapticPattern.CLICK); onRemove() },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove attachment",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
