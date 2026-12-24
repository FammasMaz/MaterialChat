package com.materialchat.ui.components

import android.os.Build
import android.view.View
import android.view.inputmethod.InputMethodManager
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.ExpressiveShapes

/** Fills the drag handle's 48dp touch target with a circle, like an icon button. */
private val HandleRipple = ripple(bounded = false, radius = 24.dp)

/** How long the keyboard takes to slide out before Android 11. */
private const val KEYBOARD_LEAVES_MS = 200L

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
    if (!isKeyboardOutOfTheWay()) return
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

/**
 * Closes the keyboard and says when it is gone. Before Android 11 a sheet that came up over the
 * keyboard went on leaving room for it afterwards, and so filled only half of the screen.
 */
@Composable
private fun isKeyboardOutOfTheWay(): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return true
    val view = LocalView.current
    var isOut by remember { mutableStateOf(!view.hideKeyboard()) }
    DisposableEffect(view) {
        val done = Runnable { isOut = true }
        if (!isOut) view.postDelayed(done, KEYBOARD_LEAVES_MS)
        onDispose { view.removeCallbacks(done) }
    }
    return isOut
}

/** False when there was no keyboard to hide. */
private fun View.hideKeyboard(): Boolean =
    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0) == true
