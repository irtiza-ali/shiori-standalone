package com.desarrollodroide.pagekeeper.ui.readablecontent

import kotlin.math.ceil

internal fun readingTimeLabel(wordCount: Int, progress: Float): String? {
    if (wordCount <= 0) return null
    val total = ceil(wordCount / 200.0).toInt()
    val fraction = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    return when {
        fraction == 0f -> "$total min read"
        fraction >= 0.99f -> "Finished · $total min"
        else -> {
            val left = ceil(total * (1.0 - fraction)).toInt().coerceIn(0, total)
            "$left of $total min left"
        }
    }
}
