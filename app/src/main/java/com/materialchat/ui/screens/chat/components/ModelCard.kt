package com.materialchat.ui.screens.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.util.RecentModels
import com.materialchat.domain.util.splitByRecentUse
import com.materialchat.ui.components.AppBottomSheet
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveFilterChip
import com.materialchat.ui.components.FollowSwitch
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.SheetGutter
import com.materialchat.ui.components.isShortScreen
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.SquircleShape
import com.materialchat.ui.util.ModelNameParser
import kotlinx.coroutines.launch

/** What the two models of a vs would answer. */
enum class VsQuestion {
    /** The message in the message box. */
    DRAFT,

    /** The box is empty: the two wait for the message the user writes next. */
    NEXT_MESSAGE,

    /** The card was opened from a reply: the question of that reply, once more. */
    LAST_QUESTION
}

/** From this many models on, the list can be searched. */
private const val SEARCH_FROM = 6

/** The card is as tall as it needs for a comfortable list, also when a page has little to show. */
private val CARD_MAX_HEIGHT = 560.dp

/**
 * The card behind the model chip, the + menu and the redo button of a reply. Page one changes the
 * model of the chat, or answers a reply's question again with another one. Page two asks two models
 * the same question. Swiping and the switch on top both lead from one to the other.
 *
 * @param currentModel The id of the chat's model
 * @param usedModels Names of the models used last, newest first
 * @param showsNiceNames Whether models show as a readable name and a provider instead of their id
 * @param provider The provider to show at first, or null for all
 * @param question What a vs would ask
 * @param opensOnVs Whether page two is the first to show
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelCard(
    currentModel: String,
    models: List<AiModel>,
    usedModels: List<String>,
    isLoading: Boolean,
    showsNiceNames: Boolean,
    provider: String?,
    question: VsQuestion,
    onLoadModels: () -> Unit,
    onSwitch: (AiModel) -> Unit,
    onStartVs: (AiModel, AiModel) -> Unit,
    onDismiss: () -> Unit,
    opensOnVs: Boolean = false
) {
    // Set when the card opens: a sent message leaves the box empty while the card still slides out.
    val asks = rememberSaveable { question }
    val isRedo = asks == VsQuestion.LAST_QUESTION
    LaunchedEffect(Unit) { if (models.isEmpty() && !isLoading) onLoadModels() }
    // Set when the card opens: a reply ending behind it must not move the rows.
    val choices = remember(models, usedModels.isEmpty()) {
        models.distinctBy { it.id }.splitByRecentUse(usedModels) { it.id }
    }
    val pagerState = rememberPagerState(initialPage = if (opensOnVs) 1 else 0) { 2 }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    /** Does it at once, while the card slides out. */
    fun closeAnd(action: () -> Unit) {
        if (sheetState.targetValue == SheetValue.Hidden) return
        action()
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    AppBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // The sheet itself makes room for the keyboard.
        Column(modifier = Modifier.fillMaxWidth()) {
            FollowSwitch(
                pagerState = pagerState,
                labels = listOf(if (isRedo) "Redo" else "Switch", "Compare"),
                descriptions = listOf(if (isRedo) "Redo with another model" else "Switch model", "Compare two models"),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SheetGutter)
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .height(CARD_MAX_HEIGHT),
                verticalAlignment = Alignment.Top
            ) { page ->
                when {
                    models.isEmpty() -> ModelsMissing(isLoading, onLoadModels)
                    page == 0 -> SwitchPage(
                        currentModel = currentModel,
                        choices = choices,
                        showsNiceNames = showsNiceNames,
                        initialProvider = provider,
                        isRedo = isRedo,
                        onSwitch = { model -> closeAnd { onSwitch(model) } }
                    )
                    else -> VsPage(
                        currentModel = currentModel,
                        choices = choices,
                        showsNiceNames = showsNiceNames,
                        question = asks,
                        onStart = { first, second -> closeAnd { onStartVs(first, second) } }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelsMissing(isLoading: Boolean, onLoadModels: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(SheetGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        if (isLoading) LoadingIndicator(modifier = Modifier.size(48.dp), color = MaterialTheme.colorScheme.primary)
        Text(
            text = if (isLoading) "Loading models\u2026" else "No models available",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!isLoading) ExpressiveButton(onClick = onLoadModels, text = ChatErrorCopy.TRY_AGAIN)
    }
}

@Composable
private fun SwitchPage(
    currentModel: String,
    choices: RecentModels<AiModel>,
    showsNiceNames: Boolean,
    initialProvider: String?,
    isRedo: Boolean,
    onSwitch: (AiModel) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = choices.recent + choices.others
    val providers = remember(all) { all.map { providerOf(it) }.filterNotNull().distinct().sorted() }
    var provider by rememberSaveable {
        mutableStateOf(initialProvider?.let { wanted -> providers.find { it.equals(wanted, ignoreCase = true) } })
    }
    val matches = remember(choices, query, provider) {
        fun List<AiModel>.shown() = filter { (provider == null || providerOf(it) == provider) && it.matches(query) }
        RecentModels(choices.recent.shown(), choices.others.shown())
    }
    val sideBySide = isCardWide()

    @Composable
    fun ProviderChip(name: String?) = ExpressiveFilterChip(
        selected = provider == name,
        onClick = { provider = if (provider == name) null else name },
        label = { Text(name ?: "All") }
    )

    @Composable
    fun Controls() {
        if (isRedo) Text(
            text = "Pick a model to answer your question again.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SheetGutter).padding(top = 16.dp)
        )
        if (all.size >= SEARCH_FROM) {
            SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search models")
        }
        val chips = if (providers.size > 1) listOf(null) + providers else emptyList()
        if (chips.isNotEmpty() && sideBySide) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = SheetGutter).padding(top = 8.dp)
            ) {
                chips.forEach { ProviderChip(it) }
            }
        } else if (chips.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = SheetGutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                items(chips) { ProviderChip(it) }
            }
        }
    }

    @Composable
    fun Models(modifier: Modifier) {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(start = SheetGutter, end = SheetGutter, bottom = 24.dp)
        ) {
            if (matches.recent.isEmpty() && matches.others.isEmpty()) item {
                Text(
                    text = if (query.isBlank()) "No models for this provider" else "No models match \"$query\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
            modelRows(matches, showsNiceNames, isSelected = { it.id == currentModel || it.name == currentModel }, onClick = onSwitch)
        }
    }

    if (sideBySide) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) { Controls() }
            Models(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Controls()
            Models(Modifier.fillMaxWidth().weight(1f))
        }
    }
}

