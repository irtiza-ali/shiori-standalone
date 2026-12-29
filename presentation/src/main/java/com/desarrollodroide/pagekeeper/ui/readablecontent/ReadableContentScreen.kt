package com.desarrollodroide.pagekeeper.ui.readablecontent

import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import com.desarrollodroide.pagekeeper.ui.components.CompactScreenHeader
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import android.content.Context
import android.graphics.Rect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import org.koin.compose.koinInject
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.desarrollodroide.data.website.prepareArticleForReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.desarrollodroide.model.Bookmark
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.desarrollodroide.pagekeeper.extensions.shareText

@RequiresApi(Build.VERSION_CODES.N)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadableContentScreen(
    readableContentViewModel: ReadableContentViewModel,
    onBack: () -> Unit,
    bookmarkUrl: String,
    bookmarkId: Int,
    openUrlInBrowser: (String) -> Unit,
    bookmarkTitle: String,
    isRtl: Boolean,
 ) {
    BackHandler { onBack() }

    LaunchedEffect(bookmarkId, bookmarkUrl) {
        readableContentViewModel.load(bookmarkId)
    }

    val context = LocalContext.current
    val offlineArticle = readableContentViewModel.offlineArticle.collectAsState().value
    val bookmark by readableContentViewModel.bookmark.collectAsStateWithLifecycle()
    val savedHtml = offlineArticle?.html
    if (savedHtml != null) {
        bookmark?.takeIf { it.id == bookmarkId }?.let {
            StandaloneArticle(savedHtml, it, isRtl, readableContentViewModel, onBack, openUrlInBrowser)
        }
        return
    }

    val header: @Composable () -> Unit = {
        TopSection(
            title = bookmarkTitle,
            url = bookmarkUrl,
            onClick = { openUrlInBrowser(bookmarkUrl) },
        )
    }
    val offlineControls: @Composable () -> Unit = {
        offlineArticle?.let { article ->
            OfflineArticleControls(
                article = article,
                onDownload = { readableContentViewModel.downloadArticle(bookmarkId) },
            )
        }
    }

    Scaffold(
        topBar = {
            CompactScreenHeader(title = "Offline article", onBack = onBack) {
                IconButton(onClick = { context.shareText(bookmarkUrl) }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share")
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
            ) {
                item { header() }
                item {
                    if (offlineArticle != null) offlineControls()
                    else CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp))
                }
            }

        }
    }
}

