package com.materialchat.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** Material's compact height class: a phone held sideways, or a small split-screen window. */
@Composable
internal fun isShortScreen(): Boolean = LocalConfiguration.current.screenHeightDp < 480
