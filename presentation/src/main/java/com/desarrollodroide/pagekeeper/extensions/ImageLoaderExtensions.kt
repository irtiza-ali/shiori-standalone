package com.desarrollodroide.pagekeeper.extensions

import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoilApi::class)
suspend fun ImageLoader.clearCache() = withContext(Dispatchers.IO) {
    memoryCache?.clear()
    diskCache?.clear()
}
