package com.desarrollodroide.pagekeeper.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.pagekeeper.BuildConfig
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow

@Composable
fun DataSection(
    cacheSize: StateFlow<String>,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentCacheSize by cacheSize.collectAsStateWithLifecycle()

    SettingsGroup(title = "Data", modifier = modifier, accent = SettingsAccents.data) {
        if (BuildConfig.STANDALONE) OfflineArticleStorage()
        ClickableOption(
            title = "Clear Image Cache",
            icon = Icons.Default.Delete,
            subtitle = "Cache size: $currentCacheSize",
            // An action, not a place: no chevron.
            trailingIcon = null,
            onClick = onClearCache
        )
    }
}

@Composable
private fun OfflineArticleStorage(articles: OfflineArticles = koinInject()) {
    val bytes by articles.storedBytes.collectAsStateWithLifecycle(initialValue = 0L)
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var confirming by rememberSaveable { mutableStateOf(false) }
    ClickableOption(
        title = "Clear offline articles",
        icon = Icons.Default.Delete,
        subtitle = android.text.format.Formatter.formatShortFileSize(context, bytes),
        trailingIcon = null,
        onClick = { confirming = true },
    )
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Clear all offline articles?") },
        text = { Text("Saved copies and queued downloads will be removed. Your bookmarks will stay in the library.") },
        confirmButton = {
            TextButton(onClick = {
                confirming = false
                scope.launch { articles.removeAll() }
            }) { Text("Clear articles") }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
    )
}
