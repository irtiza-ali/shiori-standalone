package com.desarrollodroide.pagekeeper.ui.readablecontent

internal fun articleProgress(offset: Int, scrollRange: Int, barWidth: Int): Float {
    if (scrollRange <= 0 || offset >= scrollRange) return 1f
    if (offset <= 0) return 0f
    if (barWidth <= 0) return offset.toFloat() / scrollRange
    // Report whole visible pixels so subpixel changes do not redraw the bar.
    val filled = offset.toLong() * barWidth / scrollRange
    return filled.toFloat() / barWidth
}
