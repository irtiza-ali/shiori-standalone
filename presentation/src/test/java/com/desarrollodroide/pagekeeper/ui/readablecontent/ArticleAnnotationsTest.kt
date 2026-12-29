package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ArticleAnnotationsTest {
    @Test
    fun matchesOverlapsAdjacentPassagesAndRenderedCharacters() {
        val text = "A & שלום 🌱"
        val first = highlight(text, 0, 3)
        val overlapping = highlight(text, 2, 8)
        val adjacent = highlight(text, 3, 8)
        val emoji = highlight(text, 9, 11)
        assertEquals(0..2, annotationRange(text, first))
        assertEquals(2..7, annotationRange(text, overlapping))
        assertEquals(3..7, annotationRange(text, adjacent))
        assertEquals("🌱", emoji.quote)
        assertEquals(9..10, annotationRange(text, emoji))
    }

    @Test
    fun contextRecoversMovedRepeatedQuoteAndMissingQuoteIsUnanchored() {
        val original = "First word appears.\nSecond word ends the paragraph."
        val second = original.lastIndexOf("word")
        val highlight = highlight(original, second, second + 4)
        val updated = "Second word ends the paragraph.\nThe other word."
        assertEquals(7..10, annotationRange(updated, highlight))
        assertNull(annotationRange("The passage was removed.", highlight))
        assertNull(annotationRange("x...x", BookmarkAnnotation(
            bookmarkId = 1, startOffset = 2, endOffset = 3, quote = "x", color = HighlightColor.YELLOW,
        )))
    }

    @Test
    fun notesFilterIncludesAttachedNotesAndMarkdownPreservesQuotedLines() {
        val highlighted = highlight("First\nSecond", 0, 12).copy(note = "My note")
        val standalone = BookmarkAnnotation(bookmarkId = 1, note = "Stand-alone")
        assertTrue(AnnotationFilter.NOTES.includes(highlighted))
        assertTrue(AnnotationFilter.NOTES.includes(standalone))
        assertTrue(!AnnotationFilter.HIGHLIGHTS.includes(standalone))
        assertEquals(
            "Title\n\nhttps://example.com/\n\n> First\n> Second\n\nMy note\n\nStand-alone",
            annotationMarkdown("Title", "https://example.com/", listOf(highlighted, standalone)),
        )
    }

    @Test
    fun palettesUseReadableInkOnPaperSepiaCharcoalAndBlack() {
        val surfaces = listOf(
            Color.White to ReaderBackground.PAPER,
            Color(0xFFF1E4CA) to ReaderBackground.SEPIA,
            Color(0xFF191A1C) to ReaderBackground.DARK,
            Color.Black to ReaderBackground.APP,
        )
        for (color in HighlightColor.entries) {
            for ((surface, background) in surfaces) {
                val ink = color.ink(surface, background)
                val low = minOf(ink.text.luminance(), ink.background.luminance())
                val high = maxOf(ink.text.luminance(), ink.background.luminance())
                assertTrue((high + 0.05f) / (low + 0.05f) >= 4.5f)
            }
        }
        assertNotEquals(
            HighlightColor.YELLOW.ink(surfaces[0].first, surfaces[0].second).background,
            HighlightColor.YELLOW.ink(surfaces[1].first, surfaces[1].second).background,
        )
    }

    private fun highlight(text: String, start: Int, end: Int): BookmarkAnnotation {
        val selection = requireNotNull(articleSelection(text, start, end))
        return BookmarkAnnotation(
            bookmarkId = 1, startOffset = start, endOffset = end, quote = selection.quote,
            prefixContext = selection.prefix, suffixContext = selection.suffix, color = HighlightColor.YELLOW,
        )
    }
}
