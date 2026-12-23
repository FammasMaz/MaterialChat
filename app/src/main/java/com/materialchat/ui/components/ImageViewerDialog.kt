package com.materialchat.ui.components

import com.materialchat.ui.glass.glassScope
import com.materialchat.ui.glass.GlassButton
import com.materialchat.ui.glass.GlassHost
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.materialchat.ui.screens.chat.components.rememberChatSurfacePalette
import com.materialchat.util.GeneratedImageActions
import kotlinx.coroutines.launch

/**
 * Full-screen image viewer with pinch-to-zoom, pan, double-tap zoom, share and save.
 * Used for both user-attached and model-generated images.
 */
@Composable
fun ImageViewerDialog(
    uri: String,
    mimeType: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Theme roles instead of hard-coded black/white: the scrim role for the backdrop, and the
    // control colour resolved against it (inverseOnSurface where it reads, onSurface otherwise)
    // so the share/save/close glyphs pass 3:1 on every palette; ChatContrastTest asserts the pair.
    val scheme = MaterialTheme.colorScheme

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        GlassHost(
            page = scheme.scrim,
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = 0.96f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (scale <= 1.01f) onDismiss() },
                        onDoubleTap = { tap ->
                            if (scale > 1.01f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                                val center = Offset(size.width / 2f, size.height / 2f)
                                offset = (center - tap) * (scale - 1f)
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (newScale <= 1.01f) Offset.Zero else offset + pan
                        scale = newScale
                    }
                }
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(uri)
                    .crossfade(true)
                    .build(),
                contentDescription = "Image",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(if (glassScope() != null) 8.dp else 0.dp)
            ) {
                ViewerButton(Icons.Filled.Share, "Share") {
                    runCatching { GeneratedImageActions.share(context, uri, mimeType) }
                        .onFailure {
                            Toast.makeText(context, "Could not share image", Toast.LENGTH_SHORT).show()
                        }
                }
                ViewerButton(Icons.Filled.Download, "Save") {
                    scope.launch {
                        val saved = GeneratedImageActions.saveToGallery(context, uri, mimeType)
                        Toast.makeText(
                            context,
                            if (saved) "Saved to Pictures/MaterialChat" else "Could not save image",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                ViewerButton(Icons.Filled.Close, "Close", onDismiss)
            }
        }
    }
}

@Composable
private fun ViewerButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    val viewer = rememberChatSurfacePalette()
    val glass = glassScope()
    if (glass != null) {
        glass.GlassButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.scrim,
            contentColor = viewer.imageViewerChip.content
        ) { Icon(icon, contentDescription = description) }
        return
    }
    IconButton(
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = viewer.imageViewerScrim.content.copy(alpha = 0.14f),
            contentColor = viewer.imageViewerChip.content
        ),
        onClick = onClick
    ) { Icon(icon, contentDescription = description) }
}
