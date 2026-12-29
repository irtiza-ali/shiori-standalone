package com.desarrollodroide.data.website

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.desarrollodroide.data.local.room.dao.BookmarksDao
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException
import java.util.UUID

class WebsiteMetadataQueue(private val workManager: WorkManager) {
    suspend fun isPending(key: String): Boolean =
        workManager.getWorkInfosForUniqueWorkFlow("website-metadata-$key").first().any { !it.state.isFinished }

    suspend fun enqueue(id: Int, key: String, missingOnly: Boolean = false): UUID {
        val request = OneTimeWorkRequestBuilder<WebsiteMetadataWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(BOOKMARK_ID to id, REQUEST_KEY to key, MISSING_ONLY to missingOnly))
            .build()
        workManager.enqueueUniqueWork("website-metadata-$key", ExistingWorkPolicy.KEEP, request).await()
        return request.id
    }

    fun cancel(key: String) {
        workManager.cancelUniqueWork("website-metadata-$key")
    }

    fun outcome(id: UUID) = flow {
        val work = workManager.getWorkInfoByIdFlow(id).filterNotNull().first { it.state.isFinished }
        emit(if (work.state == WorkInfo.State.SUCCEEDED) null
        else work.outputData.websiteFailure() ?: WebsiteFailure(WebsiteFailureReason.LOCAL))
    }
}

class WebsiteMetadataWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params), KoinComponent {
    private val bookmarks: BookmarksDao by inject()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getInt(BOOKMARK_ID, 0)
        val key = inputData.getString(REQUEST_KEY) ?: return@withContext Result.failure()
        val row = bookmarks.getBookmarkById(id)?.takeIf { it.metadataKey == key }
            ?: return@withContext Result.success()
        val url = websiteDownloadUrl(row.url)
            ?: return@withContext WebsiteFailure(WebsiteFailureReason.ADDRESS).workerResult()
        val client = WebsiteMetadataClient()
        try {
            saveWebsiteMetadata(
                applicationContext, bookmarks, row, key, client, client.fetch(url),
                missingOnly = inputData.getBoolean(MISSING_ONLY, false),
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = websiteFailure(e)
            if (failure.reason == WebsiteFailureReason.LOCAL) {
                Log.w("WebsiteMetadataWorker", "Could not save website details", e)
            }
            val retryable = failure.reason == WebsiteFailureReason.CONNECTION || e is TemporaryWebsiteResponse
            if (retryable && runAttemptCount < 2) Result.retry() else failure.workerResult()
        }
    }
}

internal suspend fun saveWebsiteMetadata(
    context: Context,
    bookmarks: BookmarksDao,
    row: BookmarkEntity,
    key: String,
    client: WebsiteMetadataClient,
    metadata: WebsiteMetadata,
    missingOnly: Boolean = false,
) {
    val thumbnails = BookmarkThumbnails(context.filesDir, context.cacheDir)
    var image: String? = null
    var previousImage: String? = null
    try {
        val candidates = if (missingOnly && !thumbnails.isMissing(row.imageURL)) emptyList()
        else metadata.images
        val thumbnail = if (candidates.isEmpty()) null else withTimeoutOrNull(8_000) {
            for (candidate in candidates) {
                currentCoroutineContext().ensureActive()
                try {
                    val bytes = client.image(candidate) ?: continue
                    if (rasterImageMime(bytes) != null) return@withTimeoutOrNull bytes
                } catch (_: IOException) {
                    continue
                } catch (_: WebsiteUnavailable) {
                    continue
                }
            }
            null
        }
        if (thumbnail != null) {
            try {
                image = thumbnails.write(thumbnail)
            } catch (e: IOException) {
                Log.w("WebsiteMetadataWorker", "Could not save optional thumbnail", e)
            }
        }
        currentCoroutineContext().ensureActive()
        previousImage = bookmarks.replaceWebsiteMetadata(row.id, key, metadata.title, metadata.description, image)
    } finally {
        image?.let { thumbnails.deleteUnreferenced(bookmarks, listOfNotNull(it, previousImage, row.imageURL)) }
    }
}

internal const val MISSING_ONLY = "missing_website_details_only"

private const val BOOKMARK_ID = "bookmark_id"
private const val REQUEST_KEY = "request_key"
