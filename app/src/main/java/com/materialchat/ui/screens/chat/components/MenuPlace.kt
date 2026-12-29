package com.materialchat.ui.screens.chat.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.flow.collectLatest

/** Frames without a move after which a button counts as standing still. */
private const val REST_FRAMES = 20

/**
 * Keeps the window of a menu above its button.
 *
 * The keyboard closes when a menu opens, and the button moves down with it. The window has to follow, and
 * one lost step leaves it halfway. So this looks where the button is until that stands still, and then
 * places the window once more.
 */
internal class MenuPlace(private val endAligned: Boolean) : PopupPositionProvider {
    internal var offset by mutableStateOf(IntOffset.Zero)
    private var button: LayoutCoordinates? = null
    private var moves by mutableIntStateOf(0)

    /** Where the button is. Set to the same place again, it still places the window again. */
    private var bounds by mutableStateOf<IntRect?>(null, neverEqualPolicy())

    private fun look(): IntRect? = button?.takeIf { it.isAttached }?.let { IntRect(it.positionOnScreen().round(), it.size) }

    internal fun onButtonPlaced(coordinates: LayoutCoordinates) {
        button = coordinates
        val now = look()
        if (now != bounds) bounds = now
        moves++
    }

    /** Runs while the menu is open. */
    internal suspend fun follow() = snapshotFlow { moves }.collectLatest {
        var still = 0
        while (still < REST_FRAMES) {
            withFrameNanos {}
            val now = look()
            if (now == bounds) still++ else {
                still = 0
                bounds = now
            }
        }
        bounds = look()
    }

    // The window is placed again whenever something that is read here changes.
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val anchor = bounds ?: anchorBounds
        val leftToRight = layoutDirection == LayoutDirection.Ltr
        return IntOffset(
            x = if (endAligned == leftToRight) anchor.right - popupContentSize.width else anchor.left,
            y = anchor.bottom - popupContentSize.height
        ) + IntOffset(if (leftToRight) offset.x else -offset.x, offset.y)
    }
}

/** @param offset Moves the window from the corner of the button it is aligned to */
@Composable
internal fun rememberMenuPlace(offset: IntOffset, endAligned: Boolean, open: Boolean): MenuPlace {
    val place = remember(endAligned) { MenuPlace(endAligned) }
    place.offset = offset
    if (open) LaunchedEffect(place) { place.follow() }
    return place
}

/** Marks the button whose menu is placed by [place]. */
internal fun Modifier.menuButton(place: MenuPlace): Modifier = onGloballyPositioned(place::onButtonPlaced)
