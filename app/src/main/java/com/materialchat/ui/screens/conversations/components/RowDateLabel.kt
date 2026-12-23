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

/** What the chat is about, on one line under its title. */
@Composable
internal fun RowSummary(text: String) {
    Text(
        text = ChatLabelLine.shownSummary(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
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
 * The details line of a conversation row: provider, model, then [trailing] at the end edge.
 *
 * The model name gives way first. When not even that leaves enough room (large text), [trailing]
 * moves to a line of its own, so the date never runs off the row or under the expand button.
 */
@Composable
internal fun RowMetaLine(
    providerName: String,
    modelName: String,
    trailing: @Composable RowScope.() -> Unit
) {
    Layout(
        content = {
            Text(
                text = providerName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(ExpressiveShapes.Chip)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
            Text(
                text = modelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing
            )
        }
    ) { (provider, model, end), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = 8.dp.roundToPx()
        val chip = provider.measure(loose)
        val tail = end.measure(loose)
        val beside = constraints.maxWidth - chip.width - tail.width - gap * 2
        val oneLine = beside >= 16.dp.roundToPx()
        val nameWidth = if (oneLine) beside else constraints.maxWidth - chip.width - gap
        val name = model.measure(loose.copy(maxWidth = nameWidth.coerceAtLeast(0)))
        val line = maxOf(chip.height, name.height, if (oneLine) tail.height else 0)
        val height = if (oneLine) line else line + 4.dp.roundToPx() + tail.height
        layout(constraints.maxWidth, height) {
            chip.placeRelative(0, (line - chip.height) / 2)
            name.placeRelative(chip.width + gap, (line - name.height) / 2)
            tail.placeRelative(
                constraints.maxWidth - tail.width,
                if (oneLine) (line - tail.height) / 2 else height - tail.height
            )
        }
    }
}

/**
 * The trailing date on a conversation row.
 *
 * Measured at its intrinsic width and never wrapped: [RowMetaLine] shortens the model name, or
 * gives this label its own line, so it is laid out on exactly one line with no ellipsis. The label itself is kept short by [com.materialchat.ui.screens.conversations.RelativeDateLabel].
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
