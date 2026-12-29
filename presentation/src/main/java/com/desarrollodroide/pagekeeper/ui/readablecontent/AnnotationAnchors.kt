package com.desarrollodroide.pagekeeper.ui.readablecontent

import com.desarrollodroide.model.BookmarkAnnotation
import kotlin.math.abs

private const val CONTEXT_LENGTH = 32

internal data class ArticleSelection(
    val start: Int,
    val end: Int,
    val quote: String,
    val prefix: String,
    val suffix: String,
)

internal fun articleSelection(text: CharSequence, first: Int, second: Int): ArticleSelection? {
    val start = minOf(first, second)
    val end = maxOf(first, second)
    if (start < 0 || end > text.length || start == end) return null
    val quote = text.subSequence(start, end).toString()
    if (quote.isBlank()) return null
    return ArticleSelection(
        start, end, quote,
        text.subSequence((start - CONTEXT_LENGTH).coerceAtLeast(0), start).toString(),
        text.subSequence(end, (end + CONTEXT_LENGTH).coerceAtMost(text.length)).toString(),
    )
}

/** Offsets use the same UTF-16 indices as Android selection. Context disambiguates repeated quotes. */
internal fun annotationRange(text: String, annotation: BookmarkAnnotation): IntRange? {
    val original = annotation.startOffset ?: return null
    val quote = annotation.quote ?: return null
    val prefix = annotation.prefixContext.orEmpty()
    val suffix = annotation.suffixContext.orEmpty()
    if (original <= text.length - quote.length &&
        text.regionMatches(original, quote, 0, quote.length) &&
        text.regionMatches(original - prefix.length, prefix, 0, prefix.length) &&
        text.regionMatches(original + quote.length, suffix, 0, suffix.length)
    ) return original until original + quote.length

    var bestStart = -1
    var bestContext = -1
    var bestDistance = Long.MAX_VALUE
    var ambiguous = false
    var start = text.indexOf(quote)
    while (start >= 0) {
        val end = start + quote.length
        var before = 0
        while (before < prefix.length && before < start &&
            prefix[prefix.lastIndex - before] == text[start - before - 1]
        ) before++
        var after = 0
        while (after < suffix.length && end + after < text.length && suffix[after] == text[end + after]) after++
        val context = before + after
        val distance = abs(start.toLong() - original)
        if (context > bestContext || (context == bestContext && distance < bestDistance)) {
            bestStart = start
            bestContext = context
            bestDistance = distance
            ambiguous = false
        } else if (context == bestContext && distance == bestDistance) {
            ambiguous = true
        }
        start = text.indexOf(quote, start + 1)
    }
    return if (bestStart >= 0 && !ambiguous) bestStart until bestStart + quote.length else null
}

internal fun annotationMarkdown(title: String, url: String, annotations: List<BookmarkAnnotation>): String =
    buildList {
        add(title.ifBlank { url })
        add(url)
        annotations.forEach { annotation ->
            val quote = annotation.quote?.lineSequence()?.joinToString("\n") { "> $it" }
            add(listOfNotNull(quote, annotation.note).joinToString("\n\n"))
        }
    }.joinToString("\n\n")

internal enum class AnnotationFilter(val label: String) {
    ALL("All"), NOTES("Notes"), HIGHLIGHTS("Highlights");

    fun includes(annotation: BookmarkAnnotation): Boolean = when (this) {
        ALL -> true
        NOTES -> !annotation.note.isNullOrBlank()
        HIGHLIGHTS -> annotation.isHighlight
    }
}
