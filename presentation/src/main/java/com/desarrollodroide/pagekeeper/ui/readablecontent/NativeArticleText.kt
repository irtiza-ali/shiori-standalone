package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.Spannable
import android.text.method.ArrowKeyMovementMethod
import android.text.style.ClickableSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.text.style.URLSpan
import android.view.View
import android.view.ViewOutlineProvider
import android.util.TypedValue
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import com.desarrollodroide.data.website.decodeStaticArticleImage
import com.desarrollodroide.data.website.isSupportedArticleImageSize
import com.desarrollodroide.data.website.prepareArticleForReading
import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Older WebViews can drop tiles when compositing long documents, while forcing a software layer
 * makes each scroll redraw the WebView bitmap. Android's text layout can draw the visible lines
 * directly and still retain headings, emphasis, links and text selection.
 */
@Composable
internal fun NativeArticleText(
    html: String,
    isRtl: Boolean,
    fontSizePercent: Int,
    modifier: Modifier,
    onProgress: (Float) -> Unit,
    savedPosition: FloatArray = rememberSaveable { floatArrayOf(0f) },
) {
    val colors = MaterialTheme.colorScheme
    val currentOnProgress by rememberUpdatedState(onProgress)
    val horizontalPadding = with(LocalDensity.current) { 20.dp.roundToPx() }
    val verticalPadding = with(LocalDensity.current) { 12.dp.roundToPx() }
    val resources = LocalContext.current.resources
    var viewportWidth by remember { mutableIntStateOf(0) }
    val imageWidth = (viewportWidth - 2 * horizontalPadding).coerceAtLeast(0)
    val preparedHtml = remember(html) { lazy { prepareArticleForReading(html, forNativeText = true) } }
    val article by produceState<Spanned?>(initialValue = null, html, imageWidth, resources) {
        if (imageWidth > 0) {
            value = withContext(Dispatchers.Default) { formatArticleText(preparedHtml.value, resources, imageWidth) }
        }
    }
    val textSizePx = with(LocalDensity.current) { (18f * fontSizePercent / 100f).sp.toPx() }
    AndroidView(
        modifier = modifier.clipToBounds().onSizeChanged { viewportWidth = it.width },
        factory = { context ->
            val textView = TextView(context).apply {
                typeface = Typeface.SERIF
                includeFontPadding = false
                setLineSpacing(0f, 1.4f)
                setTextIsSelectable(true)
                movementMethod = SelectableLinkMovement()
            }
            object : ScrollView(context) {
                private var layingOut = false

                override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                    val position = savedPosition[0]
                    layingOut = true
                    super.onLayout(changed, left, top, right, bottom)
                    if (textView.tag != null) {
                        scrollTo(0, (position * (textView.height - height).coerceAtLeast(0)).roundToInt())
                    }
                    layingOut = false
                    reportProgress()
                }

                override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
                    super.onScrollChanged(x, y, oldX, oldY)
                    reportProgress()
                }

                private fun reportProgress() {
                    if (!layingOut && textView.tag != null && height > 0 && width > 0) {
                        val range = textView.height - height
                        if (range > 0) savedPosition[0] = (scrollY.toFloat() / range).coerceIn(0f, 1f)
                        currentOnProgress(articleProgress(scrollY, range, width))
                    }
                }
            }.apply {
                outlineProvider = ViewOutlineProvider.BOUNDS
                clipToOutline = true
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                addView(textView)
            }
        },
        update = { scrollView ->
            val textView = scrollView.getChildAt(0) as TextView
            if (textView.textSize != textSizePx) {
                textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
            }
            textView.setTextColor(colors.onSurface.toArgb())
            textView.setLinkTextColor(colors.primary.toArgb())
            textView.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
            textView.textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            if (textView.tag !== article) {
                textView.tag = article
                textView.text = article
            }
        },
    )
}