/** On a phone on its side, what stands above a list would leave no room for it. There it goes beside it. */
@Composable
private fun isCardWide(): Boolean = isShortScreen() && LocalConfiguration.current.screenWidthDp >= 560

@Composable
private fun VsPage(
    currentModel: String,
    choices: RecentModels<AiModel>,
    showsNiceNames: Boolean,
    question: VsQuestion,
    onStart: (AiModel, AiModel) -> Unit
) {
    // A picture and a text cannot be compared by a vote.
    val textModels = remember(choices) {
        RecentModels(choices.recent.filterNot { isImageGenerationModel(it.id) }, choices.others.filterNot { isImageGenerationModel(it.id) })
    }
    val all = textModels.recent + textModels.others
    var firstId by rememberSaveable { mutableStateOf((all.find { it.id == currentModel } ?: all.firstOrNull())?.id) }
    var secondId by rememberSaveable { mutableStateOf(all.find { it.id != firstId }?.id) }
    // The chat's own model is there already, so the list picks its opponent.
    var picking by rememberSaveable { mutableIntStateOf(1) }
    val first = all.find { it.id == firstId }
    val second = all.find { it.id == secondId }

    @Composable
    fun Sides() {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VsSide(first, showsNiceNames, isPicking = picking == 0, onClick = { picking = 0 }, Modifier.weight(1f))
            Text(
                text = "vs",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            VsSide(second, showsNiceNames, isPicking = picking == 1, onClick = { picking = 1 }, Modifier.weight(1f))
        }
    }

    @Composable
    fun Rules() {
        Text(
            text = when (question) {
                VsQuestion.DRAFT -> "Both answer the message you just wrote."
                VsQuestion.NEXT_MESSAGE -> "Both answer the next message you write."
                VsQuestion.LAST_QUESTION -> "Both answer your last question again."
            } + " You see who is who after your vote.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }

    /** The models, with [above] scrolling along on top of them. */
    @Composable
    fun Models(modifier: Modifier, top: Dp, above: LazyListScope.() -> Unit = {}) {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(start = SheetGutter, end = SheetGutter, top = top, bottom = 8.dp)
        ) {
            above()
            modelRows(
                textModels,
                showsNiceNames,
                isSelected = { it.id == if (picking == 0) firstId else secondId },
                selectedDescription = "Selected",
                onClick = { model ->
                    // Picking the model of the other side swaps the two.
                    if (picking == 0) {
                        if (model.id == secondId) secondId = firstId
                        firstId = model.id
                    } else {
                        if (model.id == firstId) secondId?.let { firstId = it }
                        secondId = model.id
                    }
                }
            )
        }
    }

    @Composable
    fun AskBoth() {
        ExpressiveButton(
            onClick = { if (first != null && second != null) onStart(first, second) },
            text = if (question == VsQuestion.NEXT_MESSAGE) "Use these two" else "Ask both",
            enabled = first != null && second != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SheetGutter)
                .padding(top = 8.dp, bottom = 16.dp)
        )
    }

    if (isCardWide()) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = SheetGutter, end = SheetGutter, top = 16.dp)
                ) {
                    Sides()
                    Rules()
                }
                AskBoth()
            }
            Models(Modifier.weight(1f).fillMaxHeight(), top = 0.dp)
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Models(Modifier.fillMaxWidth().weight(1f), top = 16.dp) {
                item(key = "sides") { Sides() }
                item(key = "rules") { Rules() }
            }
            AskBoth()
        }
    }
}

