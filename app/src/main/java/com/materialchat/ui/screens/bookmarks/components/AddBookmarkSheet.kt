package com.materialchat.ui.screens.bookmarks.components

import androidx.compose.animation.animateColorAsState
import com.materialchat.ui.components.AppBottomSheet
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.components.SheetGutter
import com.materialchat.ui.components.SheetHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveButtonStyle
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.materialchat.domain.model.Bookmark
import com.materialchat.domain.model.BookmarkCategory
import com.materialchat.ui.components.ExpressiveFilterChip

/**
 * Modal bottom sheet for adding a new bookmark.
 *
 * Allows the user to select a category, add tags, write a note,
 * and save the bookmark. Follows Material 3 Expressive design
 * with spring-physics chip selection animations.
 *
 * @param isVisible Whether the bottom sheet is visible
 * @param saved The bookmark to change, or null for a new one
 * @param onDismiss Callback when the sheet is dismissed
 * @param onSave Callback when the bookmark is saved with category, tags, and note
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddBookmarkSheet(
    isVisible: Boolean,
    saved: Bookmark? = null,
    onDismiss: () -> Unit,
    onSave: (category: BookmarkCategory, tags: List<String>, note: String?) -> Unit
) {
    if (!isVisible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Saveable: turning the phone cleared a half-written note.
    var selectedCategory by rememberSaveable { mutableStateOf(saved?.category ?: BookmarkCategory.GENERAL) }
    var tags by rememberSaveable { mutableStateOf(saved?.tags.orEmpty()) }
    var tagInput by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf(saved?.note.orEmpty()) }

    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SheetGutter)
                .padding(bottom = 32.dp)
        ) {
            // Shared sheet header: headlineSmall title + close, like every other sheet.
            SheetHeader(
                title = if (saved == null) "Add bookmark" else "Edit bookmark",
                onClose = onDismiss
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Category selector
            Text(
                text = "Category",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BookmarkCategory.entries.forEach { category ->
                    val isSelected = selectedCategory == category

                    val containerColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        animationSpec = ExpressiveMotion.Effects.color(),
                        label = "add_category_chip_color"
                    )

                    ExpressiveFilterChip(
                        selected = isSelected,
                        onClick = { selectedCategory = category },
                        label = {
                            Text(
                                text = category.displayName,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = getCategoryIcon(category),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = containerColor,
                            selectedContainerColor = containerColor
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Tags input
            Text(
                text = "Tags",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Display existing tags
            if (tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tags.forEach { tag ->
                        ExpressiveFilterChip(
                            selected = true,
                            onClick = { tags = tags.filter { it != tag } },
                            label = {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove tag",
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Tag input field
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it },
                    placeholder = { Text("Add a tag") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val trimmed = tagInput.trim()
                            if (trimmed.isNotEmpty() && !tags.contains(trimmed)) {
                                tags = tags + trimmed
                                tagInput = ""
                            }
                        }
                    ),
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        val trimmed = tagInput.trim()
                        if (trimmed.isNotEmpty() && !tags.contains(trimmed)) {
                            tags = tags + trimmed
                            tagInput = ""
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add tag",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Note input
            Text(
                text = "Note (optional)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("Why is this worth remembering?") },
                minLines = 2,
                maxLines = 4,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Save button
            ExpressiveButton(
                onClick = {
                    onSave(
                        selectedCategory,
                        tags,
                        note.ifBlank { null }
                    )
                },
                text = "Save bookmark",
                style = ExpressiveButtonStyle.Filled,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
