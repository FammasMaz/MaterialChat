package com.materialchat.ui.screens.memories

import com.materialchat.ui.components.AppAlertDialog
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.dialogActionButtonColors
import com.materialchat.ui.components.dialogDestructiveButtonColors
import com.materialchat.ui.components.dialogEntrance
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes
import java.text.DateFormat
import java.util.Date

const val ABOUT_YOU_CARD_TAG = "about_you_card"
const val ABOUT_YOU_ACTIONS_TAG = "about_you_actions"
private const val COLLAPSED_LINES = 4
private val EXPANDED_MAX_HEIGHT = 280.dp

/**
 * "About you": the profile that "Reference chat history" shares with cloud models, with
 * edit / rebuild / clear actions. Collapsed to a few lines so the memories list stays visible.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AboutYouCard(
    state: AboutYouUiState,
    onSave: (String) -> Unit,
    onRebuild: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var overflowing by remember { mutableStateOf(false) }
    val headingColor = MaterialTheme.colorScheme.primary
    val profileText = remember(state.profile, headingColor) { formatProfile(state.profile, headingColor) }
    val scheme = MaterialTheme.colorScheme
    val updated = remember(state.builtAt) {
        if (state.builtAt > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(state.builtAt)) else null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ABOUT_YOU_CARD_TAG),
        shape = ExpressiveShapes.Card,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .animateContentSize(animationSpec = ExpressiveMotion.Spatial.contentSize()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(ExpressiveSizes.Tile),
                    shape = ExpressiveShapes.Tile,
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(ExpressiveSizes.IconLarge))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("About you", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = when {
                            !state.chatHistoryEnabled -> "Not shared · Reference chat history is off"
                            updated != null -> "Updated $updated"
                            else -> "Built from your recent chats"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.isRebuilding) {
                    LoadingIndicator(modifier = Modifier.size(32.dp), color = scheme.primary)
                }
            }

            if (state.chatHistoryEnabled && state.searchableChats > 0) {
                // Visible proof the full-history search is on and how much it covers.
                Text(
                    text = if (state.searchableChats == 1) "Cloud models can search your 1 past chat"
                    else "Cloud models can search all ${state.searchableChats} of your past chats",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary
                )
            }

            if (state.profile.isBlank()) {
                Text(
                    text = if (state.chatHistoryEnabled) {
                        "Nothing yet. After a few chats MaterialChat writes a short summary of your preferences and projects here, so new chats know you"
                    } else {
                        "Turn on Reference chat history in Settings → Data to build a summary from your chats"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            } else {
                // Expanded text scrolls inside a capped height so the memories list stays reachable.
                Box(
                    modifier = if (expanded) {
                        Modifier.heightIn(max = EXPANDED_MAX_HEIGHT).verticalScroll(rememberScrollState())
                    } else {
                        Modifier
                    }
                ) {
                    Text(
                        text = profileText,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) overflowing = it.hasVisualOverflow },
                        modifier = Modifier.clickable(enabled = overflowing || expanded) { expanded = !expanded }
                    )
                }
                if (overflowing || expanded) {
                    Text(
                        text = if (expanded) "Show less" else "Show all",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        modifier = Modifier.clickable { expanded = !expanded }
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag(ABOUT_YOU_ACTIONS_TAG),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)
            ) {
                if (state.profile.isNotBlank()) {
                    TextButton(onClick = { confirmClear = true }) { Text("Clear") }
                    TextButton(onClick = { editing = true }) { Text("Edit") }
                }
                TextButton(onClick = onRebuild, enabled = !state.isRebuilding && state.chatHistoryEnabled) {
                    Text(if (state.profile.isBlank()) "Build now" else "Update")
                }
            }
        }
    }

    if (editing) {
        // Seeded once per edit session: a rebuild landing mid-edit must not wipe the typing.
        var draft by rememberSaveable { mutableStateOf(state.profile) }
        AppAlertDialog(
            onDismissRequest = { editing = false },
            modifier = Modifier.dialogEntrance(),
            title = { Text("Edit About you") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 360.dp),
                    supportingText = { Text("Lines you add without a date are kept when the summary updates") }
                )
            },
            confirmButton = {
                TextButton(onClick = { onSave(draft); editing = false }, colors = dialogActionButtonColors()) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }, colors = dialogActionButtonColors()) { Text("Cancel") }
            },
            shape = ExpressiveShapes.Dialog,
            containerColor = scheme.surfaceContainerHigh
        )
    }

    if (confirmClear) {
        AppAlertDialog(
            onDismissRequest = { confirmClear = false },
            modifier = Modifier.dialogEntrance(),
            title = { Text("Clear About you?") },
            text = { Text("The summary is deleted. It is rebuilt from your recent chats later unless Reference chat history is off.") },
            confirmButton = {
                TextButton(onClick = { onClear(); confirmClear = false }, colors = dialogDestructiveButtonColors()) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }, colors = dialogActionButtonColors()) { Text("Cancel") }
            },
            shape = ExpressiveShapes.Dialog,
            containerColor = scheme.surfaceContainerHigh
        )
    }
}

/**
 * Renders the profile's light markdown as text: "## Heading" lines become bold coloured labels
 * and "- " bullets become "•", so users never see raw markup.
 */
internal fun formatProfile(profile: String, headingColor: Color): AnnotatedString = buildAnnotatedString {
    val lines = profile.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
    lines.forEachIndexed { index, raw ->
        val line = raw.replace("**", "").trim()
        when {
            line.startsWith("#") -> {
                if (index > 0) append("\n")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = headingColor)) {
                    append(line.trimStart('#').trim())
                }
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                append("• ")
                append(line.drop(2).trim())
            }
            else -> append(line)
        }
        if (index < lines.lastIndex) append("\n")
    }
}
