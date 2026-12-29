package com.desarrollodroide.pagekeeper.ui.readablecontent

import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import com.desarrollodroide.pagekeeper.ui.components.CompactScreenHeader
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import android.content.Context
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import org.koin.compose.koinInject
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.desarrollodroide.data.website.prepareArticleForReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
    bookmarkDate: String,
    bookmarkTitle: String,
    isRtl: Boolean,
 ) {
    BackHandler { onBack() }

    LaunchedEffect(bookmarkId, bookmarkUrl) {
        readableContentViewModel.load(bookmarkId)
    }

    val context = LocalContext.current
    val offlineArticle = readableContentViewModel.offlineArticle.collectAsState().value
    val savedHtml = offlineArticle?.html
    if (savedHtml != null) {
        StandaloneArticle(savedHtml, bookmarkId, isRtl)
        return
    }

    val header: @Composable () -> Unit = {
        TopSection(
            title = bookmarkTitle,
            date = bookmarkDate,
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
    bookmarkId: Int,
    isRtl: Boolean,
) {
    val preferences = koinInject<SettingsPreferenceDataSource>()
    val fontSize by preferences.readerFontSizeFlow.collectAsStateWithLifecycle<ReaderFontSize?>(initialValue = null)
    val loadedFontSize = fontSize ?: return
    val contentKey = remember(bookmarkId, html) { Any() }
    var progress by rememberSaveable(bookmarkId, contentKey) { mutableFloatStateOf(0f) }
    Scaffold(
        topBar = {
            Box(
                Modifier.windowInsetsPadding(
                    WindowInsets.statusBars
                )
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                        .semantics { contentDescription = "Reading progress" },
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { paddingValues ->
        val viewport = Modifier.padding(paddingValues).fillMaxSize()
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            val position = rememberSaveable(bookmarkId, contentKey) { floatArrayOf(0f) }
            key(contentKey) {
                NativeArticleText(
                    html, isRtl, loadedFontSize.percent, viewport,
                    onProgress = { progress = it }, savedPosition = position,
                )
            }
        } else {
            val initialPosition = remember(contentKey) { progress }
            key(contentKey) {
                val readerHtml by produceState<String?>(null, contentKey) {
                    value = withContext(Dispatchers.Default) { prepareArticleForReading(html, forNativeText = false) }
                }
                readerHtml?.let {
                    ArticleWebView(
                        html = it,
                        contentKey = contentKey,
                        initialPosition = initialPosition,
                        isRtl = isRtl,
                        textZoom = loadedFontSize.percent,
                        modifier = viewport,
                        onProgress = { progress = it },
                    )
                }
            }
        }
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
) {
    val colors = ReaderColors(MaterialTheme.colorScheme)
    val reportProgress by rememberUpdatedState(onProgress)
    val documentKey = ReaderDocumentKey(contentKey, colors, isRtl)
    AndroidView(
        modifier = modifier.fillMaxWidth().clipToBounds(),
        factory = { context ->
            ReaderWebView(context).apply {
                onProgressChanged = { reportProgress?.invoke(it) }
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
                // This renders HTML that came from the server, over cleartext in most self hosted
                // setups. Reading an article needs no scripting, no local file access and no
                // content providers, so none of them are enabled.
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
            }
        },
        onRelease = { webView ->
            webView.onProgressChanged = null
            webView.documentKey = null
            webView.webViewClient = WebViewClient()
            webView.stopLoading()
            webView.destroy()
        },
        update = { webView ->
            webView.setBackgroundColor(colors.surface.toArgb())
            webView.settings.textZoom = textZoom
            if (webView.documentKey != documentKey) webView.loadArticle(documentKey, html, initialPosition)
        },
    )
}

private class ReaderWebView(context: Context) : WebView(context) {
    var onProgressChanged: ((Float) -> Unit)? = null
    var documentKey: ReaderDocumentKey? = null
    private var articleLoaded = false
    private var restorePosition: Float? = null
    private var loadGeneration = 0L

    fun loadArticle(key: ReaderDocumentKey, html: String, initialPosition: Float) {
        restorePosition = when {
            documentKey == null -> initialPosition.takeIf { it > 0f }
            documentKey?.content !== key.content -> null
            !articleLoaded -> restorePosition
            else -> {
                val range = computeVerticalScrollRange() - computeVerticalScrollExtent()
                if (range > 0) (scrollY.toFloat() / range).coerceIn(0f, 1f) else null
            }
        }
        documentKey = key
        articleLoaded = false
        loadGeneration++
        val document = buildString(html.length + 2400) {
            append("<!DOCTYPE html><html><head>")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
            append("<style>")
            append(readerCss(key.colors, key.isRtl))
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
                reportProgress()
            }
        })
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        reportProgress()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        reportProgress()
    }

    fun reportProgress() {
        if (articleLoaded && contentHeight > 0 && height > 0) {
            onProgressChanged?.invoke(articleProgress(
                offset = computeVerticalScrollOffset(),
                scrollRange = computeVerticalScrollRange() - computeVerticalScrollExtent(),
                barWidth = width,
            ))
        }
    }
}

private data class ReaderDocumentKey(val content: Any, val colors: ReaderColors, val isRtl: Boolean)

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

private fun readerCss(colors: ReaderColors, isRtl: Boolean): String = """
    html, body { margin: 0; padding: 0; }
    body {
        background: ${colors.surface.hex()};
        color: ${colors.onSurface.hex()};
        font-family: Georgia, 'Noto Serif', serif;
        font-size: 18px;
            box-sizing: border-box;
            max-width: 46rem;
            margin-inline: auto;
            padding: 12px 20px;
            line-height: 1.5;
        direction: ${if (isRtl) "rtl" else "ltr"};
        text-align: ${if (isRtl) "right" else "left"};
        overflow-wrap: break-word;
    }
    a { color: ${colors.primary.hex()}; text-decoration-thickness: 2px; }
    img, video { max-width: 100%; height: auto; }
    figure { margin: 24px 0; }
    figcaption { font-family: sans-serif; font-size: 14px; color: ${colors.onSurfaceVariant.hex()}; }
        main, article, section { display: block; }
        img { display: block; margin: 0.8em auto; }
        p { margin: 0 0 0.9em; }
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
