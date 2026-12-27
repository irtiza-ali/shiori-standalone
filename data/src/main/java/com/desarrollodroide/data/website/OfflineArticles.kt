package com.desarrollodroide.data.website

import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException
import java.util.UUID

enum class ArticleDownloadState { NONE, QUEUED, DOWNLOADING, FAILED }

data class OfflineArticleState(
    val html: String?,
    val download: ArticleDownloadState,
    val canDownload: Boolean,
)

class OfflineArticles(private val database: BookmarksDatabase, private val work: WorkManager) {
    private val bookmarks = database.bookmarksDao()
    private val articles = database.bookmarkHtmlDao()
    private val requests = Mutex()

    val storedBytes = articles.observeArticleBytes()

    fun observe(id: Int) = combine(
        bookmarks.observeBookmark(id),
        articles.observeBookmarkHtml(id),
        work.getWorkInfosForUniqueWorkFlow(workName(id)),
    ) { bookmark, saved, jobs ->
        val job = bookmark?.articleRequestKey?.let { key -> jobs.firstOrNull { key in it.tags } }
        OfflineArticleState(
            html = saved?.takeIf { it.url == bookmark?.url }?.readableContentHtml,
            download = when (job?.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ArticleDownloadState.QUEUED
                WorkInfo.State.RUNNING -> ArticleDownloadState.DOWNLOADING
                WorkInfo.State.FAILED -> ArticleDownloadState.FAILED
                else -> ArticleDownloadState.NONE
            },
            canDownload = bookmark?.url?.toHttpUrlOrNull()?.let(::isWebsiteUrl) == true,
        )
    }

    suspend fun download(id: Int) = enqueueDownload(id, newBookmarkUrl = null)

    suspend fun downloadWhenSaved(id: Int, url: String) = enqueueDownload(id, newBookmarkUrl = url)

    private suspend fun enqueueDownload(id: Int, newBookmarkUrl: String?) = requests.withLock {
        val key = UUID.randomUUID().toString()
        val ready = database.withTransaction {
            val bookmark = bookmarks.getBookmarkById(id) ?: return@withTransaction false
            val url = bookmark.url
            if (newBookmarkUrl != null &&
                (url != newBookmarkUrl || bookmark.hasContent || bookmark.articleRequestKey != null)
            ) return@withTransaction false
            if (url.toHttpUrlOrNull()?.let(::isWebsiteUrl) != true) return@withTransaction false
            bookmarks.setArticleRequest(id, url, key) == 1
        }
        if (ready) {
            val request = OneTimeWorkRequestBuilder<OfflineArticleWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf(ARTICLE_ID to id, ARTICLE_KEY to key))
                .addTag(OFFLINE_ARTICLE_TAG)
                .addTag(key)
                .build()
            work.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request).await()
        }
    }

    suspend fun remove(id: Int) = requests.withLock {
        database.withTransaction {
            bookmarks.clearArticle(id)
            articles.deleteBookmarkHtml(id)
        }
        work.cancelUniqueWork(workName(id))
        Unit
    }

    suspend fun removeAll() = requests.withLock {
        database.withTransaction {
            bookmarks.clearArticles()
            articles.deleteAll()
        }
        work.cancelAllWorkByTag(OFFLINE_ARTICLE_TAG)
        Unit
    }
}

class OfflineArticleWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params), KoinComponent {
    private val database: BookmarksDatabase by inject()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getInt(ARTICLE_ID, 0)
        val key = inputData.getString(ARTICLE_KEY) ?: return@withContext Result.failure()
        val bookmarks = database.bookmarksDao()
        val row = bookmarks.getBookmarkById(id)?.takeIf { it.articleRequestKey == key }
            ?: return@withContext Result.success()
        val url = row.url.toHttpUrlOrNull()?.takeIf(::isWebsiteUrl) ?: return@withContext Result.failure()
        try {
            val client = WebsiteMetadataClient()
            val html = ArticleExtractor.extract(client.document(url)) { candidate ->
                ensureActive()
                client.articleImage(candidate)
            }
            ensureActive()
            storeArticle(database, id, key, row.url, html)
            Result.success()
        } catch (_: WebsiteUnavailable) {
            Result.failure()
        } catch (_: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

internal suspend fun storeArticle(database: BookmarksDatabase, id: Int, key: String, url: String, html: String) =
    database.withTransaction {
        if (database.bookmarksDao().markArticleSaved(id, key) == 1) {
            database.bookmarkHtmlDao().insertOrUpdate(BookmarkHtmlEntity(id, url, html))
        }
    }

private fun workName(id: Int) = "offline-article-$id"
private const val OFFLINE_ARTICLE_TAG = "offline-article"
private const val ARTICLE_ID = "article_bookmark_id"
private const val ARTICLE_KEY = "article_request_key"
