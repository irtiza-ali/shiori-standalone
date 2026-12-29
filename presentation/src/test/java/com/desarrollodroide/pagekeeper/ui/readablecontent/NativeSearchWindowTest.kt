package com.desarrollodroide.pagekeeper.ui.readablecontent

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class NativeSearchWindowTest {
    @Test
    fun `single character searches keep all results and find the visible window directly`() {
        val matches = articleMatches("e x ".repeat(50_000), "e")
        assertEquals(50_000, matches.size)
        assertEquals(199_996..199_996, matches.last())
        assertEquals(37_501, firstOverlappingMatch(matches, 150_001))
        assertEquals(50_000, firstOverlappingMatch(matches, 199_997))
    }

    @Test
    fun `a match starting before the viewport still appears if it crosses the edge`() {
        val matches = articleMatches("alpha alpha alpha", "alpha")
        assertEquals(1, firstOverlappingMatch(matches, 8))
        assertEquals(2, firstOverlappingMatch(matches, 11))
    }
}
