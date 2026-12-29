package com.desarrollodroide.data.website

import com.desarrollodroide.data.local.room.dao.BookmarksDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Stores images owned by bookmarks and recognizes their previous cache location. */
class BookmarkThumbnails(private val filesDir: File, private val legacyCacheDir: File) {
    internal fun storedBytes(bookmarks: BookmarksDao) = bookmarks.observeLocalImageUrls()
        .distinctUntilChanged()
        .map { urls -> urls.mapNotNull(::ownedFile).distinct().sumOf(File::length) }
        .flowOn(Dispatchers.IO)

    internal fun isMissing(url: String): Boolean =
        url.isBlank() || (url.startsWith("file:") && ownedFile(url)?.isFile != true)

    internal fun ownedFile(url: String): File? {
        return try {
            val uri = URI(url)
            if (uri.scheme != "file") return null
            val file = File(uri).canonicalFile
            file.takeIf {
                it.name.startsWith("website-") && it.name.endsWith(".img") &&
                    (it.parentFile == filesDir.canonicalFile || it.parentFile == legacyCacheDir.canonicalFile)
            }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: java.net.URISyntaxException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    internal fun write(bytes: ByteArray): String {
        val file = File(filesDir, "website-${UUID.randomUUID()}.img")
        try {
            file.writeBytes(bytes)
            return file.toURI().toString()
        } catch (e: IOException) {
            file.delete()
            throw e
        }
    }

    internal suspend fun deleteUnreferenced(bookmarks: BookmarksDao, urls: Collection<String>) =
        withContext(NonCancellable + Dispatchers.IO) {
            for (url in urls.distinct()) {
                val file = ownedFile(url) ?: continue
                try {
                    if (!bookmarks.referencesImage(url)) file.delete()
                } catch (e: Exception) {
                    android.util.Log.w("BookmarkThumbnails", "Could not clean up a bookmark image", e)
                }
            }
        }

    suspend fun removeOrphans(bookmarks: BookmarksDao) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        val candidates = filesDir.listFiles { file ->
            file.name.startsWith("website-") && file.name.endsWith(".img") &&
                file.isFile && file.lastModified() in 1 until cutoff
        }.orEmpty()
        if (candidates.isEmpty()) return@withContext
        val owned = bookmarks.localImageUrls().mapNotNull(::ownedFile).toHashSet()
        candidates.forEach { file ->
            if (file.canonicalFile == file.absoluteFile && file !in owned) file.delete()
        }
    }

    suspend fun migrateLegacyImages(bookmarks: BookmarksDao) = withContext(Dispatchers.IO) {
        if (legacyCacheDir.list()?.any { it.startsWith("website-") } != true) return@withContext
        for (oldUrl in bookmarks.localImageUrls()) {
            val old = ownedFile(oldUrl)?.takeIf { it.parentFile == legacyCacheDir.canonicalFile } ?: continue
            val replacement = try {
                if (old.length() !in 1..524_288) continue
                val bytes = old.readBytes()
                if (rasterImageMime(bytes) == null) continue
                write(bytes)
            } catch (_: IOException) {
                continue
            }
            try {
                bookmarks.replaceImageUrl(oldUrl, replacement)
            } finally {
                deleteUnreferenced(bookmarks, listOf(oldUrl, replacement))
            }
        }
    }
}
