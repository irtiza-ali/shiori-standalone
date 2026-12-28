package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.data.website.ArticleDownloadState
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.OfflineArticleState
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun OfflineArticleDialog(
    bookmark: Bookmark,
    onDismiss: () -> Unit,
    articles: OfflineArticles = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val article by remember(articles, bookmark.id) { articles.observe(bookmark.id) }
        .collectAsStateWithLifecycle(initialValue = null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offline article") },
        text = {
            article?.let {
                OfflineArticleControls(
                    article = it,
                    onDownload = { scope.launch { articles.download(bookmark.id) } },
                    onRemove = { scope.launch { articles.remove(bookmark.id) } },
                    modifier = Modifier,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            TextButton(onClick = { context.openUrlInBrowser(bookmark.url) }) { Text("Open original") }
        },
    )
}

@Composable
internal fun OfflineArticleControls(
    article: OfflineArticleState,
    onDownload: () -> Unit,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val queued = article.download == ArticleDownloadState.QUEUED
    val downloading = article.download == ArticleDownloadState.DOWNLOADING
    val failed = article.download == ArticleDownloadState.FAILED
    val saved = article.html != null
    Column(modifier = modifier) {
        Text(
            text = when {
                queued -> "Waiting for internet to download this article."
                downloading -> "Downloading article…"
                failed && saved -> "Could not refresh the article. The saved copy is still available."
                failed -> "Could not download a readable article. You can try again or open the original."
                saved -> "Available offline"
                !article.canDownload -> "Offline downloads are available for public HTTPS pages."
                else -> "Download a copy to read this article offline."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Row {
            if (article.canDownload && !queued && !downloading) Button(onClick = onDownload) {
                Text(if (failed) "Retry download" else if (saved) "Refresh copy" else "Download article")
            }
            if (saved && onRemove != null) TextButton(onClick = { confirming = true }) { Text("Remove copy") }
        }
    }
    if (confirming && onRemove != null) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Remove the offline copy?") },
        text = { Text("The bookmark will stay in your library.") },
        confirmButton = {
            TextButton(onClick = { confirming = false; onRemove() }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
    )
}
