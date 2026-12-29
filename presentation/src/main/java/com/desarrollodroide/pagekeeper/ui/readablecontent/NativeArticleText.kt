package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.text.style.ImageSpan
import android.text.SpannableString
import android.text.Spanned
import android.text.Spannable
import android.text.method.ArrowKeyMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.LineHeightSpan
import android.view.MotionEvent
import android.text.style.URLSpan
import android.view.View
import android.view.ViewOutlineProvider
import android.util.TypedValue
import android.widget.ScrollView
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
import androidx.compose.runtime.withFrameNanos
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
    onPositionChanged: (Float) -> Unit = {},
    onArticleTap: () -> Unit = {},
    search: ReaderSearch = remember { ReaderSearch() },
    style: ReaderStyle = ReaderStyle(),
    annotations: List<BookmarkAnnotation> = emptyList(),
    navigation: ArticleAnnotationNavigation = remember { ArticleAnnotationNavigation() },
    onSelection: (ArticleSelection, Boolean) -> Unit = { _, _ -> },
    onHighlightTap: (Long) -> Unit = {},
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
    val article by produceState<Spanned?>(null, html, style.showImages, style.paragraphGap) {
        value = withContext(Dispatchers.Default) {
            formatArticleText(
                prepareArticleForReading(html, forNativeText = true, showImages = style.showImages),
                style.paragraphGap,
            )
        }
    }
    val images by produceState<ArticleImageBatch?>(null, article, imageWidth, maxImageHeight, resources) {
        val content = article ?: return@produceState
        if (imageWidth <= 0 || !style.showImages) return@produceState
        val sources = content.getSpans(0, content.length, ImageSpan::class.java)
        if (sources.isEmpty()) return@produceState
        // Let the article paint before decoding bitmaps. These replace spans at the same offsets.
        withFrameNanos { }
        value = withContext(Dispatchers.Default) {
            var bytesLeft = 12 * 1024 * 1024
            val decoded = sources.mapNotNull { span ->
                ensureActive()
                val bitmap = articleDrawable(span.source ?: return@mapNotNull null, resources, imageWidth, maxImageHeight, bytesLeft)
                    ?: return@mapNotNull null
                bytesLeft -= bitmap.bitmap.allocationByteCount
                ArticleImage(span, bitmap)
            }
            ArticleImageBatch(content, decoded)
        }
    }
    val anchors by produceState<Pair<Spanned, List<AnchoredAnnotation>>?>(
        null, article, annotations, style.background, colors.surface,
    ) {
        val content = article ?: return@produceState
        if (annotations.none { it.isHighlight }) {
            value = content to emptyList()
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val text = content.toString()
            content to annotations.mapNotNull { annotation ->
                val color = annotation.color ?: return@mapNotNull null
                val range = annotationRange(text, annotation) ?: return@mapNotNull null
                AnchoredAnnotation(annotation, range, color.ink(colors.surface, style.background))
            }
        }
    }
    val query = search.query
    val matches by produceState<NativeMatches?>(null, article, query) {
        value = null
        val text = article ?: return@produceState
        if (query.isNotBlank()) {
            value = withContext(Dispatchers.Default) { NativeMatches(text, query, articleMatches(text.toString(), query)) }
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
                    context, textView, savedPosition,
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
                                scrollTo(0, textView.totalPaddingTop + layout.getLineTop(layout.getLineForOffset(offset)) - height / 4)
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
                val textView = scrollView.getChildAt(0) as NativeArticleHighlights
                if (textView.textSize != textSizePx) {
                    textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
                }
                if (textView.typeface != typeface) textView.typeface = typeface
                if (textView.lineSpacingMultiplier != style.lineHeight) textView.setLineSpacing(0f, style.lineHeight)
                textView.setTextColor(colors.onSurface.toArgb())
                textView.setLinkTextColor(colors.primary.toArgb())
                textView.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
                textView.textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                if (textView.tag !== article) {
                    textView.tag = article
                    textView.setText(article, TextView.BufferType.SPANNABLE)
                }
                scrollView.applyImages(images?.takeIf { it.article === article })
                textView.applyHighlights(anchors?.takeIf { it.first === article }?.second.orEmpty())
                val finder = scrollView.getTag(com.desarrollodroide.pagekeeper.R.id.article_finder) as NativeArticleFind
                finder.update(
                    matches?.takeIf { it.article === article && it.query == query },
                    colors.secondaryContainer.toArgb(), colors.onSecondaryContainer.toArgb(),
                    colors.primary.toArgb(), colors.onPrimary.toArgb(),
                )
            },
        )
        if (article == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp))
        }
    }
}

private data class ArticleImage(val placeholder: ImageSpan, val drawable: BitmapDrawable)
private data class ArticleImageBatch(val article: Spanned, val images: List<ArticleImage>)

