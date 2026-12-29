package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.desarrollodroide.pagekeeper.ui.components.ConfirmDialog
import com.desarrollodroide.pagekeeper.ui.components.DialogTone

@Composable
internal fun FeedErrorDialog(error: String?, onAccept: () -> Unit) {
    if (error == null) return
    ConfirmDialog(
        icon = Icons.Default.Error,
        tone = DialogTone.Danger,
        title = "Error",
        content = error,
        openDialog = remember(error) { mutableStateOf(true) },
        onConfirm = onAccept,
        onDismissRequest = onAccept,
    )
}
