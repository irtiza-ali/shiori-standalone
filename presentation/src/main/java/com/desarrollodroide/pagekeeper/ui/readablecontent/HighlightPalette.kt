package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.model.HighlightColor

internal data class HighlightInk(val background: Color, val text: Color)

internal fun HighlightColor.ink(surface: Color, background: ReaderBackground): HighlightInk {
    val dark = surface.luminance() < 0.30f
    val sepia = background == ReaderBackground.SEPIA
    val fill = when (this) {
        HighlightColor.YELLOW -> when {
            dark -> 0xFF57451E
            sepia -> 0xFFEAC064
            else -> 0xFFF9E6A1
        }
        HighlightColor.GREEN -> when {
            dark -> 0xFF254838
            sepia -> 0xFFC9D39F
            else -> 0xFFD4EAC5
        }
        HighlightColor.BLUE -> when {
            dark -> 0xFF263F5F
            sepia -> 0xFFBBCED7
            else -> 0xFFCFE4FA
        }
        HighlightColor.PINK -> when {
            dark -> 0xFF583348
            sepia -> 0xFFE6BCC1
            else -> 0xFFF5D0E3
        }
    }
    return HighlightInk(Color(fill), if (dark) Color(0xFFFFF5EB) else Color(0xFF252018))
}
