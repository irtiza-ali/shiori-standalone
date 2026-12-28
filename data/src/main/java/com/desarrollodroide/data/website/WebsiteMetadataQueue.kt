package com.desarrollodroide.data.website

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.desarrollodroide.data.local.room.dao.BookmarksDao
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.IOException
import java.util.UUID

class WebsiteMetadataQueue(private val workManager: WorkManager) {
    fun enqueue(id: Int, key: String): UUID {
        val request = OneTimeWorkRequestBuilder<WebsiteMetadataWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(BOOKMARK_ID to id, REQUEST_KEY to key))
            .build()
        workManager.enqueueUniqueWork("website-metadata-$key", ExistingWorkPolicy.KEEP, request)
        return request.id
    }

    fun outcome(id: UUID) = flow {
        val work = workManager.getWorkInfoByIdFlow(id).filterNotNull().first { it.state.isFinished }
        emit(work.state == WorkInfo.State.SUCCEEDED)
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
        val url = websiteDownloadUrl(row.url) ?: return@withContext Result.failure()
        val client = WebsiteMetadataClient()
        try {
            saveWebsiteMetadata(applicationContext, bookmarks, row, key, client, client.fetch(url))
            Result.success()
        } catch (_: WebsiteUnavailable) {
            Result.failure()
        } catch (_: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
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
) {
    var image: File? = null
    var applied = false
    try {
        for (candidate in metadata.images) {
            currentCoroutineContext().ensureActive()
            try {
                val bytes = client.image(candidate) ?: continue
                image = File(context.cacheDir, "website-${UUID.randomUUID()}.img")
                image.writeBytes(bytes)
                break
            } catch (_: IOException) {
                image?.delete()
                image = null
            } catch (_: WebsiteUnavailable) {
                continue
            }
        }
        currentCoroutineContext().ensureActive()
        applied = bookmarks.applyWebsiteMetadata(
            row.id, key, metadata.title, metadata.description, image?.toURI()?.toString(),
        ) != 0
        if (applied && image != null) {
            row.imageURL.takeIf { it.startsWith("file:") }?.let {
                val previous = File(android.net.Uri.parse(it).path.orEmpty())
                if (previous.parentFile == context.cacheDir && previous.name.startsWith("website-")) {
                    previous.delete()
                }
            }
        }
    } finally {
        if (!applied) image?.delete()
    }
}

private const val BOOKMARK_ID = "bookmark_id"
private const val REQUEST_KEY = "request_key"
