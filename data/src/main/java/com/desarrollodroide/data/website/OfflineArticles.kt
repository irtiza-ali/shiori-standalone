package com.desarrollodroide.data.website

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class ArticleDownloadState { NONE, QUEUED, DOWNLOADING, FAILED }

data class OfflineArticleState(
    val html: String?,
    val download: ArticleDownloadState,
    val canDownload: Boolean,
    val failure: WebsiteFailure? = null,
)

class OfflineArticles(private val database: BookmarksDatabase, private val work: WorkManager) {
    private val bookmarks = database.bookmarksDao()
    private val articles = database.bookmarkHtmlDao()
    private val requests = Mutex()

    val storedBytes = articles.observeArticleBytes()

    fun observe(id: Int) = combine(
        bookmarks.observeBookmark(id),
        articles.observeBookmarkHtml(id),
        work.getWorkInfosForUniqueWorkFlow(workName(id)).onStart { emit(emptyList()) },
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
            canDownload = bookmark?.url?.let(::websiteDownloadUrl) != null,
            failure = job?.outputData?.websiteFailure(),
        )
    }

    suspend fun updateReadingPosition(id: Int, url: String, progress: Float) {
        if (progress.isFinite()) {
            bookmarks.updateReadingPosition(id, url, progress.coerceIn(0f, 1f), System.currentTimeMillis())
        }
    }

    suspend fun download(id: Int) {
        enqueueDownload(id, newBookmarkUrl = null, metadataKey = null)
    }

    internal suspend fun queueDownload(
        id: Int,
        url: String,
        missingOnly: Boolean,
        metadataKey: String? = null,
    ): Boolean = enqueueDownload(id, url, metadataKey, missingOnly)

    suspend fun downloadWhenSaved(id: Int, url: String, metadataKey: String?): Boolean =
        enqueueDownload(id, newBookmarkUrl = url, metadataKey = metadataKey, missingOnly = true)

    private suspend fun enqueueDownload(
        id: Int,
        newBookmarkUrl: String?,
        metadataKey: String?,
        missingOnly: Boolean = false,
    ): Boolean =
        requests.withLock {
            val bookmark = bookmarks.getBookmarkById(id) ?: return@withLock false
            if ((newBookmarkUrl != null && bookmark.url != newBookmarkUrl) || (missingOnly && bookmark.hasContent)) {
                return@withLock false
            }
            if (websiteDownloadUrl(bookmark.url) == null) return@withLock false
            val previousKey = bookmark.articleRequestKey
            val pending = previousKey?.let { key ->
                work.getWorkInfosForUniqueWorkFlow(workName(id)).first().firstOrNull {
                    !it.state.isFinished && key in it.tags
                }
            }
            if (pending != null) {
                return@withLock metadataKey == null || metadataTag(metadataKey) in pending.tags
            }

            val key = UUID.randomUUID().toString()
            val request = OneTimeWorkRequestBuilder<OfflineArticleWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf(
                    ARTICLE_ID to id, ARTICLE_KEY to key, ARTICLE_METADATA_KEY to metadataKey,
                    MISSING_ONLY to missingOnly,
                ))
                .apply { metadataKey?.let { addTag(metadataTag(it)) } }
                .addTag(OFFLINE_ARTICLE_TAG)
                .addTag(key)
                .build()

            // The bookmark may be saved by a screen that is about to leave composition.
            // Keep the request key and WorkManager enqueue paired if that screen is cancelled.
            withContext(NonCancellable) {
                if (bookmarks.setArticleRequest(id, bookmark.url, key) != 1) return@withContext false
                try {
                    work.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request).await()
                    true
                } catch (error: Exception) {
                    bookmarks.restoreArticleRequest(id, key, previousKey)
                    throw error
                }
            }
        }

    internal suspend fun isMetadataPending(id: Int, key: String): Boolean =
        work.getWorkInfosForUniqueWorkFlow(workName(id)).first().any {
            !it.state.isFinished && metadataTag(key) in it.tags
        }

    private val maintenanceRequests = Mutex()

    suspend fun queueLibraryMaintenance(refresh: Boolean) {
        val request = OneTimeWorkRequestBuilder<LibraryMaintenanceWorker>()
            .setInputData(workDataOf(REFRESH_LIBRARY to refresh))
            .addTag(LIBRARY_MAINTENANCE_TAG)
            .build()
        maintenanceRequests.withLock {
            // Retire sweep names used by builds that queued each mode separately.
            work.cancelUniqueWork("$LIBRARY_MAINTENANCE_TAG-false").await()
            work.cancelUniqueWork("$LIBRARY_MAINTENANCE_TAG-true").await()
            work.enqueueUniqueWork(LIBRARY_MAINTENANCE_TAG, ExistingWorkPolicy.REPLACE, request).await()
        }
    }

    fun cancelRequest(key: String) {
        work.cancelAllWorkByTag(key)
    }

    suspend fun remove(id: Int) {
        requests.withLock {
            withContext(NonCancellable) {
                database.withTransaction {
                    database.annotationsDao().deleteHighlights(id)
                    bookmarks.clearArticle(id)
                    articles.deleteBookmarkHtml(id)
                }
                work.cancelUniqueWork(workName(id)).await()
            }
        }
    }

    suspend fun removeAll() {
        work.cancelAllWorkByTag(LIBRARY_MAINTENANCE_TAG).await()
        requests.withLock {
            withContext(NonCancellable) {
                database.withTransaction {
                    database.annotationsDao().deleteAllHighlights()
                    bookmarks.clearArticles()
                    articles.deleteAll()
                }
                work.cancelAllWorkByTag(OFFLINE_ARTICLE_TAG).await()
            }
        }
    }

}

class OfflineArticleWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params), KoinComponent {
    private val database: BookmarksDatabase by inject()

    override suspend fun doWork(): Result = runDownload(database, WebsiteMetadataClient())

    internal suspend fun runDownload(database: BookmarksDatabase, client: WebsiteMetadataClient): Result =
        withContext(Dispatchers.IO) {
            val id = inputData.getInt(ARTICLE_ID, 0)
            val key = inputData.getString(ARTICLE_KEY) ?: return@withContext Result.failure()
            val bookmarks = database.bookmarksDao()
            val row = bookmarks.getBookmarkById(id)?.takeIf { it.articleRequestKey == key }
                ?: return@withContext Result.success()
            val url = websiteDownloadUrl(row.url)
                ?: return@withContext WebsiteFailure(WebsiteFailureReason.ADDRESS).workerResult()
            try {
                val document = client.articlePage(url)
                val metadataKey = inputData.getString(ARTICLE_METADATA_KEY)
                if (metadataKey != null && row.metadataKey == metadataKey) {
                    try {
                        saveWebsiteMetadata(
                            applicationContext, bookmarks, row, metadataKey, client, client.metadata(document),
                            missingOnly = inputData.getBoolean(MISSING_ONLY, false),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("OfflineArticleWorker", "Could not save optional website details", e)
                    }
                }
                val extracted = try {
                    ArticleExtractor.extractOfflineWithWordCount(document, client::offlineImage)
                } catch (_: WebsiteUnavailable) {
                    ArticleExtractor.extractOfflineWithWordCount(client.publishedArticle(document), client::offlineImage)
                }
                ensureActive()
                storeArticle(database, id, key, row.url, extracted.html, extracted.wordCount)
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = websiteFailure(e)
                if (failure.reason == WebsiteFailureReason.LOCAL) {
                    Log.w("OfflineArticleWorker", "Could not save offline article", e)
                }
                val retryable = failure.reason == WebsiteFailureReason.CONNECTION || e is TemporaryWebsiteResponse
                if (retryable && runAttemptCount < ARTICLE_MAX_RETRIES) Result.retry()
                else failure.workerResult()
            }
        }
}

internal suspend fun storeArticle(
    database: BookmarksDatabase,
    id: Int,
    key: String,
    url: String,
    html: String,
    wordCount: Int? = null,
) = withContext(Dispatchers.Default) {
        val words = wordCount ?: articleWordCount(html)
        database.withTransaction {
            if (database.bookmarksDao().markArticleSaved(id, key, words) == 1) {
                database.bookmarkHtmlDao().insertOrUpdate(BookmarkHtmlEntity(id, url, html))
            }
        }
    }

class LibraryMaintenanceWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params), KoinComponent {
    private val library: com.desarrollodroide.data.repository.LocalBookmarkLibrary by inject()

    override suspend fun doWork(): Result = try {
        library.queueLibraryMaintenance(refresh = inputData.getBoolean(REFRESH_LIBRARY, false))
        Result.success()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("LibraryMaintenance", "Could not queue library downloads", e)
        Result.failure()
    }
}

private const val REFRESH_LIBRARY = "refresh_library"
private const val LIBRARY_MAINTENANCE_TAG = "library-maintenance"
private fun metadataTag(key: String) = "article-metadata-$key"

private fun workName(id: Int) = "offline-article-$id"
private const val OFFLINE_ARTICLE_TAG = "offline-article"
private const val ARTICLE_ID = "article_bookmark_id"
private const val ARTICLE_KEY = "article_request_key"

private const val ARTICLE_METADATA_KEY = "article_metadata_key"
private const val ARTICLE_MAX_RETRIES = 4