private fun formatArticleText(html: String, resources: Resources, imageWidth: Int): Spanned {
    // Keep headings close to their text. Give paragraphs and quotations a blank line.
    val flags = HtmlCompat.FROM_HTML_MODE_COMPACT and
        (HtmlCompat.FROM_HTML_SEPARATOR_LINE_BREAK_PARAGRAPH or
            HtmlCompat.FROM_HTML_SEPARATOR_LINE_BREAK_BLOCKQUOTE).inv()
    var remainingImageBytes = 12 * 1024 * 1024
    val parsed = HtmlCompat.fromHtml(
        html,
        flags,
        { source ->
            articleDrawable(source, resources, imageWidth, remainingImageBytes).also { drawable ->
                if (drawable is BitmapDrawable) remainingImageBytes -= drawable.bitmap.allocationByteCount
            }
        },
        null,
    )
    return (parsed as? Spannable ?: SpannableString(parsed)).apply {
        getSpans(0, length, URLSpan::class.java).forEach { span ->
            val url = span.url
            val start = getSpanStart(span)
            val end = getSpanEnd(span)
            val flags = getSpanFlags(span)
            removeSpan(span)
            if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                setSpan(object : URLSpan(url) {
                    override fun onClick(widget: View) = widget.context.openUrlInBrowser(url)
                }, start, end, flags)
            }
        }
    }
}

private class SelectableLinkMovement : ArrowKeyMovementMethod() {
    private var pressedLink: ClickableSpan? = null
    private var downX = 0f
    private var downY = 0f

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        fun linkAtTouch(): ClickableSpan? {
            val layout = widget.layout ?: return null
            val x = event.x - widget.totalPaddingLeft + widget.scrollX
            val y = event.y - widget.totalPaddingTop + widget.scrollY
            if (y < 0 || y >= layout.height) return null
            val line = layout.getLineForVertical(y.toInt())
            if (x < layout.getLineLeft(line) || x >= layout.getLineRight(line)) return null
            val offset = layout.getOffsetForHorizontal(line, x)
            return buffer.getSpans(offset, offset, ClickableSpan::class.java).firstOrNull()
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                pressedLink = linkAtTouch()
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = ViewConfiguration.get(widget.context).scaledTouchSlop
                if (kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop) {
                    pressedLink = null
                }
            }
            MotionEvent.ACTION_CANCEL -> pressedLink = null
            MotionEvent.ACTION_UP -> {
                val link = pressedLink
                pressedLink = null
                if (link != null && link == linkAtTouch() && !widget.hasSelection() &&
                    event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
                ) {
                    link.onClick(widget)
                    return true
                }
            }
        }
        return super.onTouchEvent(widget, buffer, event)
    }
}

private fun articleDrawable(
    source: String,
    resources: Resources,
    maxWidth: Int,
    remainingBytes: Int,
): android.graphics.drawable.Drawable {
    val hidden = ColorDrawable(android.graphics.Color.TRANSPARENT).apply { setBounds(0, 0, 1, 1) }
    if (remainingBytes < 4) return hidden
    return try {
        val bytes = decodeStaticArticleImage(source) ?: return hidden
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val width = options.outWidth
        val height = options.outHeight
        if (!isSupportedArticleImageSize(width, height)) return hidden
        val displayedWidth = minOf(width, maxWidth)
        val displayedHeight = (height.toDouble() * displayedWidth / width)
            .coerceIn(1.0, maxWidth * 3.0).roundToInt()
        val fittedWidth = (width.toDouble() * displayedHeight / height).roundToInt().coerceIn(1, displayedWidth)

        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        val longestEdge = maxOf(fittedWidth, displayedHeight).coerceAtMost(1024)
        while (true) {
            val sample = options.inSampleSize
            val sampledWidth = (width.toLong() + sample - 1) / sample
            val sampledHeight = (height.toLong() + sample - 1) / sample
            if (maxOf(sampledWidth, sampledHeight) <= longestEdge &&
                sampledWidth * sampledHeight <= remainingBytes / 4
            ) break
            if (sample >= (1 shl 30)) return hidden
            options.inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return hidden
        if (bitmap.allocationByteCount > remainingBytes) {
            bitmap.recycle()
            return hidden
        }
        BitmapDrawable(resources, bitmap).apply { setBounds(0, 0, fittedWidth, displayedHeight) }
    } catch (_: OutOfMemoryError) {
        hidden
    }
}
