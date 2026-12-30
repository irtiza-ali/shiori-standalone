package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.text.style.ImageSpan
import android.text.Selection
import android.text.TextPaint
import android.text.style.TypefaceSpan
import android.text.style.QuoteSpan
import android.os.Build
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.Spannable
import android.text.method.ArrowKeyMovementMethod
import android.text.style.ClickableSpan
import android.text.style.LineHeightSpan
import android.view.MotionEvent
import android.text.style.URLSpan
import android.view.View
import android.view.ViewOutlineProvider
import android.util.TypedValue
import android.widget.ScrollView
import android.widget.LinearLayout
import android.text.style.StyleSpan
import android.text.style.RelativeSizeSpan
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import androidx.core.view.doOnLayout
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.data.website.decodeStaticArticleImage
import com.desarrollodroide.data.website.isSupportedArticleImageSize
import com.desarrollodroide.data.website.prepareArticleForReading
import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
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
    onPositionChanged: (Float) -> Unit = {},
    onArticleTap: () -> Unit = {},
    search: ReaderSearch = remember { ReaderSearch() },
    style: ReaderStyle = ReaderStyle(),
    annotations: List<BookmarkAnnotation> = emptyList(),
    navigation: ArticleAnnotationNavigation = remember { ArticleAnnotationNavigation() },
    onSelection: (ArticleSelection, Boolean) -> Unit = { _, _ -> },
    onHighlightTap: (Long) -> Unit = {},
    heading: ReaderHeading? = null,
) {
    val colors = style.background.readerColors(MaterialTheme.colorScheme)
    val typeface = remember(style.typeface) { Typeface.create(style.typeface.systemFamily, Typeface.NORMAL) }
    val currentOnProgress by rememberUpdatedState(onProgress)
    val currentOnPositionChanged by rememberUpdatedState(onPositionChanged)
    val currentOnArticleTap by rememberUpdatedState(onArticleTap)
    val currentOnSelection by rememberUpdatedState(onSelection)
    val currentHighlightTap by rememberUpdatedState(onHighlightTap)
    val horizontalPadding = with(LocalDensity.current) { style.sideMargin.dp.roundToPx() }
    val verticalPadding = with(LocalDensity.current) { 12.dp.roundToPx() }
    val resources = LocalResources.current
    val maxImageHeight = with(LocalDensity.current) { 240.dp.roundToPx() }
    var viewportWidth by remember { mutableIntStateOf(0) }
    val imageWidth = (viewportWidth - 2 * horizontalPadding).coerceAtLeast(0)
    val document by produceState<NativeArticleDocument?>(null, html, style.showImages) {
        value = withContext(Dispatchers.Default) {
            val gap = ParagraphGap(style.paragraphGap)
            val text = formatArticleText(
                prepareArticleForReading(html, forNativeText = true, showImages = style.showImages),
                gap,
            )
            NativeArticleDocument(text, text.toString(), gap)
        }
    }
    val article = document?.text
    val viewport = remember(article) { MutableStateFlow<IntRange?>(null) }
    val images by produceState<ArticleImageBatch?>(null, article, imageWidth, maxImageHeight, resources) {
        val content = article ?: return@produceState
        if (imageWidth <= 0 || !style.showImages) return@produceState
        val sources = content.getSpans(0, content.length, ImageSpan::class.java)
        if (sources.isEmpty()) return@produceState
        val decoded = mutableListOf<ArticleImage>()
        val attempted = mutableSetOf<ImageSpan>()
        var bytesLeft = 12 * 1024 * 1024
        viewport.filterNotNull().conflate().collect { visible ->
            val candidates = sources.filter { it !in attempted && content.getSpanStart(it) in visible }
            if (candidates.isEmpty() || bytesLeft < 4) return@collect
            val newImages = withContext(Dispatchers.Default) {
                candidates.mapNotNull { span ->
                    ensureActive()
                    val bitmap = articleDrawable(
                        span.source ?: return@mapNotNull null, resources, imageWidth, maxImageHeight, bytesLeft,
                    ) ?: return@mapNotNull null
                    bytesLeft -= bitmap.bitmap.allocationByteCount
                    ArticleImage(span, bitmap)
                }
            }
            attempted.addAll(candidates)
            if (newImages.isNotEmpty()) {
                decoded.addAll(newImages)
                value = ArticleImageBatch(content, decoded.toList())
            }
        }
    }
    val anchors by produceState<Pair<Spanned, List<AnchoredAnnotation>>?>(
        null, document, annotations, style.background, colors.surface,
    ) {
        val source = document ?: return@produceState
        val content = source.text
        if (annotations.none { it.isHighlight }) {
            value = content to emptyList()
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val text = source.plainText
            content to annotations.mapNotNull { annotation ->
                val color = annotation.color ?: return@mapNotNull null
                val range = annotationRange(text, annotation) ?: return@mapNotNull null
                AnchoredAnnotation(annotation, range, color.ink(colors.surface, style.background))
            }
        }
    }
    val query = search.query
    val matches by produceState<NativeMatches?>(null, document, query) {
        value = null
        val source = document ?: return@produceState
        if (query.isNotBlank()) {
            delay(100)
            value = withContext(Dispatchers.Default) {
                NativeMatches(source.text, query, articleMatches(source.plainText, query) { ensureActive() })
            }
        }
    }
    val textSizePx = with(LocalDensity.current) { (18f * fontSizePercent / 100f).sp.toPx() }
    Box(modifier.clipToBounds().onSizeChanged { viewportWidth = it.width }) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val textView = NativeArticleHighlights(context).apply {
                    includeFontPadding = false
                    setTextIsSelectable(true)
                    movementMethod = SelectableLinkMovement(context, { currentOnArticleTap() }, { currentHighlightTap(it) })
                    customSelectionActionModeCallback = AnnotationSelectionMenu(this) { selection, note ->
                        currentOnSelection(selection, note)
                    }
                }
                ArticleScrollView(
                    context, textView, savedPosition, heading != null,
                    { currentOnProgress(it) }, { currentOnPositionChanged(it) },
                ).apply {
                    val finder = NativeArticleFind(this, textView, search)
                    setTag(com.desarrollodroide.pagekeeper.R.id.article_finder, finder)
                    search.move = finder::move
                    navigation.jump = { id ->
                        val offset = textView.offsetOf(id)
                        if (offset == null) false
                        else {
                            textView.doOnLayout {
                                val layout = textView.layout ?: return@doOnLayout
                                scrollToLine(layout.getLineTop(layout.getLineForOffset(offset)))
                            }
                            true
                        }
                    }
                }
            },
            onRelease = {
                search.move = null
                navigation.jump = null
            },
            update = { scrollView ->
                val textView = scrollView.textView
                heading?.let {
                    scrollView.updateHeading(it, textSizePx, colors.onSurface.toArgb(), horizontalPadding, verticalPadding)
                }
                if (textView.textSize != textSizePx) {
                    textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
                }
                if (textView.typeface != typeface) textView.typeface = typeface
                if (textView.lineSpacingMultiplier != style.lineHeight) textView.setLineSpacing(0f, style.lineHeight)
                textView.setTextColor(colors.onSurface.toArgb())
                textView.setLinkTextColor(colors.primary.toArgb())
                textView.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
                textView.textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                scrollView.updateArticle(document, images?.takeIf { it.article === article }, style.paragraphGap)
                scrollView.onVisibleArticleRange = { viewport.value = it }
                scrollView.reportVisibleArticleRange()
                textView.applyHighlights(anchors?.takeIf { it.first === article }?.second.orEmpty())
                val finder = scrollView.getTag(com.desarrollodroide.pagekeeper.R.id.article_finder) as NativeArticleFind
                finder.update(
                    matches?.takeIf { it.article === article && it.query == query },
                    colors.primary.copy(alpha = 0.30f).toArgb(),
                    colors.tertiary.copy(alpha = 0.48f).toArgb(),
                )
            },
        )
        if (article == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp))
        }
    }
}

