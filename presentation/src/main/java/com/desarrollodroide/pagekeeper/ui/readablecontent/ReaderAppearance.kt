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
    fun palette(background: Long, text: Long, link: Long, panel: Long, find: Long? = null): ColorScheme =
        base.copy(
            surface = Color(background),
            onSurface = Color(text),
            onSurfaceVariant = Color(text),
            primary = Color(link),
            tertiary = if (find == null) base.tertiary else Color(find),
            tertiaryContainer = Color(panel),
            onTertiaryContainer = Color(text),
            surfaceContainerHigh = Color(panel),
        )
    return when (this) {
        ReaderBackground.APP -> base
        ReaderBackground.PAPER -> palette(0xfffaf9f5, 0xff222222, 0xff244d90, 0xffeae8de)
        ReaderBackground.SEPIA -> palette(0xfff1e4ca, 0xff422e20, 0xff775022, 0xffe6d5b5)
        ReaderBackground.DARK -> palette(0xff191a1c, 0xffe8e5e0, 0xffadc8fc, 0xff2e3034)
        ReaderBackground.AMOLED -> palette(0xff000000, 0xffe6e6e6, 0xff9ec5ff, 0xff15191f, 0xffd0a8f5)
        ReaderBackground.SLATE -> palette(0xff172333, 0xffe4ebf3, 0xff9ecbfa, 0xff253346, 0xffeaad80)
        ReaderBackground.SAGE -> palette(0xffe7efe3, 0xff22352b, 0xff275c47, 0xffd5e3cf, 0xff65492e)
        ReaderBackground.MIST -> palette(0xffe8f0fa, 0xff22334b, 0xff214f8a, 0xffd6e4f2, 0xff613c70)
    }
}
