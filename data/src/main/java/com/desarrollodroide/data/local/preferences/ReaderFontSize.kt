package com.desarrollodroide.data.local.preferences

enum class ReaderFontSize(val percent: Int) {
    MINIMUM(80),
    SMALLER(85),
    SMALL(90),
    MEDIUM_SMALL(95),
    STANDARD(100),
    LARGE(115),
    EXTRA_LARGE(130),
    LARGEST(150);

    companion object {
        internal fun fromStoredName(name: String?): ReaderFontSize? = when (name) {
            "QUARTER", "HALF", "THREE_QUARTERS" -> MINIMUM
            else -> entries.firstOrNull { it.name == name }
        }
    }
}
