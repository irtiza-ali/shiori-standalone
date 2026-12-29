package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.data.local.preferences.ReaderSpacing
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.data.local.preferences.ReaderTypeface

internal val ReaderTypeface.systemFamily: String
    get() = when (this) {
        ReaderTypeface.SERIF -> "serif"
        ReaderTypeface.SANS_SERIF -> "sans-serif"
        ReaderTypeface.MONOSPACE -> "monospace"
    }

internal val ReaderTypeface.cssStack: String
    get() = when (this) {
        ReaderTypeface.SERIF -> "Georgia, 'Noto Serif', serif"
        ReaderTypeface.SANS_SERIF -> "system-ui, Roboto, sans-serif"
        ReaderTypeface.MONOSPACE -> "'Roboto Mono', monospace"
    }

internal val ReaderStyle.lineHeight: Float get() = lineSpacing.pick(1.25f, 1.5f, 1.8f)
internal val ReaderStyle.paragraphGap: Float get() = paragraphSpacing.pick(0.25f, 0.9f, 1.4f)
internal val ReaderStyle.sideMargin: Int get() = margins.pick(12, 20, 32)

private fun <T> ReaderSpacing.pick(compact: T, standard: T, roomy: T): T = when (this) {
    ReaderSpacing.COMPACT -> compact
    ReaderSpacing.STANDARD -> standard
    ReaderSpacing.ROOMY -> roomy
}

internal fun ReaderBackground.readerColors(base: ColorScheme): ColorScheme {
    fun palette(background: Int, text: Int, link: Int, panel: Int): ColorScheme =
        base.copy(
            surface = Color(background),
            onSurface = Color(text),
            onSurfaceVariant = Color(text),
            primary = Color(link),
            tertiaryContainer = Color(panel),
            onTertiaryContainer = Color(text),
            surfaceContainerHigh = Color(panel),
        )
    return when (this) {
        ReaderBackground.APP -> base
        ReaderBackground.PAPER -> palette(0xfffaf9f5.toInt(), 0xff222222.toInt(), 0xff244d90.toInt(), 0xffeae8de.toInt())
        ReaderBackground.SEPIA -> palette(0xfff1e4ca.toInt(), 0xff422e20.toInt(), 0xff775022.toInt(), 0xffe6d5b5.toInt())
        ReaderBackground.DARK -> palette(0xff191a1c.toInt(), 0xffe8e5e0.toInt(), 0xffadc8fc.toInt(), 0xff2e3034.toInt())
    }
}
