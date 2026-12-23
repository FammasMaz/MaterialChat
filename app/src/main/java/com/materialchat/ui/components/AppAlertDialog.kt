package com.materialchat.ui.components

import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.glass.GlassDialogDim
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.materialchat.ui.glass.glassSheen
import com.materialchat.ui.glass.glassWindowColor

/** The app's one dialog: Material's, or frosted glass over the blurred page with glass controls on. */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = ExpressiveShapes.Dialog,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor
) = AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = {
        GlassDialogDim()
        confirmButton()
    },
    modifier = modifier.glassSheen(shape),
    dismissButton = dismissButton,
    icon = icon,
    title = title,
    text = text,
    shape = shape,
    containerColor = glassWindowColor(containerColor),
    iconContentColor = iconContentColor,
    titleContentColor = titleContentColor,
    textContentColor = textContentColor
)
