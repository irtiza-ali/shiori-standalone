package com.desarrollodroide.data.local.preferences

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ReaderFontSizeTest {
    @Test
    fun `offers fine steps from eighty percent and clamps earlier settings`() {
        assertEquals(listOf(80, 85, 90, 95, 100, 115, 130, 150), ReaderFontSize.entries.map { it.percent })
        listOf("QUARTER", "HALF", "THREE_QUARTERS").forEach {
            assertEquals(ReaderFontSize.MINIMUM, ReaderFontSize.fromStoredName(it))
        }
        assertEquals(ReaderFontSize.SMALL, ReaderFontSize.fromStoredName("SMALL"))
        assertEquals(null, ReaderFontSize.fromStoredName("other"))
    }
}
