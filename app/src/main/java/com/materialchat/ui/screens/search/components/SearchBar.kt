package com.materialchat.ui.screens.search.components

import com.materialchat.ui.glass.GLASS_TEXT_CONTRAST
import com.materialchat.ui.glass.rememberGlassTint
import com.materialchat.ui.glass.sizedFor
import com.materialchat.ui.glass.GlassAppearance
import com.materialchat.ui.glass.glassShrink
import com.materialchat.ui.glass.glassScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion

/**
 * Search bar component for the conversations screen.
 *
 * Features:
 * - Material 3 styled text field
 * - Auto-focus when shown
 * - Clear button when text is present
 * - Back button to close search
 *
 * @param query The current search query
 * @param onQueryChange Callback when query changes
 * @param onClear Callback to clear the search
 * @param onClose Callback to close the search bar
 * @param modifier Modifier for the search bar
 */
@Composable
fun ChatSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    glassShown: () -> Float = { 1f }
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val glass = glassScope()
    val glassTint = rememberGlassTint(container, MaterialTheme.colorScheme.onSurfaceVariant, GLASS_TEXT_CONTRAST)
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val haptics = rememberHapticFeedback()

    // Auto-focus when the search bar appears
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .then(
                if (glass == null) Modifier else with(glass) {
                    Modifier
                        .glassShrink(scale = glassShown)
                        .glass(cornerRadius = 28.dp, tint = glassTint, appearance = GlassAppearance().sizedFor(56.dp))
                }
            )
            .focusRequester(focusRequester),
        placeholder = {
            Text(
                text = "Search chats…",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingIcon = {
            IconButton(onClick = {
                keyboardController?.hide()
                onClose()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Close search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingIcon = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn(animationSpec = ExpressiveMotion.Disclosure.FadeIn),
                exit = fadeOut(animationSpec = ExpressiveMotion.Disclosure.FadeOut)
            ) {
                IconButton(onClick = { haptics.perform(HapticPattern.CLICK); onClear() }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Search
        ),
        keyboardActions = KeyboardActions(
            onSearch = {
                keyboardController?.hide()
            }
        ),
        shape = CustomShapes.SearchBar,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = if (glass == null) container else Color.Transparent,
            unfocusedContainerColor = if (glass == null) container else Color.Transparent,
            // An M3 search bar is a filled container; only a text field has an outline.
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary
        ),
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface
        )
    )
}