@Composable
private fun StandaloneArticle(
    html: String,
    bookmark: Bookmark,
    isRtl: Boolean,
    viewModel: ReadableContentViewModel,
    onBack: () -> Unit,
    openOriginal: (String) -> Unit,
) {
    val preferences = koinInject<SettingsPreferenceDataSource>()
    val fontSize by preferences.readerFontSizeFlow.collectAsStateWithLifecycle<ReaderFontSize?>(initialValue = null)
    val loadedFontSize = fontSize ?: return
    val style by preferences.readerStyleFlow.collectAsStateWithLifecycle(ReaderStyle())
    val articleColors = style.background.readerColors(MaterialTheme.colorScheme)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val bookmarkId = bookmark.id
    val url = bookmark.url
    val contentKey = remember(bookmarkId, html) { Any() }
    val position = rememberSaveable(bookmarkId, html) { floatArrayOf(bookmark.readingProgress) }
    var progress by rememberSaveable(bookmarkId, html) { mutableFloatStateOf(position[0]) }
    var controlsVisible by rememberSaveable(bookmarkId) { mutableStateOf(false) }
    var showTags by rememberSaveable(bookmarkId) { mutableStateOf(false) }
    val search = remember(contentKey) { ReaderSearch() }

    DisposableEffect(bookmarkId, url) {
        onDispose { viewModel.flushReadingPosition(bookmarkId, url) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flushReadingPosition(bookmarkId, url) }

    val onPositionChanged: (Float) -> Unit = {
        position[0] = it
        viewModel.updateReadingPosition(bookmarkId, url, it)
    }
    val onArticleTap: () -> Unit = {
        controlsVisible = !controlsVisible
        if (!controlsVisible) search.updateQuery("")
    }
    Scaffold(
        topBar = {
            Box(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                        .semantics { contentDescription = "Reading progress" },
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        },
        containerColor = articleColors.surface,
    ) { paddingValues ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewport = Modifier.padding(paddingValues).fillMaxSize()
            key(contentKey) {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    NativeArticleText(
                        html, isRtl, loadedFontSize.percent, viewport,
                        onProgress = { progress = it },
                        savedPosition = position,
                        onPositionChanged = onPositionChanged,
                        onArticleTap = onArticleTap,
                        search = search,
                        style = style,
                    )
                } else {
                    val readerHtml by produceState<String?>(null, contentKey) {
                        value = withContext(Dispatchers.Default) { prepareArticleForReading(html, forNativeText = false) }
                    }
                    readerHtml?.let {
                        ArticleWebView(
                            html = it,
                            contentKey = contentKey,
                            initialPosition = position[0],
                            isRtl = isRtl,
                            textZoom = loadedFontSize.percent,
                            modifier = viewport,
                            onProgress = { progress = it },
                            onPositionChanged = onPositionChanged,
                            onArticleTap = onArticleTap,
                            search = search,
                            style = style,
                        )
                    }
                }
            }
            ReaderControls(
                visible = controlsVisible,
                bookmark = bookmark,
                progress = { progress },
                fontSize = loadedFontSize,
                search = search,
                readerStyle = style,
                styleMaxHeight = (maxHeight * 0.52f).coerceIn(100.dp, 420.dp),
                onReaderStyle = { change -> scope.launch { preferences.updateReaderStyle(change) } },
                onFontSize = { size -> scope.launch { preferences.setReaderFontSize(size) } },
                onTags = { showTags = true },
                onBack = onBack,
                onShare = { context.shareText(url) },
                onOpenOriginal = { openOriginal(url) },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }

    if (showTags) {
        val tags by viewModel.libraryTags.collectAsStateWithLifecycle(emptyList())
        val tagError by viewModel.tagError.collectAsStateWithLifecycle()
        ReaderTagsDialog(
            current = bookmark.tags,
            libraryTags = tags,
            hasError = tagError,
            onAdd = { viewModel.addTag(bookmarkId, it) },
            onRemove = { viewModel.removeTag(bookmarkId, it) },
            onClose = { showTags = false },
        )
    }
}

@Composable
private fun ArticleWebView(
    html: String,
    isRtl: Boolean,
    textZoom: Int,
    modifier: Modifier = Modifier,
    onProgress: ((Float) -> Unit)? = null,
    contentKey: Any = remember(html) { Any() },
    initialPosition: Float = 0f,
    search: ReaderSearch,
    onArticleTap: () -> Unit,
    onPositionChanged: (Float) -> Unit,
    style: ReaderStyle,
) {
    val colors = ReaderColors(style.background.readerColors(MaterialTheme.colorScheme))
    val reportProgress by rememberUpdatedState(onProgress)
    val reportPosition by rememberUpdatedState(onPositionChanged)
    val articleTap by rememberUpdatedState(onArticleTap)
    val documentKey = ReaderDocumentKey(contentKey, colors, isRtl, style)
    AndroidView(
        modifier = modifier.fillMaxWidth().clipToBounds(),
        factory = { context ->
            ReaderWebView(context).apply {
                onProgressChanged = { reportProgress?.invoke(it) }
                this.onPositionChanged = { reportPosition(it) }
                this.onArticleTap = { articleTap() }
                setFindListener { active, count, done ->
                    if (done && findQuery == search.query) search.report(active, count)
                }
                search.move = { forward -> findNext(forward) }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        finishArticleLoad()
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        request?.url?.let { url ->
                            if (url.scheme !in listOf("https", "http")) return true
                            context.openUrlInBrowser(url.toString())
                            return true
                        }
                        return false
                    }
                }
                // Offline HTML needs no scripting, network, local files or content providers.
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
            }
        },
        onRelease = { webView ->
            search.move = null
            webView.setFindListener(null)
            webView.onProgressChanged = null
            webView.onPositionChanged = null
            webView.onArticleTap = null
            webView.documentKey = null
            webView.webViewClient = WebViewClient()
            webView.stopLoading()
            webView.destroy()
        },
        update = { webView ->
            webView.setBackgroundColor(colors.surface.toArgb())
            webView.setReaderZoom(textZoom)
            if (webView.documentKey != documentKey) webView.loadArticle(documentKey, html, initialPosition)
            webView.updateFindQuery(search.query)
        },
    )
}

