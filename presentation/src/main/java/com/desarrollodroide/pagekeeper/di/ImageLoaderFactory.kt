package com.desarrollodroide.pagekeeper.di

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import okio.Path.Companion.toOkioPath

fun buildImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
    .diskCache {
        DiskCache.Builder()
            .directory(context.cacheDir.resolve("image_cache").toOkioPath())
            .maxSizeBytes(250L * 1024 * 1024)
            .build()
    }
    .build()
