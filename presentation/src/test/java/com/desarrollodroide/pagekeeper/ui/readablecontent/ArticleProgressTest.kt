package com.desarrollodroide.pagekeeper.ui.readablecontent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ArticleProgressTest {
    @Test
    fun `reports the start midpoint and end of a long article`() {
        assertEquals(0f, articleProgress(0, 100_000, 360))
        assertEquals(0.5f, articleProgress(50_000, 100_000, 360))
        assertEquals(359f / 360f, articleProgress(99_999, 100_000, 360))
        assertEquals(1f, articleProgress(100_000, 100_000, 360))
    }

    @Test
    fun `clamps overscroll and completes an article that fits`() {
        assertEquals(0f, articleProgress(-32, 500, 300))
        assertEquals(1f, articleProgress(800, 500, 300))
        assertEquals(1f, articleProgress(0, 0, 300))
        assertEquals(1f, articleProgress(0, -200, 300))
    }
}