private class ReaderWebView(context: Context) : WebView(context) {
    var onProgressChanged: ((Float) -> Unit)? = null
    var documentKey: ReaderDocumentKey? = null
    var onPositionChanged: ((Float) -> Unit)? = null
    var onArticleTap: (() -> Unit)? = null
    private val tap = ArticleTap(context)
    private var selectionActive = false
    private var articleLoaded = false
    private var reflowing = false
    var findQuery = ""
        private set
    private var restorePosition: Float? = null
    private var loadGeneration = 0L

    fun loadArticle(key: ReaderDocumentKey, html: String, initialPosition: Float) {
        restorePosition = when {
            documentKey == null -> initialPosition.takeIf { it > 0f }
            documentKey?.content !== key.content -> null
            !articleLoaded || reflowing -> restorePosition
            else -> {
                val range = computeVerticalScrollRange() - computeVerticalScrollExtent()
                if (range > 0) (scrollY.toFloat() / range).coerceIn(0f, 1f) else null
            }
        }
        documentKey = key
        articleLoaded = false
        reflowing = false
        loadGeneration++
        val document = buildString(html.length + 2400) {
            append("<!DOCTYPE html><html><head>")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
            append("<style>")
            append(readerCss(key.colors, key.isRtl, key.style))
            append("</style></head><body>")
            append(html)
            append("</body></html>")
        }
        loadDataWithBaseURL(null, document, "text/html", "UTF-8", null)
    }

    fun finishArticleLoad() {
        val generation = loadGeneration
        postVisualStateCallback(generation, object : VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (requestId != loadGeneration || documentKey == null || articleLoaded) return
                restorePosition?.let { position ->
                    val range = (computeVerticalScrollRange() - computeVerticalScrollExtent()).coerceAtLeast(0)
                    scrollTo(0, (range * position).toInt())
                }
                restorePosition = null
                articleLoaded = true
                findArticleText()
                reportProgress()
            }
        })
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        reportProgress()
        val range = computeVerticalScrollRange() - computeVerticalScrollExtent()
        if (articleLoaded && !reflowing && range > 0) {
            onPositionChanged?.invoke((y.toFloat() / range).coerceIn(0f, 1f))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        reportProgress()
    }

    private fun reportProgress() {
        if (articleLoaded && !reflowing && contentHeight > 0 && height > 0) {
            onProgressChanged?.invoke(articleProgress(
                offset = computeVerticalScrollOffset(),
                scrollRange = computeVerticalScrollRange() - computeVerticalScrollExtent(),
                barWidth = width,
            ))
        }
    }

    fun updateFindQuery(query: String) {
        if (query == findQuery) return
        findQuery = query
        if (articleLoaded) findArticleText()
    }

    private fun findArticleText() {
        clearMatches()
        if (findQuery.isNotBlank()) findAllAsync(findQuery)
    }

    fun setReaderZoom(percent: Int) {
        if (settings.textZoom == percent) return
        if (!articleLoaded) {
            settings.textZoom = percent
            return
        }
        val range = computeVerticalScrollRange() - computeVerticalScrollExtent()
        if (!reflowing) {
            restorePosition = if (range > 0) (scrollY.toFloat() / range).coerceIn(0f, 1f) else 0f
        }
        reflowing = true
        settings.textZoom = percent
        val generation = ++loadGeneration
        postVisualStateCallback(generation, object : VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (requestId != loadGeneration || !articleLoaded) return
                val newRange = (computeVerticalScrollRange() - computeVerticalScrollExtent()).coerceAtLeast(0)
                scrollTo(0, (newRange * (restorePosition ?: 0f)).toInt())
                reflowing = false
                restorePosition = null
                reportProgress()
            }
        })
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val tapped = tap.accept(event, selectionActive)
        val handled = super.onTouchEvent(event)
        if (tapped && !selectionActive &&
            hitTestResult.type !in listOf(HitTestResult.SRC_ANCHOR_TYPE, HitTestResult.SRC_IMAGE_ANCHOR_TYPE, HitTestResult.ANCHOR_TYPE)
        ) {
            performClick()
        }
        return handled
    }

    override fun performClick(): Boolean {
        super.performClick()
        val action = onArticleTap ?: return false
        action()
        return true
    }

    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean =
                callback.onCreateActionMode(mode, menu).also { selectionActive = it }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean =
                callback.onPrepareActionMode(mode, menu)

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean =
                callback.onActionItemClicked(mode, item)

            override fun onDestroyActionMode(mode: ActionMode) {
                selectionActive = false
                callback.onDestroyActionMode(mode)
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
                if (callback is ActionMode.Callback2) callback.onGetContentRect(mode, view, outRect)
                else super.onGetContentRect(mode, view, outRect)
            }
        }, type)

}

