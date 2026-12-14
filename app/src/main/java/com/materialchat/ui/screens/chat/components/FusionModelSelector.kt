package com.materialchat.ui.screens.chat.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.AiModel
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveButtonColors
import com.materialchat.ui.components.ExpressiveButtonStyle
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.SheetGutter
import com.materialchat.ui.components.SheetHeader
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes

/** Minimum touch target for every selectable row (Material accessibility guidance). */
private val MinRowHeight = 48.dp

/** Maximum number of models that can be fused. */
private const val MaxFusionModels = 3

/**
 * Bottom sheet for selecting models for fusion mode.
 *
 * The whole sheet is a single scrollable [LazyColumn], so the model list, judge list and the
 * Start button share one scroll container. Nested fixed-height lists used to push Start off
 * short screens with no way to reach it.
 *
 * Each row is one semantic target: a `toggleable` (checkbox role) for models and a `selectable`
 * (radio role) for the judge. The checkbox and radio glyphs have no callbacks of their own, so
 * TalkBack and switch access see one element per row, not a glyph plus a row.
 *
 * @param isVisible Whether the sheet is visible
 * @param models Available models to choose from
 * @param isLoading Whether models are still loading
 * @param selectedModelIds Set of currently selected model IDs
 * @param judgeModelId The currently selected judge model ID
 * @param onModelToggle Callback when a model is toggled
 * @param onJudgeModelSelect Callback when a judge model is selected
 * @param onStartFusion Callback when the "Start Fusion" button is tapped
 * @param onDismiss Callback when the sheet is dismissed
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FusionModelSelector(
    isVisible: Boolean,
    models: List<AiModel>,
    isLoading: Boolean,
    selectedModelIds: Set<String>,
    judgeModelId: String?,
    onModelToggle: (AiModel) -> Unit,
    onJudgeModelSelect: (AiModel) -> Unit,
    onStartFusion: () -> Unit,
    onDismiss: () -> Unit
) {
    if (isVisible) {
        val haptics = rememberHapticFeedback()
        val sheetState = rememberModalBottomSheetState()
        val choices = androidx.compose.runtime.remember(models) { models.distinctBy { it.id } }
        val selectedCount = selectedModelIds.size
        val canStart = selectedCount in 2..MaxFusionModels && choices.any { it.id == judgeModelId } &&
            selectedModelIds.all { id -> choices.any { it.id == id } }

        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            // Same sheet family as settings: top-only squircle, low container tier, default
            // drag handle, headline title with a close affordance.
            shape = ExpressiveShapes.BottomSheet,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SheetGutter)
                    .animateContentSize(
                        animationSpec = ExpressiveMotion.Spatial.contentSize()
                    ),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                item(key = "header") {
                    SheetHeader(title = "Response fusion", onClose = onDismiss)
                }

                item(key = "intro") {
                    Text(
                        text = "Select 2-3 models to query in parallel, then pick a judge to synthesize the best response.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
                    )
                }

                item(key = "models-header") {
                    Text(
                        text = "Models ($selectedCount/$MaxFusionModels)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }

                when {
                    isLoading && models.isEmpty() -> item(key = "models-loading") {
                        LoadingRow(text = "Loading models\u2026")
                    }

                    models.isEmpty() -> item(key = "models-empty") {
                        Text(
                            text = "No models available for this provider.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }

                    else -> items(choices, key = { "model-${it.id}" }) { model ->
                        val isSelected = selectedModelIds.contains(model.id)
                        val canSelect = isSelected || selectedCount < MaxFusionModels

                        ModelToggleRow(
                            name = model.name,
                            isSelected = isSelected,
                            enabled = canSelect,
                            onToggle = {
                                haptics.perform(HapticPattern.SEGMENT_TICK)
                                onModelToggle(model)
                            }
                        )
                    }
                }

                if (selectedCount >= 2) {
                    item(key = "judge-divider") {
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "Judge model",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        Text(
                            text = "The judge synthesizes all responses into one answer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    items(choices, key = { "judge-${it.id}" }) { model ->
                        val isJudge = model.id == judgeModelId

                        JudgeRow(
                            name = model.name,
                            isJudge = isJudge,
                            onSelect = {
                                if (!isJudge) haptics.perform(HapticPattern.SEGMENT_TICK)
                                onJudgeModelSelect(model)
                            }
                        )
                    }
                }

                item(key = "start") {
                    Spacer(modifier = Modifier.height(20.dp))

                    // The shared expressive button (press shape morph, scale dip, click haptic)
                    // on the theme's tertiary filled pair, matching the sheet's tertiary accents.
                    ExpressiveButton(
                        onClick = onStartFusion,
                        enabled = canStart,
                        modifier = Modifier.fillMaxWidth(),
                        text = "Start fusion",
                        leadingIcon = Icons.AutoMirrored.Filled.Send,
                        style = ExpressiveButtonStyle.Filled,
                        colors = ExpressiveButtonColors.tertiary()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinRowHeight)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LoadingIndicator(
            modifier = Modifier.size(32.dp),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ModelToggleRow(
    name: String,
    isSelected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinRowHeight)
            .clip(ExpressiveShapes.MenuSelection)
            .toggleable(
                value = isSelected,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { onToggle() }
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // onCheckedChange = null: the enclosing row owns the tap and the semantics, so the
        // checkbox is decorative and cannot become a second focus target.
        Checkbox(
            checked = isSelected,
            onCheckedChange = null,
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.tertiary,
                checkmarkColor = MaterialTheme.colorScheme.onTertiary
            )
        )
        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                isSelected -> MaterialTheme.colorScheme.tertiary
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun JudgeRow(
    name: String,
    isJudge: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinRowHeight)
            .clip(ExpressiveShapes.MenuSelection)
            .selectable(
                selected = isJudge,
                role = Role.RadioButton,
                onClick = onSelect
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Radio is decorative (onClick = null); the row carries the selectable semantics.
        RadioButton(
            selected = isJudge,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.tertiary
            )
        )
        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isJudge) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isJudge) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f)
        )

        if (isJudge) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.tertiary
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}
