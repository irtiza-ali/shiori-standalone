package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Stable
internal class ReaderSearch {
    var query by mutableStateOf("")
        private set
    var matchCount by mutableIntStateOf(0)
        private set
    var activeMatch by mutableIntStateOf(0)
        private set
    var move: ((Boolean) -> Unit)? = null

    fun updateQuery(value: String) {
        val limited = value.take(200)
        if (limited == query) return
        query = limited
        report(0, 0)
    }

    fun report(active: Int, count: Int) {
        matchCount = count
        activeMatch = if (count > 0) active.coerceIn(0, count - 1) + 1 else 0
    }
}

internal fun articleMatches(text: String, query: String, checkActive: () -> Unit = {}): List<IntRange> {
    if (query.isBlank()) return emptyList()
    return buildList {
        var offset = text.indexOf(query, ignoreCase = true)
        while (offset >= 0) {
            if (size % 512 == 0) checkActive()
            add(offset until offset + query.length)
            offset = text.indexOf(query, startIndex = offset + query.length, ignoreCase = true)
        }
    }
}


internal fun firstOverlappingMatch(ranges: List<IntRange>, firstVisibleOffset: Int): Int {
    val index = ranges.binarySearch { it.last.compareTo(firstVisibleOffset) }
    return if (index >= 0) index else -index - 1
}
