package com.desarrollodroide.data.local.preferences

enum class ReaderBackground { APP, PAPER, SEPIA, DARK, AMOLED, SLATE, SAGE, MIST }
enum class ReaderTypeface { SERIF, SANS_SERIF, MONOSPACE }
enum class ReaderSpacing { COMPACT, STANDARD, ROOMY }

data class ReaderStyle(
    val background: ReaderBackground = ReaderBackground.APP,
    val typeface: ReaderTypeface = ReaderTypeface.SERIF,
    val lineSpacing: ReaderSpacing = ReaderSpacing.STANDARD,
    val paragraphSpacing: ReaderSpacing = ReaderSpacing.STANDARD,
    val margins: ReaderSpacing = ReaderSpacing.STANDARD,
    val showImages: Boolean = true,
) {
    internal fun encode(): String =
        listOf(background.name, typeface.name, lineSpacing.name, paragraphSpacing.name, margins.name, showImages).joinToString("|")

    internal companion object {
        fun decode(value: String?): ReaderStyle {
            val fields = value.orEmpty().split('|')
            return ReaderStyle(
                background = fields.enumAt(0, ReaderBackground.APP),
                typeface = fields.enumAt(1, ReaderTypeface.SERIF),
                lineSpacing = fields.enumAt(2, ReaderSpacing.STANDARD),
                paragraphSpacing = fields.enumAt(3, ReaderSpacing.STANDARD),
                margins = fields.enumAt(4, ReaderSpacing.STANDARD),
                showImages = fields.getOrNull(5)?.toBooleanStrictOrNull() ?: true,
            )
        }

        private inline fun <reified T : Enum<T>> List<String>.enumAt(index: Int, default: T): T =
            enumValues<T>().firstOrNull { it.name == getOrNull(index) } ?: default
    }
}
