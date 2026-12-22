package com.materialchat.ui.whatsnew

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.SheetGutter
import com.materialchat.ui.components.SheetHeader
import com.materialchat.ui.screens.conversations.components.SegmentedRowShapes
import com.materialchat.ui.theme.ExpressiveShapes
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * What changed in the app, in simple words. Opens once on the home page after an update, and any
 * time from Settings > About.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(releases: List<WhatsNewRelease>, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = ExpressiveShapes.BottomSheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        WhatsNewContent(
            releases = releases,
            onDone = {
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            }
        )
    }
}

@Composable
internal fun WhatsNewContent(
    releases: List<WhatsNewRelease>,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = SheetGutter)) {
        SheetHeader(title = "What\u2019s new", onClose = null)
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            items(releases, key = { it.version }) { release -> ReleaseNotes(release) }
        }
        ExpressiveButton(
            onClick = onDone,
            text = "Got it",
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp)
        )
    }
}

@Composable
private fun ReleaseNotes(release: WhatsNewRelease) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = remember(release) {
                listOfNotNull("Version ${release.version}", readableDate(release.date)).joinToString(" \u00B7 ")
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        release.sections.forEach { section -> NotesSection(section) }
    }
}

@Composable
private fun NotesSection(section: WhatsNewSection) {
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedRowShapes.Gap)) {
        Row(
            modifier = Modifier.padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = sectionIcon(section.title),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
        }
        section.items.forEachIndexed { index, item ->
            val corners = SegmentedRowShapes.corners(index, section.items.size)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(
                    topStart = corners.topStart,
                    topEnd = corners.topEnd,
                    bottomEnd = corners.bottomEnd,
                    bottomStart = corners.bottomStart
                ),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    text = item,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
    }
}

private fun sectionIcon(title: String): ImageVector = when (title) {
    "Fixed" -> Icons.Outlined.Build
    "Improved" -> Icons.Outlined.Speed
    else -> Icons.Outlined.AutoAwesome
}

/** "2026-12-22" as "22 December 2026", or null when the date is missing. */
private fun readableDate(date: String): String? = runCatching {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }.parse(date)
    SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH).format(parsed!!)
}.getOrNull()
