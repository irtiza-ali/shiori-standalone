package com.desarrollodroide.data.website

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.repository.ErrorHandlerImpl
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.data.repository.BookmarkAnnotations
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OfflineArticleReliabilityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: BookmarksDatabase
    private val url = "https://example.com/article"
    private val page = "<title>Reader test</title><article><p>" +
        "This article returns after the network connection is restored. ".repeat(4) + "</p></article>"

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun removingOfflineCopiesKeepsStandaloneNotesAndRemovesPassageHighlights() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        val offline = OfflineArticles(database, WorkManager.getInstance(context))
        val repository = BookmarkAnnotations(database)
        val html = "<p>Example article</p>"
        val id = createBookmark()
        suspend fun storeHighlight() {
            database.bookmarksDao().setArticleRequest(id, url, "saved")
            storeArticle(database, id, "saved", url, html)
            repository.create(BookmarkAnnotation(
                bookmarkId = id, startOffset = 0, endOffset = 7, quote = "Example",
                color = HighlightColor.YELLOW,
            ), url, html)
        }

        storeHighlight()
        repository.create(BookmarkAnnotation(bookmarkId = id, note = "Standalone"), url, html)
        offline.remove(id)
        assertEquals(listOf("Standalone"), repository.observe(id).first().map { it.note })

        storeHighlight()
        offline.removeAll()
        assertEquals(listOf("Standalone"), repository.observe(id).first().map { it.note })
    }

    @Test
    fun duplicateRequestsWaitForConnectivityAndDownloadPageOnce() = runBlocking {
        val pageRequests = AtomicInteger()
        val client = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.encodedPath == "/article") {
                pageRequests.incrementAndGet()
                response(request, 200, page)
            } else {
                response(request, 404, "")
            }
        }.build())
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? {
                if (workerClassName != OfflineArticleWorker::class.java.name) return null
                return object : CoroutineWorker(appContext, workerParameters) {
                    override suspend fun doWork(): Result =
                        OfflineArticleWorker(appContext, workerParameters).runDownload(database, client)
                }
            }
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor())
                .setTaskExecutor(SynchronousExecutor())
                .setWorkerFactory(factory).build(),
        )
        val work = WorkManager.getInstance(context)
        val articles = OfflineArticles(database, work)
        val id = createBookmark()
        database.bookmarksDao().setMetadataKey(id, url, "metadata")
        assertTrue(articles.downloadWhenSaved(id, url, "metadata"))
        val duplicate = async { articles.download(id) }
        articles.download(id)
        duplicate.await()

        val jobs = work.getWorkInfosForUniqueWork("offline-article-$id").get(5, TimeUnit.SECONDS)
        assertEquals(1, jobs.size)
        assertEquals(WorkInfo.State.ENQUEUED, jobs.single().state)
        assertEquals(0, pageRequests.get())
        checkNotNull(WorkManagerTestInitHelper.getTestDriver(context)).setAllConstraintsMet(jobs.single().id)
        val saved = withTimeout(10_000) { articles.observe(id).first { it.html != null } }
        assertTrue(saved.html.orEmpty().contains("network connection is restored"))
        assertEquals("Reader test", database.bookmarksDao().getBookmarkById(id)?.title)
        assertEquals(1, pageRequests.get())
    }

    @Test
    fun removingCopiesCancelsQueuedRefreshesAndKeepsTheBookmarks() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor())
                .setTaskExecutor(SynchronousExecutor()).build(),
        )
        val work = WorkManager.getInstance(context)
        val articles = OfflineArticles(database, work)
        val first = createBookmark()
        val secondUrl = "https://example.com/second"
        LocalBookmarkLibrary(database, ErrorHandlerImpl()).add(
            Bookmark.mock().copy(url = secondUrl, title = secondUrl, hasContent = false, tags = emptyList()),
        )
        val bookmarks = database.bookmarksDao()
        val second = bookmarks.getAll().first().single { it.url == secondUrl }.id

        suspend fun queueRefresh(id: Int, url: String) {
            bookmarks.setArticleRequest(id, url, "saved-$id")
            storeArticle(database, id, "saved-$id", url, "<p>Existing offline copy</p>")
            articles.download(id)
        }

        suspend fun assertRemoved(id: Int) {
            assertEquals(null, database.bookmarkHtmlDao().getBookmarkHtml(id))
            val bookmark = requireNotNull(bookmarks.getBookmarkById(id))
            assertEquals(null, bookmark.articleRequestKey)
            assertEquals(false, bookmark.hasContent)
            val jobs = work.getWorkInfosForUniqueWork("offline-article-$id").get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.CANCELLED, jobs.single().state)
        }

        queueRefresh(first, url)
        queueRefresh(second, secondUrl)
        articles.remove(first)
        assertRemoved(first)
        assertTrue(database.bookmarkHtmlDao().getBookmarkHtml(second) != null)
        articles.removeAll()
        assertRemoved(second)
    }

    @Test
    fun temporaryDisconnectRetriesAndFailedRefreshKeepsTheLastGoodCopy() = runBlocking {
        val id = createBookmark()
        val dao = database.bookmarksDao()
        dao.setArticleRequest(id, url, "original")
        storeArticle(database, id, "original", url, "<p>Existing offline copy</p>")
        dao.setArticleRequest(id, url, "refresh")
        val data = workDataOf("article_bookmark_id" to id, "article_request_key" to "refresh")
        val client = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor {
            throw IOException("Connection interrupted")
        }.build())
        val firstAttempt = TestListenableWorkerBuilder.from(context, OfflineArticleWorker::class.java)
            .setInputData(data).build()
        assertEquals(ListenableWorker.Result.retry(), firstAttempt.runDownload(database, client))
        assertEquals("<p>Existing offline copy</p>", database.bookmarkHtmlDao().getBookmarkHtml(id)?.readableContentHtml)
        val unsupported = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor {
            throw UnsupportedWebsiteAddress()
        }.build())
        val blockedAttempt = TestListenableWorkerBuilder.from(context, OfflineArticleWorker::class.java)
            .setInputData(data).build()
        assertEquals(WebsiteFailure(WebsiteFailureReason.ADDRESS).workerResult(), blockedAttempt.runDownload(database, unsupported))
        val lastAttempt = TestListenableWorkerBuilder.from(context, OfflineArticleWorker::class.java)
            .setRunAttemptCount(4).setInputData(data).build()
        assertEquals(WebsiteFailure(WebsiteFailureReason.CONNECTION).workerResult(), lastAttempt.runDownload(database, client))
        assertEquals("<p>Existing offline copy</p>", database.bookmarkHtmlDao().getBookmarkHtml(id)?.readableContentHtml)

        // Reconnecting can complete the same request without touching the old copy until success.
        val restored = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor { chain ->
            response(chain.request(), 200, page)
        }.build())
        val resumedAttempt = TestListenableWorkerBuilder.from(context, OfflineArticleWorker::class.java)
            .setRunAttemptCount(1).setInputData(data).build()
        assertEquals(ListenableWorker.Result.success(), resumedAttempt.runDownload(database, restored))
        assertTrue(database.bookmarkHtmlDao().getBookmarkHtml(id)?.readableContentHtml.orEmpty()
            .contains("network connection is restored"))
    }

    @Test
    fun metadataSkipsNonRasterImageResponsesAndUsesTheNextCandidate() = runBlocking {
        val png = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jC6sAAAAASUVORK5CYII=",
        )
        val client = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.encodedPath.endsWith(".svg")) {
                "<svg/>".toResponseBody("image/svg+xml".toMediaType())
            } else {
                png.toResponseBody("image/png".toMediaType())
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body).build()
        }.build())
        val id = createBookmark()
        val dao = database.bookmarksDao()
        dao.setMetadataKey(id, url, "picture")
        val row = requireNotNull(dao.getBookmarkById(id))
        val metadata = client.metadata(org.jsoup.Jsoup.parse(
            """<meta property="og:image" content="/broken.svg"><link rel="icon" href="/working.png">""", url,
        ))
        try {
            saveWebsiteMetadata(context, dao, row, "picture", client, metadata)
            val file = java.io.File(java.net.URI(requireNotNull(dao.getBookmarkById(id)).imageURL))
            assertEquals(context.filesDir.canonicalFile, file.canonicalFile.parentFile)
            assertTrue(file.readBytes().contentEquals(png))
        } finally {
            LocalBookmarkLibrary(database, ErrorHandlerImpl(),
                thumbnails = BookmarkThumbnails(context.filesDir, context.cacheDir)).delete(id)
        }
    }

    private suspend fun createBookmark(): Int {
        LocalBookmarkLibrary(database, ErrorHandlerImpl()).add(
            Bookmark.mock().copy(url = url, title = url, hasContent = false, tags = emptyList()),
        )
        return database.bookmarksDao().getAll().first().single().id
    }

    private fun response(request: Request, code: Int, html: String): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Test response")
            .body(html.toResponseBody("text/html".toMediaType())).build()
}
