package com.materialchat.ui.screens.conversations

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Bottom clearance for the home lists so the last row never sits under the floating
 * navigation toolbar and its "+" button.
 *
 * The toolbar is overlaid by MainActivity, not by the Scaffold, so the list's padding
 * values carry no bottom inset: the clearance has to be computed here from the
 * navigation-bar inset plus the toolbar's own geometry. Pure arithmetic so it is
 * unit-testable on the JVM.
 */
object HomeListInsets {

    /** MainActivity's `padding(bottom = 16.dp)` under the toolbar row. */
    val ToolbarBottomMargin: Dp = 16.dp

    /** M3 HorizontalFloatingToolbar container height (holds the 56dp FAB). */
    val ToolbarHeight: Dp = 64.dp

    /** Breathing room between the toolbar's top edge and the last row's text. */
    val RowGap: Dp = 16.dp

    /**
     * Content padding the list needs below its last row.
     *
     * @param navigationBarInset bottom system-bar inset the toolbar is already padded by
     * @param adHeight height of the ad banner above the toolbar, 0 when no ad is shown
     */
    fun bottomClearance(navigationBarInset: Dp, adHeight: Dp = 0.dp): Dp =
        navigationBarInset.coerceAtLeast(0.dp) + ToolbarBottomMargin + ToolbarHeight + RowGap +
            if (adHeight > 0.dp) adHeight + RowGap else 0.dp

    /**
     * Bottom padding for the snackbar host so a snackbar floats above the toolbar instead
     * of under it. No [RowGap]: the snackbar carries its own 12dp outer padding.
     *
     * @param navigationBarInset bottom system-bar inset the toolbar is already padded by
     * @param adHeight height of the ad banner, which starts one [RowGap] above the toolbar
     */
    fun snackbarClearance(navigationBarInset: Dp, adHeight: Dp = 0.dp): Dp =
        navigationBarInset.coerceAtLeast(0.dp) + ToolbarBottomMargin + ToolbarHeight +
            if (adHeight > 0.dp) RowGap + adHeight else 0.dp
}

/**
 * Keeps content clear of a side navigation bar and the camera cutout, both only there on a phone
 * held sideways. The Scaffolds of the top-level pages only pass their top inset on.
 */
@Composable
internal fun Modifier.sideInsetsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

/** Height of the ad banner MainActivity draws above the toolbar; 0 when there is none. */
val LocalAdBannerHeight = compositionLocalOf { 0.dp }

/**
 * [HomeListInsets.bottomClearance] fed with the live navigation-bar inset, for use as the
 * bottom content padding of the home lists and the matching fast-scroll bar inset.
 */
@Composable
internal fun listBottomClearance(): Dp =
    HomeListInsets.bottomClearance(
        navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        adHeight = LocalAdBannerHeight.current
    )

/** [HomeListInsets.snackbarClearance] fed with the live navigation-bar inset. */
@Composable
internal fun snackbarBottomClearance(): Dp =
    HomeListInsets.snackbarClearance(
        navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        adHeight = LocalAdBannerHeight.current
    )
