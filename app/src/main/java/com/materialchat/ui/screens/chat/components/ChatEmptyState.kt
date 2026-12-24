package com.materialchat.ui.screens.chat.components

import com.materialchat.ui.theme.ExpressiveSpacing
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.Animatable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.materialchat.ui.components.ExpressiveEmptyState
import com.materialchat.ui.screens.conversations.EmptyStateAccent
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.particles.rememberParticleMotionGate

/** The two lines the empty chat shows before the first message. */
data class ChatEmptyStateCopy(
    val title: String,
    val supporting: String
)

/** Pure copy rule for the empty state: the current model is named when known. */
fun chatEmptyStateCopy(modelName: String): ChatEmptyStateCopy {
    val trimmedModel = modelName.trim()
    return ChatEmptyStateCopy(
        title = "Ask anything",
        supporting = if (trimmedModel.isNotEmpty()) {
            "$trimmedModel is ready. Replies stream in word by word."
        } else {
            "Replies stream in word by word."
        }
    )
}

/**
 * Empty-thread hero: the shared [ExpressiveEmptyState] card (W5 theme: `ExpressiveShapes.Card`
 * over `surfaceContainer`, primary-container glyph tile, `headlineSmall` Bold headline, one
 * `bodyMedium` supporting line, 24dp padding, 360dp cap) so an empty chat reads like every
 * other empty screen.
 *
 * Motion is a single one-shot entrance spring ([ExpressiveMotion.Spatial.container]) that
 * scales the card in from 0.92; the page around it already fades in, so a second fade here only
 * left the chat blank for a moment. Nothing animates continuously. When the
 * decoration motion gate denies motion (power saver, animator scale 0, stopped host) the
 * card snaps straight to its resting state.
 */
@Composable
fun ChatEmptyState(
    copy: ChatEmptyStateCopy,
    modifier: Modifier = Modifier
) {
    val gate = rememberParticleMotionGate()
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(copy.title, gate.motionAllowed) {
        if (gate.motionAllowed) {
            entrance.snapTo(0f)
            entrance.animateTo(1f, animationSpec = ExpressiveMotion.Spatial.container())
        } else {
            entrance.snapTo(1f)
        }
    }

    val arrive = Modifier.graphicsLayer {
        val p = entrance.value
        scaleX = 0.92f + 0.08f * p
        scaleY = 0.92f + 0.08f * p
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (maxHeight >= CardRoom) {
            ExpressiveEmptyState(
                icon = Icons.Filled.AutoAwesome,
                title = copy.title,
                message = copy.supporting,
                accent = EmptyStateAccent.Primary,
                modifier = arrive
            )
        } else {
            // The keyboard is open on a small phone: the card would be squeezed until its words are gone.
            Column(
                modifier = arrive.padding(horizontal = ExpressiveSpacing.Gutter),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = copy.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = copy.supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** The card with a message of two lines, and the space around it. */
private val CardRoom = 264.dp