internal data class ReaderHeading(val title: String, val details: String)

private data class NativeArticleDocument(val text: Spanned, val plainText: String, val gap: ParagraphGap)
private class ParagraphGap(var fraction: Float)

private data class ArticleImage(val placeholder: ImageSpan, val drawable: BitmapDrawable)
private data class ArticleImageBatch(val article: Spanned, val images: List<ArticleImage>)

// Created by AndroidView with the reader callbacks and text view.
@SuppressLint("ViewConstructor")
private class ArticleScrollView(
    context: Context,
    val textView: NativeArticleHighlights,
    private val savedPosition: FloatArray,
    includeHeading: Boolean,
    private val onProgress: (Float) -> Unit,
    private val onPositionChanged: (Float) -> Unit,
) : ScrollView(context) {
    private var layingOut = false
    private var imageAnchor: Pair<Int, Int>? = null
    private var appliedImages: ArticleImageBatch? = null
    var onVisibleArticleRange: ((IntRange) -> Unit)? = null
    private val headerView = if (includeHeading) TextView(context) else null
    private var renderedHeading: ReaderHeading? = null
    private val bodyTop: Int get() = if (headerView == null) 0 else textView.top
    private val scrollRange: Int get() = (getChildAt(0).height - height).coerceAtLeast(0)
    private val bodyRange: Int get() = (scrollRange - bodyTop).coerceAtLeast(0)

    init {
        outlineProvider = ViewOutlineProvider.BOUNDS
        clipToOutline = true
        isVerticalScrollBarEnabled = false
        isFillViewport = true
        val header = headerView
        if (header == null) addView(textView)
        else addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(textView)
        })
    }

    fun updateHeading(heading: ReaderHeading, textSize: Float, color: Int, horizontal: Int, vertical: Int) {
        val header = headerView ?: return
        if (header.textSize != textSize) header.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        header.setTextColor(color)
        header.setPadding(horizontal, vertical, horizontal, vertical)
        if (heading == renderedHeading) return
        renderedHeading = heading
        header.text = SpannableStringBuilder().apply {
            append(heading.title)
            if (length > 0) {
                setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(RelativeSizeSpan(1.45f), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (heading.details.isNotBlank()) {
                append("\n")
                val start = length
                append(heading.details)
                setSpan(RelativeSizeSpan(0.82f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    fun scrollToLine(lineTop: Int) {
        scrollTo(0, bodyTop + textView.totalPaddingTop + lineTop - height / 4)
    }

    fun updateArticle(document: NativeArticleDocument?, batch: ArticleImageBatch?, paragraphGap: Float) {
        val article = document?.text
        val sameArticle = textView.tag === article
        val gapChanged = document != null && document.gap.fraction != paragraphGap
        if (sameArticle && batch === appliedImages && !gapChanged) return

        val selectionStart = textView.selectionStart
        val selectionEnd = textView.selectionEnd
        if (sameArticle && article != null) captureReflowAnchor() else imageAnchor = null
        document?.gap?.fraction = paragraphGap
        textView.tag = article
        // Changing ImageSpans in the displayed Spannable can leave Android's cached line
        // blocks at their pre-image offsets. Install the entire batch in a fresh buffer.
        val rendered = if (batch == null) article else SpannableString(batch.article).apply {
            for ((placeholder, drawable) in batch.images) {
                val start = getSpanStart(placeholder)
                val end = getSpanEnd(placeholder)
                if (start >= 0 && end > start) {
                    removeSpan(placeholder)
                    setSpan(ImageSpan(drawable, placeholder.source.orEmpty()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        textView.setText(rendered, TextView.BufferType.SPANNABLE)
        if (sameArticle && selectionStart >= 0 && selectionEnd >= 0 && selectionStart != selectionEnd) {
            (textView.text as? Spannable)?.let { Selection.setSelection(it, selectionStart, selectionEnd) }
        }
        appliedImages = batch
    }

    private fun captureReflowAnchor() {
        if (imageAnchor != null) return
        textView.layout?.let { layout ->
            val top = scrollY - bodyTop - textView.totalPaddingTop
            val line = layout.getLineForVertical(top)
            imageAnchor = layout.getLineStart(line) to (top - layout.getLineTop(line))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val position = savedPosition[0]
        layingOut = true
        super.onLayout(changed, left, top, right, bottom)
        if (textView.tag != null) {
            val anchor = imageAnchor
            val layout = textView.layout
            val target = if (anchor != null && layout != null) {
                val line = layout.getLineForOffset(anchor.first.coerceAtMost(textView.length()))
                val offset = anchor.second.coerceAtMost(layout.getLineBottom(line) - layout.getLineTop(line) - 1)
                bodyTop + textView.totalPaddingTop + layout.getLineTop(line) + offset
            } else {
                if (position == 0f) 0 else bodyTop + (position * bodyRange).roundToInt()
            }
            imageAnchor = null
            scrollTo(0, target)
        }
        layingOut = false
        textView.updateViewport(scrollY - bodyTop, height)
        reportVisibleArticleRange()
        reportProgress()
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        textView.updateViewport(y - bodyTop, height)
        reportVisibleArticleRange()
        reportProgress()
        if (!layingOut && textView.tag != null && scrollRange > 0) {
            onPositionChanged(savedPosition[0])
        }
    }

    fun reportVisibleArticleRange() {
        if (layingOut || textView.isLayoutRequested || height <= 0) return
        val layout = textView.layout ?: return
        val top = scrollY - bodyTop - textView.totalPaddingTop
        val first = layout.getLineForVertical(top - height)
        val last = layout.getLineForVertical(top + height * 2)
        onVisibleArticleRange?.invoke(layout.getLineStart(first) until layout.getLineEnd(last))
    }

    private fun reportProgress() {
        if (layingOut || textView.tag == null || height == 0 || width == 0) return
        if (bodyRange > 0) savedPosition[0] = ((scrollY - bodyTop).toFloat() / bodyRange).coerceIn(0f, 1f)
        onProgress(articleProgress(scrollY, scrollRange, width))
    }
}

private fun formatArticleText(html: String, paragraphGap: ParagraphGap): Spanned {
    val flags = HtmlCompat.FROM_HTML_MODE_COMPACT
    val parsed = HtmlCompat.fromHtml(
        html,
        flags,
        { ColorDrawable(android.graphics.Color.TRANSPARENT).apply { setBounds(0, 0, 0, 0) } },
        { opening, tag, output, _ ->
            if (tag.equals("shioricode", ignoreCase = true)) {
                if (opening) {
                    output.setSpan(CodeStart(), output.length, output.length, Spanned.SPAN_MARK_MARK)
                } else {
                    val mark = output.getSpans(0, output.length, CodeStart::class.java).lastOrNull()
                    if (mark != null) {
                        val start = output.getSpanStart(mark)
                        output.removeSpan(mark)
                        if (start < output.length) {
                            output.setSpan(ArticleCodeSpan(), start, output.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
            }
        },
    )
    return SpannableStringBuilder(parsed).apply {
        getSpans(0, length, QuoteSpan::class.java).forEach { quote ->
            val start = getSpanStart(quote)
            val end = getSpanEnd(quote)
            val flags = getSpanFlags(quote)
            val tint = 0xff658781.toInt()
            val stripe = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) QuoteSpan(tint, 3, 10)
            else QuoteSpan(tint)
            removeSpan(quote)
            setSpan(stripe, start, end, flags)
        }
        // Reserve an independent line for each image, including images nested in links.
        getSpans(0, length, ImageSpan::class.java).sortedByDescending(::getSpanStart).forEach { image ->
            val start = getSpanStart(image)
            val end = getSpanEnd(image)
            if (end < length && this[end] != '\n') insert(end, "\n")
            if (start > 0 && this[start - 1] != '\n') insert(start, "\n")
        }
        var breakCount = 0
        for (index in length - 1 downTo 0) {
            if (this[index] == '\n') {
                if (++breakCount > 2) delete(index, index + 1)
            } else {
                breakCount = 0
            }
        }
        // Add space after the last line of each text block without expanding wrapped lines.
        var hasImage = false
        for (index in 0 until length - 1) {
            if (this[index] == '\uFFFC') hasImage = true
            if (this[index] != '\n') continue
            if (!hasImage && index > 0 && this[index - 1] != '\n' &&
                getSpans(index - 1, index, ArticleCodeSpan::class.java).isEmpty()
            ) {
                val paragraphEnd = index + 1
                val gap = LineHeightSpan { _, _, end, _, _, metrics ->
                    if (end == paragraphEnd) {
                        val extra = ((metrics.descent - metrics.ascent) * paragraphGap.fraction).roundToInt()
                        metrics.descent += extra
                        metrics.bottom += extra
                    }
                }
                setSpan(gap, index, paragraphEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            hasImage = false
        }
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

private class CodeStart

private class ArticleCodeSpan : TypefaceSpan("monospace") {
    override fun updateDrawState(ds: TextPaint) {
        super.updateDrawState(ds)
        ds.bgColor = (ds.color and 0x00ffffff) or 0x18000000
    }
}

private class SelectableLinkMovement(
    context: android.content.Context,
    private val onArticleTap: () -> Unit,
    private val onHighlightTap: (Long) -> Unit,
) : ArrowKeyMovementMethod() {
    private val tap = ArticleTap(context)
    private var pressedLink: ClickableSpan? = null

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        fun offsetAtTouch(): Int? {
            val layout = widget.layout ?: return null
            val x = event.x - widget.totalPaddingLeft + widget.scrollX
            val y = event.y - widget.totalPaddingTop + widget.scrollY
            if (y < 0 || y >= layout.height) return null
            val line = layout.getLineForVertical(y.toInt())
            if (x < layout.getLineLeft(line) || x >= layout.getLineRight(line)) return null
            return layout.getOffsetForHorizontal(line, x)
        }
        fun linkAtTouch(): ClickableSpan? = offsetAtTouch()?.let { offset ->
            buffer.getSpans(offset, offset, ClickableSpan::class.java)
                .firstOrNull { offset >= buffer.getSpanStart(it) && offset < buffer.getSpanEnd(it) }
        }

        val tapped = tap.accept(event, widget.hasSelection())
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> pressedLink = linkAtTouch()
            MotionEvent.ACTION_CANCEL -> pressedLink = null
            MotionEvent.ACTION_UP -> {
                val link = pressedLink
                pressedLink = null
                if (tapped) {
                    val currentLink = linkAtTouch()
                    if (link != null && currentLink == link) {
                        link.onClick(widget)
                        return true
                    }
                    if (currentLink == null && link == null) {
                        val highlight = offsetAtTouch()?.let { offset ->
                            buffer.getSpans(offset, offset, AnnotationMarker::class.java)
                                .filter { offset >= buffer.getSpanStart(it) && offset < buffer.getSpanEnd(it) }
                                .maxByOrNull { it.id }
                        }
                        if (highlight != null) {
                            onHighlightTap(highlight.id)
                            return true
                        }
                        onArticleTap()
                    }
                }
            }
        }
        return super.onTouchEvent(widget, buffer, event)
    }
}

private data class NativeMatches(val article: Spanned, val query: String, val ranges: List<IntRange>)

private class NativeArticleFind(
    private val scrollView: ArticleScrollView,
    private val textView: NativeArticleHighlights,
    private val search: ReaderSearch,
) {
    private var result: NativeMatches? = null
    private var active = 0
    private var background = 0
    private var activeBackground = 0

    fun update(matches: NativeMatches?, background: Int, activeBackground: Int) {
        val changed = result !== matches
        if (!changed && this.background == background && this.activeBackground == activeBackground) return
        if (changed) active = 0
        result = matches
        this.background = background
        this.activeBackground = activeBackground
        showMatches()
        if (changed && matches?.ranges?.isNotEmpty() == true) scrollToMatch()
    }

    fun move(forward: Boolean) {
        val count = result?.ranges?.size ?: return
        if (count < 2) return
        active = (active + if (forward) 1 else count - 1) % count
        showMatches()
        scrollToMatch()
    }

    private fun showMatches() {
        val ranges = result?.ranges.orEmpty()
        textView.showSearchMatches(ranges, active, background, activeBackground)
        search.report(active, ranges.size)
    }

    private fun scrollToMatch() {
        val current = result ?: return
        textView.doOnLayout {
            if (result !== current) return@doOnLayout
            val layout = textView.layout ?: return@doOnLayout
            val line = layout.getLineForOffset(current.ranges[active].first)
            scrollView.scrollToLine(layout.getLineTop(line))
        }
    }
}

private fun articleDrawable(
    source: String,
    resources: Resources,
    maxWidth: Int,
    maxHeight: Int,
    remainingBytes: Int,
): BitmapDrawable? {
    if (remainingBytes < 4) return null
    return try {
        val bytes = decodeStaticArticleImage(source) ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val width = options.outWidth
        val height = options.outHeight
        if (!isSupportedArticleImageSize(width, height)) return null
        val (displayedWidth, displayedHeight) = fitArticleImage(width, height, maxWidth, maxHeight)

        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        val longestEdge = maxOf(displayedWidth, displayedHeight).coerceAtMost(1024)
        while (true) {
            val sample = options.inSampleSize
            val sampledWidth = (width.toLong() + sample - 1) / sample
            val sampledHeight = (height.toLong() + sample - 1) / sample
            if (maxOf(sampledWidth, sampledHeight) <= longestEdge &&
                sampledWidth * sampledHeight <= remainingBytes / 4
            ) break
            if (sample >= (1 shl 30)) return null
            options.inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (bitmap.allocationByteCount > remainingBytes) {
            bitmap.recycle()
            return null
        }
        BitmapDrawable(resources, bitmap).apply { setBounds(0, 0, displayedWidth, displayedHeight) }
    } catch (_: OutOfMemoryError) {
        null
    }
}


internal fun fitArticleImage(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Pair<Int, Int> {
    val scale = minOf(1.0, maxWidth.toDouble() / width, maxHeight.toDouble() / height)
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}
