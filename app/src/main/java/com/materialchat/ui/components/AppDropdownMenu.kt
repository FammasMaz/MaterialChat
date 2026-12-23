package com.materialchat.ui.components

import com.materialchat.ui.glass.glassPageBehind
import com.materialchat.ui.glass.glassMenu
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MenuDefaults
import com.materialchat.ui.theme.LocalGlassControls
import com.materialchat.ui.glass.GLASS_MENU_TINT
import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.GlassSupported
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
    val scheme = MaterialTheme.colorScheme
    val glass = LocalGlassControls.current && GlassSupported
    // A menu is a window of its own; its glass bends the page under it, when there is one.
    val page = glassPageBehind()
    val tint = rememberGlassTint(scheme.surfaceContainerHigh, scheme.onSurfaceVariant, GLASS_TEXT_CONTRAST)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = if (glass && page != null) modifier.glassMenu(page, 24.dp, tint) else modifier,
        shape = CustomShapes.Dropdown,
        containerColor = if (glass && page != null) Color.Transparent else if (glass) tint.copy(alpha = tint.alpha.coerceAtLeast(GLASS_MENU_TINT)) else scheme.surfaceContainerHigh,
        // A shadow would show through the glass as a dark patch.
        shadowElevation = if (glass) 0.dp else MenuDefaults.ShadowElevation,
        border = if (glass && page == null) BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.16f)) else null,
        content = content
    )
}