// Created by AndroidView with the reader callbacks and text view.
@SuppressLint("ViewConstructor")
private class ArticleScrollView(
    context: Context,
    private val textView: TextView,
    private val savedPosition: FloatArray,
    private val onProgress: (Float) -> Unit,
    private val onPositionChanged: (Float) -> Unit,
) : ScrollView(context) {
    private var layingOut = false
    private var scrolledArticle = false
    private var imageAnchor: Pair<Int, Int>? = null
    private var appliedImages: ArticleImageBatch? = null
    private val installedSpans = mutableListOf<ImageSpan>()

    init {
        outlineProvider = ViewOutlineProvider.BOUNDS
        clipToOutline = true
        isVerticalScrollBarEnabled = false
        isFillViewport = true
        addView(textView)
    }

    fun applyImages(batch: ArticleImageBatch?) {
        if (batch == null || batch === appliedImages) return
        val text = textView.text as? Spannable ?: return
        if (batch.images.isEmpty()) return
        if (scrolledArticle || appliedImages != null) {
            textView.layout?.let { layout ->
                val top = scrollY - textView.totalPaddingTop
                val line = layout.getLineForVertical(top)
                imageAnchor = layout.getLineStart(line) to (top - layout.getLineTop(line))
            }
        }
        installedSpans.forEach(text::removeSpan)
        installedSpans.clear()
        for ((placeholder, drawable) in batch.images) {
            val start = batch.article.getSpanStart(placeholder)
            val end = batch.article.getSpanEnd(placeholder)
            if (start < 0 || end > text.length) continue
            text.removeSpan(placeholder)
            val span = ImageSpan(drawable, placeholder.source.orEmpty())
            text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            installedSpans += span
        }
        appliedImages = batch
        requestLayout()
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
                textView.totalPaddingTop + layout.getLineTop(line) + offset
            } else {
                (position * (textView.height - height).coerceAtLeast(0)).roundToInt()
            }
            imageAnchor = null
            scrollTo(0, target)
        }
        layingOut = false
        reportProgress()
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        reportProgress()
        if (!layingOut && textView.tag != null && textView.height > height) {
            scrolledArticle = true
            onPositionChanged(savedPosition[0])
        }
    }

    private fun reportProgress() {
        if (layingOut || textView.tag == null || height == 0 || width == 0) return
        val range = textView.height - height
        if (range > 0) savedPosition[0] = (scrollY.toFloat() / range).coerceIn(0f, 1f)
        onProgress(articleProgress(scrollY, range, width))
    }
}

private fun formatArticleText(html: String, paragraphGap: Float): Spanned {
    val flags = HtmlCompat.FROM_HTML_MODE_COMPACT
    val parsed = HtmlCompat.fromHtml(
        html,
        flags,
        { ColorDrawable(android.graphics.Color.TRANSPARENT).apply { setBounds(0, 0, 0, 0) } },
        null,
    )
    return (parsed as? Spannable ?: SpannableString(parsed)).apply {
        // Add space after the last line of each text block without expanding wrapped lines.
        var hasImage = false
        for (index in 0 until length - 1) {
            if (this[index] == '\uFFFC') hasImage = true
            if (this[index] != '\n') continue
            if (!hasImage && index > 0 && this[index - 1] != '\n') {
                val paragraphEnd = index + 1
                val gap = LineHeightSpan { _, _, end, _, _, metrics ->
                    if (end == paragraphEnd) {
                        val extra = ((metrics.descent - metrics.ascent) * paragraphGap).roundToInt()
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
    private val scrollView: ScrollView,
    private val textView: TextView,
    private val search: ReaderSearch,
) {
    private var result: NativeMatches? = null
    private var buffer: Spannable? = null
    private var colors = emptyList<Int>()
    private var active = 0
    private val highlights = mutableListOf<Pair<BackgroundColorSpan, ForegroundColorSpan>>()

    fun update(matches: NativeMatches?, background: Int, foreground: Int, activeBackground: Int, activeForeground: Int) {
        val text = textView.text as? Spannable
        val palette = listOf(background, foreground, activeBackground, activeForeground)
        if (result === matches && buffer === text && colors == palette) return
        val sameMatches = result === matches && buffer === text
        buffer?.let { previous ->
            highlights.forEach { (bg, fg) ->
                previous.removeSpan(bg)
                previous.removeSpan(fg)
            }
        }
        highlights.clear()
        if (!sameMatches) active = 0
        buffer = text
        result = matches
        colors = palette
        val count = matches?.ranges?.size ?: 0
        repeat(count) { index ->
            highlights += highlight(index)
        }
        search.report(active, count)
        if (!sameMatches && count > 0) scrollToMatch()
    }

    fun move(forward: Boolean) {
        val count = result?.ranges?.size ?: return
        if (count < 2) return
        val previous = active
        active = (active + if (forward) 1 else count - 1) % count
        replaceHighlight(previous)
        replaceHighlight(active)
        search.report(active, count)
        scrollToMatch()
    }

    private fun highlight(index: Int): Pair<BackgroundColorSpan, ForegroundColorSpan> {
        val base = if (index == active) 2 else 0
        val background = BackgroundColorSpan(colors[base])
        val foreground = ForegroundColorSpan(colors[base + 1])
        val range = requireNotNull(result).ranges[index]
        buffer?.setSpan(background, range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        buffer?.setSpan(foreground, range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return background to foreground
    }

    private fun replaceHighlight(index: Int) {
        val (background, foreground) = highlights[index]
        buffer?.removeSpan(background)
        buffer?.removeSpan(foreground)
        highlights[index] = highlight(index)
    }

    private fun scrollToMatch() {
        val current = result ?: return
        textView.doOnLayout {
            if (result !== current) return@doOnLayout
            val layout = textView.layout ?: return@doOnLayout
            val line = layout.getLineForOffset(current.ranges[active].first)
            scrollView.scrollTo(0, textView.totalPaddingTop + layout.getLineTop(line) - scrollView.height / 4)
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
