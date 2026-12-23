package com.materialchat.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.materialchat.ui.theme.CustomShapes

/**
 * The app's one menu. Material's default menu colour is the colour of our top bars, so in the dark
 * theme, where the shadow does not show either, a menu below a top bar had no visible edge.
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = CustomShapes.Dropdown,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        content = content
    )
}
