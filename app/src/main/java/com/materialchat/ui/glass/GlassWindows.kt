package com.materialchat.ui.glass

import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.MaterialTheme
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.materialchat.ui.theme.LocalGlassControls

/**
 * How many glass sheets and dialogs are open. They are windows of their own and cannot blur what is
 * under them, and Android's own blur for that switches off with battery saver, so the app blurs
 * itself while one is open ([blurredBehindWindows]).
 */
@Stable
class GlassWindows {
    internal var open by mutableIntStateOf(0)
}

/** Null where nothing blurs behind a window: sheets and dialogs there stay solid. */
val LocalGlassWindows = staticCompositionLocalOf<GlassWindows?> { null }

/** Blurs this content while a glass sheet or dialog is open over it. */
@Composable
fun Modifier.blurredBehindWindows(windows: GlassWindows): Modifier {
    if (!LocalGlassControls.current || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val blur = animateDpAsState(
        targetValue = if (windows.open > 0) 14.dp else 0.dp,
        // Done before the sheet is up: its words cannot be read over sharp ones.
        animationSpec = spring(dampingRatio = 1f, stiffness = 1600f),
        label = "blurBehindWindows"
    )
    return this then Modifier.graphicsLayer {
        val radius = blur.value.toPx()
        renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Clamp) else null
    }
}

/**
 * The colour of a sheet or a dialog: thin enough for the blurred page to show through it, with glass on.
 * Call it where the window is; the page blurs while it is [open].
 */
@Composable
internal fun glassWindowColor(color: Color, open: Boolean = true): Color {
    val windows = LocalGlassWindows.current
    if (windows == null || !LocalGlassControls.current || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return color
    DisposableEffect(windows, open) {
        if (open) windows.open++
        onDispose { if (open) windows.open-- }
    }
    return glassWindowTint(color, MaterialTheme.colorScheme.surface)
}

/**
 * The see-through colour that, over the darkened [page], looks like the solid [color]: the text on
 * it is as readable as before. Body text keeps 4.5:1 over a black or a white picture too.
 */
internal fun glassWindowTint(color: Color, page: Color): Color {
    fun channel(wanted: Float, behind: Float) =
        ((wanted - (1f - GLASS_WINDOW_TINT) * (1f - GLASS_WINDOW_DIM) * behind) / GLASS_WINDOW_TINT).coerceIn(0f, 1f)
    return Color(
        red = channel(color.red, page.red),
        green = channel(color.green, page.green),
        blue = channel(color.blue, page.blue),
        alpha = GLASS_WINDOW_TINT
    )
}

/** A dialog darkens the page almost twice as much as a sheet does; behind glass that is too dark to see. */
@Composable
internal fun GlassDialogDim() {
    if (LocalGlassWindows.current == null || !LocalGlassControls.current || !GlassSupported) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    LaunchedEffect(window) { window?.setDimAmount(GLASS_WINDOW_DIM) }
}

internal const val GLASS_WINDOW_TINT = 0.76f

/** How much a sheet darkens the page, in Material. */
internal const val GLASS_WINDOW_DIM = 0.32f
