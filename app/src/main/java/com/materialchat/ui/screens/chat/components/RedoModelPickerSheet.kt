package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.components.AppBottomSheet
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.util.recentlyUsedFirst
import com.materialchat.ui.components.SheetGutter
import com.materialchat.ui.components.SheetHeader
import com.materialchat.ui.theme.ExpressiveMotion

/**
 * Bottom sheet for picking a model to redo the response with.
 *
 * @param isVisible Whether the sheet is visible
 * @param models Available models to choose from
 * @param usedModels Names of the models used last, newest first; they come first here
 * @param isLoading Whether models are still loading
 * @param currentModelName The current model name (shown with a checkmark)
 * @param onModelSelected Callback when a model is selected
 * @param onDismiss Callback when the sheet is dismissed
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RedoModelPickerSheet(
    isVisible: Boolean,
    models: List<AiModel>,
    usedModels: List<String>,
    isLoading: Boolean,
    currentModelName: String,
    onModelSelected: (AiModel) -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState()
) {
    if (isVisible) {
        // Set when the sheet opens: a reply ending behind it must not move the rows.
        val choices = remember(models, usedModels.isEmpty()) { models.recentlyUsedFirst(usedModels) { it.id } }
        AppBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SheetGutter)
                    .padding(bottom = 32.dp)
                    .animateContentSize(
                        animationSpec = ExpressiveMotion.Spatial.contentSize()
                    )
            ) {
                SheetHeader(title = "Redo with model", onClose = onDismiss)

                Text(
                    text = "Choose a model to regenerate this response",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
                )

                if (isLoading && models.isEmpty()) {
                    // Same loading language as the header's model picker: the M3 Expressive
                    // LoadingIndicator next to the status line.
                    Row(
                        modifier = Modifier.padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LoadingIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Loading models\u2026",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 400.dp)
                    ) {
                        items(choices) { model ->
                            ModelRow(
                                name = model.name,
                                isSelected = model.id == currentModelName,
                                onClick = { onModelSelected(model) }
                            )
                        }
                    }
                }
            }
        }
    }
}
