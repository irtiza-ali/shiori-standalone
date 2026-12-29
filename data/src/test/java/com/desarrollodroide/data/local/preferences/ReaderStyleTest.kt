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
    fun missingOrUnrecognizedOptionsUseDefaultsIndependently() {
        assertEquals(ReaderStyle(), ReaderStyle.decode(null))
        assertEquals(
            ReaderStyle(typeface = ReaderTypeface.SANS_SERIF, showImages = false),
            ReaderStyle.decode("unknown|SANS_SERIF|unknown|||false"),
        )
    }
}
