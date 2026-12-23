package com.materialchat.ui.screens.chat.components

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.withTimeoutOrNull

/** Long enough for the opening animation of a section. */
private const val OPENING_MS = 600L

/**
 * Scrolls just far enough to show a section the user opened, while it grows. Under the last reply
 * it used to open below the edge of the screen, so the tap seemed to do nothing. Place it before
 * the modifier that animates the size.
 */
@Composable
internal fun Modifier.showWhenOpened(expanded: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var height by remember { mutableIntStateOf(0) }
    // A section that is already open when it scrolls into view stays where it is.
    var wasExpanded by remember { mutableStateOf(expanded) }
    LaunchedEffect(expanded) {
        val opened = expanded && !wasExpanded
        wasExpanded = expanded
        if (opened) {
            withTimeoutOrNull(OPENING_MS) {
                snapshotFlow { height }.collect { requester.bringIntoView() }
            }
        }
    }
    return bringIntoViewRequester(requester).onSizeChanged { height = it.height }
}
