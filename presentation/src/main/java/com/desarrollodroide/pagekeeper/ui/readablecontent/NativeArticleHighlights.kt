package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.os.Build
import android.graphics.Path
import android.text.Spannable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.desarrollodroide.model.BookmarkAnnotation

internal class ArticleAnnotationNavigation {
    var jump: ((Long) -> Boolean)? = null
}

internal data class AnchoredAnnotation(val annotation: BookmarkAnnotation, val range: IntRange, val ink: HighlightInk)

// This view is created inside Compose and receives its colors and typography directly.
@SuppressLint("AppCompatCustomView")
internal class NativeArticleHighlights(context: Context) : TextView(context) {
    private var applied: List<AnchoredAnnotation> = emptyList()
    private var buffer: Spannable? = null
    private val decoration = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPath = Path()
    private val radius = resources.displayMetrics.density
    private val dots = DashPathEffect(floatArrayOf(radius, radius * 3f), 0f)
    private val searchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var searchRanges: List<IntRange> = emptyList()
    private var activeMatch = 0
    private var normalSearchColor = 0
    private var activeSearchColor = 0
    private var viewportTop = 0
    private var viewportHeight = 0
    private val selectionPath = Path()
    private var spans = emptyList<Any>()

    fun applyHighlights(highlights: List<AnchoredAnnotation>) {
        val textBuffer = text as? Spannable ?: return
        if (applied == highlights && buffer === textBuffer) return
        buffer?.let { old ->
            spans.forEach { span ->
                old.removeSpan(span)
                if (old !== textBuffer) textBuffer.removeSpan(span)
            }
        }
        buffer = textBuffer
        applied = highlights
        spans = buildList {
            for ((annotation, range, ink) in highlights) {
                val marker = AnnotationMarker(annotation.id)
                val tint = BackgroundColorSpan(ink.background.toArgb())
                val foreground = ForegroundColorSpan(ink.text.toArgb())
                listOf(marker, tint, foreground).forEach { span ->
                    textBuffer.setSpan(span, range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    add(span)
                }
            }
        }
        invalidate()
    }

    fun offsetOf(id: Long): Int? = applied.firstOrNull { it.annotation.id == id }?.range?.first

    fun showSearchMatches(ranges: List<IntRange>, active: Int, normalColor: Int, activeColor: Int) {
        searchRanges = ranges
        activeMatch = active
        normalSearchColor = normalColor
        activeSearchColor = activeColor
        invalidate()
    }

    fun updateViewport(top: Int, height: Int) {
        if (viewportTop == top && viewportHeight == height) return
        viewportTop = top
        viewportHeight = height
        if (searchRanges.isNotEmpty() || applied.any { !it.annotation.note.isNullOrBlank() }) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (searchRanges.isEmpty() && applied.none { !it.annotation.note.isNullOrBlank() }) return
        val layout = layout ?: return
        if (viewportHeight <= 0) return
        canvas.withTranslation(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat()) {
            val firstVisible = layout.getLineForVertical(viewportTop - totalPaddingTop)
            val lastVisible = layout.getLineForVertical(viewportTop + viewportHeight - totalPaddingTop)
            val firstOffset = layout.getLineStart(firstVisible)
            val lastOffset = layout.getLineEnd(lastVisible)
            var match = firstOverlappingMatch(searchRanges, firstOffset)
            while (match < searchRanges.size) {
                val range = searchRanges[match]
                if (range.first >= lastOffset) break
                selectionPath.reset()
                layout.getSelectionPath(maxOf(range.first, firstOffset), minOf(range.last + 1, lastOffset), selectionPath)
                searchPaint.color = if (match == activeMatch) activeSearchColor else normalSearchColor
                drawPath(selectionPath, searchPaint)
                match++
            }
            for ((annotation, range, ink) in applied) {
                if (annotation.note.isNullOrBlank()) continue
                val startLine = layout.getLineForOffset(range.first).coerceAtLeast(firstVisible)
                val endLine = layout.getLineForOffset(range.last).coerceAtMost(lastVisible)
                if (startLine > endLine) continue
                selectionPath.reset()
                layout.getSelectionPath(
                    maxOf(range.first, layout.getLineStart(startLine)),
                    minOf(range.last + 1, layout.getLineEnd(endLine)),
                    selectionPath,
                )
                withClip(selectionPath) {
                    decoration.color = ink.text.toArgb()
                    decoration.alpha = 180
                    for (line in startLine..endLine) {
                        val y = minOf(layout.getLineBaseline(line) + radius * 2, layout.getLineBottom(line) - radius)
                        val left = layout.getLineLeft(line)
                        val right = layout.getLineRight(line)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            decoration.style = Paint.Style.STROKE
                            decoration.strokeWidth = radius * 1.5f
                            decoration.strokeCap = Paint.Cap.ROUND
                            decoration.pathEffect = dots
                            dotPath.reset()
                            dotPath.moveTo(left + radius, y)
                            dotPath.lineTo(right, y)
                            drawPath(dotPath, decoration)
                        } else {
                            var x = left + radius
                            while (x < right) {
                                drawCircle(x, y, radius * 0.8f, decoration)
                                x += radius * 4
                            }
                        }
                    }
                }
            }
        }
    }

}

internal data class AnnotationMarker(val id: Long)

internal class AnnotationSelectionMenu(
    private val widget: TextView,
    private val onSelection: (ArticleSelection, Boolean) -> Unit,
) : ActionMode.Callback {
    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        menu.add(Menu.NONE, HIGHLIGHT, 0, "Highlight").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(Menu.NONE, NOTE, 1, "Note").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        if (item.itemId != HIGHLIGHT && item.itemId != NOTE) return false
        val selection = articleSelection(widget.text, widget.selectionStart, widget.selectionEnd) ?: return true
        mode.finish()
        onSelection(selection, item.itemId == NOTE)
        return true
    }

    override fun onDestroyActionMode(mode: ActionMode) = Unit

    private companion object {
        const val HIGHLIGHT = Menu.FIRST + 100
        const val NOTE = Menu.FIRST + 101
    }
}