private data class ReaderDocumentKey(
    val content: Any,
    val colors: ReaderColors,
    val isRtl: Boolean,
    val style: ReaderStyle,
)

private data class ReaderColors(
    val surface: Color,
    val onSurface: Color,
    val primary: Color,
    val onSurfaceVariant: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val surfaceContainerHigh: Color,
    val outlineVariant: Color,
) {
    constructor(colors: ColorScheme) : this(
        colors.surface, colors.onSurface, colors.primary, colors.onSurfaceVariant,
        colors.tertiaryContainer, colors.onTertiaryContainer, colors.surfaceContainerHigh, colors.outlineVariant,
    )
}

private fun readerCss(colors: ReaderColors, isRtl: Boolean, style: ReaderStyle): String = """
    html, body { margin: 0; padding: 0; }
    body {
        background: ${colors.surface.hex()};
        color: ${colors.onSurface.hex()};
        font-family: ${style.typeface.cssStack};
        font-size: 18px;
            box-sizing: border-box;
            max-width: 46rem;
            margin-inline: auto;
            padding: 12px ${style.sideMargin}px;
            line-height: ${style.lineHeight};
        direction: ${if (isRtl) "rtl" else "ltr"};
        text-align: ${if (isRtl) "right" else "left"};
        overflow-wrap: break-word;
    }
    a { color: ${colors.primary.hex()}; text-decoration-thickness: 2px; }
    img, video { max-width: 100%; height: auto; }
    figure { margin: 24px 0; }
    figcaption { font-family: sans-serif; font-size: 14px; color: ${colors.onSurfaceVariant.hex()}; }
        main, article, section { display: block; }
        img { display: ${if (style.showImages) "block" else "none"}; margin: 0.8em auto; }
        p { margin: 0 0 ${style.paragraphGap}em; }
        h1, h2, h3, h4, h5, h6 { font-weight: 700; line-height: 1.25; margin: 1em 0 0.35em; }
        h1, h2, h3, h4, h5 { letter-spacing: -0.01em; }
        h1 { font-size: 1.5em; }
        h2 { font-size: 1.35em; }
        h3, h4, h5, h6 { font-size: 1.15em; }
    blockquote {
        margin: 24px 0;
        padding: 16px 20px;
        border-radius: 24px;
        background: ${colors.tertiaryContainer.hex()};
        color: ${colors.onTertiaryContainer.hex()};
        font-family: sans-serif;
        font-weight: 700;
        line-height: 1.45;
    }
    code, pre {
        font-family: monospace;
        background: ${colors.surfaceContainerHigh.hex()};
        border-radius: 8px;
    }
    code { padding: 2px 6px; }
    pre { padding: 16px; border-radius: 16px; overflow-x: auto; }
    hr { border: 0; height: 2px; background: ${colors.outlineVariant.hex()}; margin: 32px 0; }
""".trimIndent()

private fun Color.hex(): String = String.format("#%06X", 0xFFFFFF and toArgb())
