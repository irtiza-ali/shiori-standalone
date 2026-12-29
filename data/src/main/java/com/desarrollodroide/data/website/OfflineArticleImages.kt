package com.desarrollodroide.data.website

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okhttp3.HttpUrl
import java.io.ByteArrayOutputStream
import java.io.IOException

internal suspend fun WebsiteMetadataClient.offlineImage(url: HttpUrl): ByteArray? {
    val source = try {
        image(url, "image/jpeg, image/png, image/webp") ?: return null
    } catch (_: IOException) {
        return null
    } catch (_: WebsiteUnavailable) {
        return null
    }
    if (staticArticleImageMime(source) == null) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
    if (!isSupportedArticleImageSize(bounds.outWidth, bounds.outHeight)) return null
    if (bounds.outWidth < 96 || bounds.outHeight < 48) return null
    if (source.size <= MAX_STATIC_ARTICLE_IMAGE_BYTES && maxOf(bounds.outHeight, bounds.outWidth) <= 1200) {
        return source
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outHeight, bounds.outWidth) / inSampleSize > 1200) inSampleSize *= 2
    }
    val bitmap = BitmapFactory.decodeByteArray(source, 0, source.size, options) ?: return null
    return try {
        compressOfflineImage(bitmap)
    } finally {
        bitmap.recycle()
    }
}

@Suppress("DEPRECATION")
private fun compressOfflineImage(bitmap: Bitmap): ByteArray? {
    val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG
    val output = ByteArrayOutputStream()
    for (quality in listOf(83, 68, 52)) {
        output.reset()
        if (bitmap.compress(format, quality, output) && output.size() <= MAX_STATIC_ARTICLE_IMAGE_BYTES) {
            return output.toByteArray()
        }
    }
    return null
}

/** Checks encoded dimensions before allocating pixels for a downloaded or restored image. */
fun isSupportedArticleImageSize(width: Int, height: Int): Boolean =
    width in 1..16_384 && height in 1..16_384 && width.toLong() * height <= 40_000_000L
