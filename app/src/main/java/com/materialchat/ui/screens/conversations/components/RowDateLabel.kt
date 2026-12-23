package com.materialchat.ui.screens.conversations.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialchat.domain.usecase.ChatLabelLine
import com.materialchat.ui.theme.ExpressiveShapes

/** The title of a chat row, bold and with a dot while it holds an answer the user has not seen. */
@Composable
internal fun RowTitle(
    title: String,
    hasUnread: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = style,
            fontWeight = if (hasUnread) FontWeight.Bold else null,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (hasUnread) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .semantics { contentDescription = "New answer" }
            )
        }
    }
}

/**
 * The first line of a chat row: its title, then [trailing] (pin, date) at the end edge.
 *
 * The title gives way first. When that would leave it less than half the line (large text, long
 * dates in the archive), [trailing] moves under it, so the date never runs off the row.
 */
@Composable
internal fun RowTitleLine(
    title: String,
    hasUnread: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    trailing: @Composable RowScope.() -> Unit
) {
    Layout(
        modifier = modifier,
        content = {
            RowTitle(title = title, hasUnread = hasUnread, style = style)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing
            )
        }
    ) { (titleRow, end), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val tail = end.measure(loose)
        val beside = constraints.maxWidth - tail.width - 12.dp.roundToPx()
        val oneLine = beside >= constraints.maxWidth / 2
        val name = titleRow.measure(loose.copy(maxWidth = if (oneLine) beside else constraints.maxWidth))
        val height = if (oneLine) maxOf(name.height, tail.height) else name.height + tail.height
        layout(constraints.maxWidth, height) {
            if (oneLine) {
                name.placeRelative(0, (height - name.height) / 2)
                tail.placeRelative(constraints.maxWidth - tail.width, (height - tail.height) / 2)
            } else {
                name.placeRelative(0, 0)
                tail.placeRelative(0, name.height)
            }
        }
    }
}

/** What the chat is about, on one line under its title, then how many branches it has. */
@Composable
internal fun RowSummary(text: String?, branchCount: Int = 0) {
    if (text == null && branchCount == 0) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (text != null) {
            Text(
                text = ChatLabelLine.shownSummary(text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (branchCount > 0) {
            Text(
                text = "$branchCount ${if (branchCount == 1) "branch" else "branches"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                modifier = Modifier
                    .clip(ExpressiveShapes.Chip)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/** Marks a pinned chat, right before the date. */
@Composable
internal fun RowPinnedIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Filled.PushPin,
        contentDescription = "Pinned",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(14.dp)
    )
}

/**
 * The trailing date on a conversation row.
 *
 * Measured at its intrinsic width and never wrapped: [RowTitleLine] shortens the title, or gives
 * this label its own line, so it is laid out on exactly one line with no ellipsis. The label itself
 * is kept short by [com.materialchat.ui.screens.conversations.RelativeDateLabel].
 */
@Composable
internal fun RowDateLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
        modifier = modifier
    )
}
