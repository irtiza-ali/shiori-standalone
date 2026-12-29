package com.desarrollodroide.pagekeeper.ui.readablecontent

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class ReadingTimeTest {
    @Test
    fun formatsTimeForUnreadPartiallyReadAndFinishedArticles() {
        assertNull(readingTimeLabel(0, 0f))
        assertEquals("1 min read", readingTimeLabel(1, -2f))
        assertEquals("8 min read", readingTimeLabel(1600, 0f))
        assertEquals("5 of 8 min left", readingTimeLabel(1600, 0.375f))
        assertEquals("1 of 8 min left", readingTimeLabel(1600, 0.98f))
        assertEquals("Finished · 8 min", readingTimeLabel(1600, 0.99f))
        assertEquals("Finished · 1 min", readingTimeLabel(200, 1.1f))
        assertEquals("1 min read", readingTimeLabel(200, Float.NaN))
    }

    @Test
    fun nativeSearchFindsCaseInsensitiveNonOverlappingMatches() {
        assertEquals(listOf(0..3, 5..8), articleMatches("Read READ again", "rEaD"))
        assertEquals(listOf(0..1, 2..3), articleMatches("aaaa", "aa"))
        assertEquals(emptyList(), articleMatches("Read", " "))
    }
}
