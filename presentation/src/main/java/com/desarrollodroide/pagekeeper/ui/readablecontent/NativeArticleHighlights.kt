package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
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
    private val clip = Rect()
    private val selectionPath = Path()
    private var spans = emptyList<Any>()

    fun applyHighlights(highlights: List<AnchoredAnnotation>) {
        val textBuffer = text as? Spannable ?: return
        if (applied == highlights && buffer === textBuffer) return
        buffer?.let { old -> spans.forEach(old::removeSpan) }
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (applied.none { !it.annotation.note.isNullOrBlank() }) return
        val layout = layout ?: return
        val saved = canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        canvas.getClipBounds(clip)
        val firstVisible = layout.getLineForVertical(clip.top)
        val lastVisible = layout.getLineForVertical(clip.bottom)
        val radius = resources.displayMetrics.density
        for ((annotation, range, ink) in applied) {
            if (annotation.note.isNullOrBlank()) continue
            val startLine = layout.getLineForOffset(range.first).coerceAtLeast(firstVisible)
            val endLine = layout.getLineForOffset(range.last).coerceAtMost(lastVisible)
            if (startLine > endLine) continue
            val start = maxOf(range.first, layout.getLineStart(startLine))
            val end = minOf(range.last + 1, layout.getLineEnd(endLine))
            selectionPath.reset()
            layout.getSelectionPath(start, end, selectionPath)
            canvas.withClip(selectionPath) {
                decoration.color = ink.text.toArgb()
                decoration.alpha = 180
                for (line in startLine..endLine) {
                    val y = minOf(layout.getLineBaseline(line) + radius * 2, layout.getLineBottom(line) - radius)
                    val right = layout.getLineRight(line)
                    var x = layout.getLineLeft(line) + radius
                    while (x < right) {
                        drawCircle(x, y, radius * 0.8f, decoration)
                        x += radius * 4
                    }
                }
            }
        }
        canvas.restoreToCount(saved)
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
