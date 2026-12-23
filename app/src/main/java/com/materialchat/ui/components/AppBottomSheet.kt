package com.materialchat.ui.components

import androidx.compose.material3.SheetValue
import com.materialchat.ui.glass.glassWindowColor
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.ExpressiveShapes

/** Fills the drag handle's 48dp touch target with a circle, like an icon button. */
private val HandleRipple = ripple(bounded = false, radius = 24.dp)

/**
 * The modal bottom sheet every screen uses: top-only squircle, low container tier.
 *
 * Material makes the drag handle tappable without giving it a shape, so touching or focusing it
 * drew a hard-edged grey box. Only the handle gets [HandleRipple]; the content keeps its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    content: @Composable ColumnScope.() -> Unit
) {
    val contentIndication = LocalIndication.current
    CompositionLocalProvider(LocalIndication provides HandleRipple) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            shape = ExpressiveShapes.BottomSheet,
            containerColor = glassWindowColor(
                MaterialTheme.colorScheme.surfaceContainerLow,
                open = sheetState.targetValue != SheetValue.Hidden
            ),
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            CompositionLocalProvider(LocalIndication provides contentIndication) { content() }
        }
    }
}
