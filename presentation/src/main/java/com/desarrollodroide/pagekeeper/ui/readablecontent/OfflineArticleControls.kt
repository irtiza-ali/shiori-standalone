package com.desarrollodroide.pagekeeper.ui.readablecontent

import com.desarrollodroide.pagekeeper.ui.components.DialogTone
import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.DialogConfirmButton
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog
import com.desarrollodroide.pagekeeper.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CancellationException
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

    fun runOfflineAction(message: Int, action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("OfflineArticleDialog", "Offline copy operation failed", e)
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    ShioriAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.offline_article),
        text = {
            article?.let {
                OfflineArticleControls(
                    article = it,
                    onDownload = { runOfflineAction(R.string.offline_queue_failed) { articles.download(bookmark.id) } },
                    onRemove = { runOfflineAction(R.string.offline_remove_failed) { articles.remove(bookmark.id) } },
                    modifier = Modifier,
                )
            }
        },
        confirmButton = { DialogConfirmButton(stringResource(R.string.action_done), onDismiss) },
        dismissButton = {
            DialogDismissButton(stringResource(R.string.offline_open_original)) { context.openUrlInBrowser(bookmark.url) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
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
    val context = LocalContext.current
    val failureMessage = article.failure?.let { context.websiteFailureMessage(it, offlineArticle = true) }
    Column(modifier = modifier) {
        Text(
            text = when {
                queued -> stringResource(R.string.offline_download_queued)
                downloading -> stringResource(R.string.offline_download_running)
                failed && saved -> stringResource(R.string.offline_refresh_failed)
                failed -> failureMessage ?: stringResource(R.string.offline_download_failed)
                saved -> stringResource(R.string.offline_available)
                !article.canDownload -> stringResource(R.string.offline_download_unsupported)
                else -> stringResource(R.string.offline_download_prompt)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (failed && saved && failureMessage != null) {
            Text(failureMessage, style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (article.canDownload && !queued && !downloading) Button(onClick = onDownload) {
                Text(stringResource(when {
                    failed -> R.string.offline_download_retry
                    saved -> R.string.offline_refresh_action
                    else -> R.string.offline_download_action
                }))
            }
            if (saved && onRemove != null) {
                DialogDismissButton(stringResource(R.string.offline_remove_action)) { confirming = true }
            }
        }
    }
    if (confirming && onRemove != null) ShioriAlertDialog(
        onDismissRequest = { confirming = false },
        title = stringResource(R.string.offline_remove_title),
        tone = DialogTone.Danger,
        text = { Text(stringResource(R.string.offline_remove_detail)) },
        confirmButton = {
            DialogConfirmButton(
                text = stringResource(R.string.action_remove),
                destructive = true,
                onClick = {
                    confirming = false
                    onRemove()
                },
            )
        },
        dismissButton = { DialogDismissButton(stringResource(R.string.action_cancel)) { confirming = false } },
    )
}
