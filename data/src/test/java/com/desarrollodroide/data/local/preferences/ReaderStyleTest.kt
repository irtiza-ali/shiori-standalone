package com.desarrollodroide.data.local.preferences

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class ReaderStyleTest {
    @Test
    fun preferencesRoundTripAllReaderOptions() {
        val style = ReaderStyle(
            background = ReaderBackground.SEPIA,
            typeface = ReaderTypeface.MONOSPACE,
            lineSpacing = ReaderSpacing.ROOMY,
            paragraphSpacing = ReaderSpacing.COMPACT,
            margins = ReaderSpacing.ROOMY,
            showImages = false,
        )
        assertEquals(style, ReaderStyle.decode(style.encode()))
    }

    @Test
    fun eachBackgroundRoundTripsThroughSavedReaderStyle() {
        for (background in ReaderBackground.entries) {
            val style = ReaderStyle(background = background)
            assertEquals(style, ReaderStyle.decode(style.encode()))
        }
        assertEquals(ReaderBackground.DARK, ReaderStyle.decode("DARK").background)
    }

    @Test
    fun missingOrUnrecognizedOptionsUseDefaultsIndependently() {
        assertEquals(ReaderStyle(), ReaderStyle.decode(null))
        assertEquals(
            ReaderStyle(typeface = ReaderTypeface.SANS_SERIF, showImages = false),
            ReaderStyle.decode("unknown|SANS_SERIF|unknown|||false"),
        )
    }
}
