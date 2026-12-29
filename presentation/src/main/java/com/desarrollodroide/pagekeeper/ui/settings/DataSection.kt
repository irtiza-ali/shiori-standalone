package com.desarrollodroide.pagekeeper.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.pagekeeper.R
import com.desarrollodroide.pagekeeper.extensions.bytesToDisplaySize
import com.desarrollodroide.pagekeeper.ui.components.DialogConfirmButton
import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.DialogTone
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog
import kotlinx.coroutines.flow.StateFlow

@Composable
fun DataSection(
    cacheSize: StateFlow<String>,
    thumbnailBytes: Long?,
    offlineArticleBytes: Long?,
    onClearCache: () -> Unit,
    onClearArticles: () -> Unit,
    onLibraryMaintenance: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentCacheSize by cacheSize.collectAsStateWithLifecycle()
    var confirmingCache by rememberSaveable { mutableStateOf(false) }
    var confirmingArticles by rememberSaveable { mutableStateOf(false) }
    var confirmRefresh by rememberSaveable { mutableStateOf(false) }
    SettingsGroup(title = "Data", modifier = modifier, accent = SettingsAccents.data) {
        ClickableOption(
            title = "Download missing data",
            icon = Icons.Outlined.CloudDownload,
            subtitle = "Offline articles, thumbnails, and titles",
            trailingIcon = null,
            onClick = { onLibraryMaintenance(false) },
        )
        ClickableOption(
            title = "Refresh all bookmark data",
            icon = Icons.Default.Refresh,
            subtitle = "Refresh offline articles and website details",
            trailingIcon = null,
            onClick = { confirmRefresh = true },
        )
        ClickableOption(
            title = stringResource(R.string.offline_clear_option),
            icon = Icons.Default.Delete,
            subtitle = offlineArticleBytes?.bytesToDisplaySize().orEmpty(),
            trailingIcon = null,
            onClick = { confirmingArticles = true },
        )
        SettingsRow(
            title = stringResource(R.string.saved_bookmark_thumbnails),
            icon = Icons.Default.Storage,
            subtitle = thumbnailBytes?.bytesToDisplaySize().orEmpty(),
        )
        ClickableOption(
            title = stringResource(R.string.image_cache_clear_title),
            icon = Icons.Default.Delete,
            subtitle = currentCacheSize,
            trailingIcon = null,
            onClick = { confirmingCache = true },
        )
    }

    if (confirmRefresh) {
        ShioriAlertDialog(
            onDismissRequest = { confirmRefresh = false },
            title = "Refresh all bookmark data?",
            text = { Text("Shiori will queue a fresh download for every supported link. Your saved articles remain available during the refresh.") },
            confirmButton = {
                DialogConfirmButton(text = "Refresh", onClick = {
                    confirmRefresh = false
                    onLibraryMaintenance(true)
                })
            },
            dismissButton = { DialogDismissButton("Cancel", onClick = { confirmRefresh = false }) },
        )
    }

    if (confirmingCache) ConfirmStorageClear(
        title = R.string.image_cache_clear_title,
        detail = R.string.image_cache_clear_detail,
        action = R.string.image_cache_clear_action,
        onDismiss = { confirmingCache = false },
        onConfirm = onClearCache,
    )
    if (confirmingArticles) ConfirmStorageClear(
        title = R.string.offline_clear_title,
        detail = R.string.offline_clear_detail,
        action = R.string.offline_clear_action,
        onDismiss = { confirmingArticles = false },
        onConfirm = onClearArticles,
    )
}

@Composable
private fun ConfirmStorageClear(
    title: Int,
    detail: Int,
    action: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ShioriAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(title),
        tone = DialogTone.Danger,
        text = { Text(stringResource(detail)) },
        confirmButton = {
            DialogConfirmButton(
                text = stringResource(action),
                destructive = true,
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            )
        },
        dismissButton = { DialogDismissButton(stringResource(R.string.action_cancel), onClick = onDismiss) },
    )
}