/** One of the two models of a vs. The list below fills the one that is marked. */
@Composable
private fun VsSide(
    model: AiModel?,
    showsNiceNames: Boolean,
    isPicking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Low as well then, and the list beside it names the provider.
    val isLow = isCardWide()
    val haptics = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(
        targetValue = if (isPicking) scheme.primaryContainer else scheme.surfaceContainerHighest,
        animationSpec = ExpressiveMotion.Effects.color(),
        label = "vsSideFill"
    )
    val radius by animateDpAsState(
        targetValue = if (isPressed || !isPicking) ExpressiveShapes.RowTile.Resting else ExpressiveShapes.SwipeAction.Emphasized,
        animationSpec = ExpressiveMotion.Press.Shape,
        label = "vsSideRadius"
    )
    val content = if (isPicking) scheme.onPrimaryContainer else scheme.onSurface
    Column(
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .clip(SquircleShape(radius))
            .background(fill)
            .selectable(selected = isPicking, interactionSource = interactionSource, indication = null, role = Role.RadioButton) {
                haptics.perform(HapticPattern.SEGMENT_TICK)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = if (isLow) 8.dp else 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = model?.let { titleOf(it, showsNiceNames) } ?: "Pick a model",
            style = MaterialTheme.typography.titleSmall,
            color = content,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        model?.takeIf { showsNiceNames && !isLow }?.let { providerOf(it) }?.let { provider ->
            Text(
                text = provider,
                style = MaterialTheme.typography.bodySmall,
                color = if (isPicking) content else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The models used last under a heading of their own, then all the others. */
private fun LazyListScope.modelRows(
    models: RecentModels<AiModel>,
    showsNiceNames: Boolean,
    isSelected: (AiModel) -> Boolean,
    selectedDescription: String = "Current model",
    onClick: (AiModel) -> Unit
) {
    fun section(title: String, rows: List<AiModel>) {
        if (rows.isEmpty()) return
        item(key = "heading $title") {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 12.dp, top = 16.dp, bottom = 4.dp)
                    .semantics { heading() }
            )
        }
        items(rows, key = { "model ${it.id}" }) { model ->
            ModelRow(
                name = titleOf(model, showsNiceNames),
                provider = if (showsNiceNames) providerOf(model) else null,
                isSelected = isSelected(model),
                selectedDescription = selectedDescription,
                onClick = { onClick(model) }
            )
        }
    }
    section("Recent", models.recent)
    section(if (models.recent.isEmpty()) "Models" else "Other models", models.others)
}

internal fun titleOf(model: AiModel, showsNiceNames: Boolean): String =
    if (showsNiceNames) ModelNameParser.parse(model.id).model else model.name

/** The company behind a model, or null when its id does not say. */
private fun providerOf(model: AiModel): String? =
    ModelNameParser.parse(model.id).provider.takeIf { it != "Provider" }

private fun AiModel.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val parsed = ModelNameParser.parse(id)
    return listOf(id, name, parsed.model, parsed.provider).any { it.contains(query.trim(), ignoreCase = true) }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String) {
    val keyboardController = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SheetGutter)
            .padding(top = 12.dp),
        placeholder = { Text(text = placeholder, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                }
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = CustomShapes.Pill,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() })
    )
}
