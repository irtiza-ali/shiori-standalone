package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.ui.components.CompactScreenHeader
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import com.desarrollodroide.pagekeeper.R
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import kotlinx.coroutines.launch
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.data.repository.BookmarkAnnotations
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import com.desarrollodroide.pagekeeper.extensions.findActivity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.desarrollodroide.pagekeeper.extensions.shareText
import com.desarrollodroide.pagekeeper.extensions.isRTLText
import com.desarrollodroide.pagekeeper.ui.feed.item.hostOf

@RequiresApi(Build.VERSION_CODES.N)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadableContentScreen(
    readableContentViewModel: ReadableContentViewModel,
    onBack: () -> Unit,
    bookmarkId: Int,
    openUrlInBrowser: (String) -> Unit,
    openAnnotations: Boolean = false,
) {
    LaunchedEffect(bookmarkId) {
        readableContentViewModel.load(bookmarkId)
    }

    val context = LocalContext.current
    val downloadError by readableContentViewModel.downloadError.collectAsStateWithLifecycle()
    LaunchedEffect(downloadError) {
        if (downloadError) {
            Toast.makeText(context, R.string.offline_queue_failed, Toast.LENGTH_SHORT).show()
            readableContentViewModel.clearDownloadError()
        }
    }

    val offlineArticle = readableContentViewModel.offlineArticle.collectAsState().value
    val bookmark by readableContentViewModel.bookmark.collectAsStateWithLifecycle()
    val bookmarkLoaded by readableContentViewModel.bookmarkLoaded.collectAsStateWithLifecycle()
    val current = bookmark?.takeIf { it.id == bookmarkId }
    val savedHtml = offlineArticle?.html
    val preferences = koinInject<SettingsPreferenceDataSource>()
    val fontSize by preferences.readerFontSizeFlow.collectAsStateWithLifecycle<ReaderFontSize?>(initialValue = null)
    val loadedFontSize = fontSize

    if (bookmarkLoaded && current == null) {
        CompactScreenHeader(title = stringResource(R.string.bookmark_unavailable), onBack = onBack)
        return
    }

    if (current == null || offlineArticle == null || ((savedHtml != null || openAnnotations) && loadedFontSize == null)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp))
        }
        return
    }

    val bookmarkUrl = current.url
    val header: @Composable () -> Unit = {
        TopSection(
            title = current.title,
            url = bookmarkUrl,
            onClick = { openUrlInBrowser(bookmarkUrl) },
        )
    }
    val offlineControls: @Composable () -> Unit = {
        OfflineArticleControls(
            article = offlineArticle,
            onDownload = { readableContentViewModel.downloadArticle(bookmarkId) },
        )
    }

    if ((savedHtml != null || openAnnotations) && loadedFontSize != null) {
        val isRtl = current.title.isRTLText() || current.excerpt.isRTLText()
        StandaloneArticle(
            savedHtml, current, isRtl, loadedFontSize, preferences, readableContentViewModel, onBack, openUrlInBrowser,
            openAnnotations = openAnnotations,
            unavailableContent = {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    item { header() }
                    item { offlineControls() }
                }
            },
        )
        return
    }

    Scaffold(
        topBar = {
            CompactScreenHeader(title = stringResource(R.string.offline_article), onBack = onBack) {
                IconButton(onClick = { context.shareText(bookmarkUrl) }) {
                    Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share))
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
                item { offlineControls() }
            }

        }
    }
}

@Composable
private fun StandaloneArticle(
    html: String?,
    bookmark: Bookmark,
    isRtl: Boolean,
    loadedFontSize: ReaderFontSize,
    preferences: SettingsPreferenceDataSource,
    viewModel: ReadableContentViewModel,
    onBack: () -> Unit,
    openOriginal: (String) -> Unit,
    openAnnotations: Boolean,
    unavailableContent: @Composable () -> Unit,
) {
    val style by preferences.readerStyleFlow.collectAsStateWithLifecycle(ReaderStyle())
    val articleColors = style.background.readerColors(MaterialTheme.colorScheme)
    if (html != null) ReaderSystemBars(articleColors.surface)
    val progressLabel = stringResource(R.string.reader_progress)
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
    val annotationRepository = koinInject<BookmarkAnnotations>()
    val annotationFlow = remember(annotationRepository, bookmarkId) { annotationRepository.observe(bookmarkId) }
    val annotations by annotationFlow.collectAsStateWithLifecycle(emptyList())
    val navigation = remember(contentKey) { ArticleAnnotationNavigation() }
    val keyboard = LocalSoftwareKeyboardController.current
    var showAnnotations by rememberSaveable(bookmarkId) { mutableStateOf(openAnnotations) }
    var highlightId by rememberSaveable(bookmarkId) { mutableStateOf<Long?>(null) }
    var editingNote by rememberSaveable(bookmarkId) { mutableStateOf<Long?>(null) }
    var noteDraft by rememberSaveable(bookmarkId) { mutableStateOf("") }
    val activeHighlight = annotations.firstOrNull { it.id == highlightId }
    val noteAnnotation = annotations.firstOrNull { it.id == editingNote }
    val noteCardOpen = editingNote == 0L || noteAnnotation != null
    var savingNote by remember { mutableStateOf(false) }

    fun annotationAction(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, R.string.reader_save_annotation_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun copyText(text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(bookmark.title, text))
    }

    fun openNote(id: Long, note: String? = null) {
        noteDraft = note.orEmpty()
        editingNote = id
    }

    fun closeNote() {
        keyboard?.hide()
        editingNote = null
        noteDraft = ""
    }

    fun changeColor(id: Long, color: HighlightColor) = annotationAction {
        annotationRepository.update(id, bookmarkId, changeColor = color)
        preferences.setLastHighlightColor(color)
    }

    BackHandler(enabled = editingNote != null || activeHighlight != null) {
        if (editingNote != null) closeNote() else highlightId = null
    }

    DisposableEffect(bookmarkId, url) {
        onDispose { viewModel.flushReadingPosition(bookmarkId, url) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flushReadingPosition(bookmarkId, url) }

    val onPositionChanged: (Float) -> Unit = {
        position[0] = it
        viewModel.updateReadingPosition(bookmarkId, url, it)
    }
    val onArticleTap: () -> Unit = {
        when {
            noteCardOpen -> Unit
            activeHighlight != null -> highlightId = null
            else -> {
                controlsVisible = !controlsVisible
                if (!controlsVisible) search.updateQuery("")
            }
        }
    }
    Scaffold(
        topBar = {
            if (html == null) {
                CompactScreenHeader(title = stringResource(R.string.reader_annotations), onBack = onBack) {
                    androidx.compose.material3.TextButton(onClick = { showAnnotations = true }) {
                        androidx.compose.material3.Text(stringResource(R.string.reader_annotations))
                    }
                }
            } else Box(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = articleColors.primary,
                    trackColor = articleColors.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                        .semantics { contentDescription = progressLabel },
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        },
        containerColor = articleColors.surface,
    ) { paddingValues ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewport = Modifier.padding(paddingValues).fillMaxSize()
            if (html == null) {
                Box(viewport) { unavailableContent() }
            } else key(contentKey) {
                val details = listOfNotNull(
                    hostOf(url).takeIf(String::isNotBlank),
                    bookmark.author.takeIf(String::isNotBlank),
                    readingTimeLabel(bookmark.wordCount, 0f),
                ).joinToString(" · ")
                NativeArticleText(
                    html, isRtl, loadedFontSize.percent, viewport,
                    heading = ReaderHeading(bookmark.title.ifBlank { hostOf(url) }, details),
                    onProgress = { progress = it },
                    savedPosition = position,
                    onPositionChanged = onPositionChanged,
                    onArticleTap = onArticleTap,
                    search = search,
                    style = style,
                    annotations = annotations,
                    navigation = navigation,
                    onHighlightTap = { id ->
                        if (!noteCardOpen) {
                            controlsVisible = false
                            search.updateQuery("")
                            highlightId = id
                        }
                    },
                    onSelection = { selection, editNote ->
                        annotationAction {
                            val color = preferences.lastHighlightColor.first()
                            val id = annotationRepository.create(
                                BookmarkAnnotation(
                                    bookmarkId = bookmarkId, startOffset = selection.start, endOffset = selection.end,
                                    quote = selection.quote, prefixContext = selection.prefix,
                                    suffixContext = selection.suffix, color = color,
                                ),
                                url, html,
                            )
                            controlsVisible = false
                            search.updateQuery("")
                            highlightId = id
                            if (editNote) openNote(id)
                        }
                    },
                )
            }
            if (html != null) ReaderControls(
                visible = controlsVisible && activeHighlight == null && !noteCardOpen && !showAnnotations,
                bookmark = bookmark,
                progress = { progress },
                fontSize = loadedFontSize,
                search = search,
                readerStyle = style,
                styleMaxHeight = (maxHeight * 0.52f).coerceIn(100.dp, 420.dp),
                onReaderStyle = { change -> scope.launch { preferences.updateReaderStyle(change) } },
                onFontSize = { size -> scope.launch { preferences.setReaderFontSize(size) } },
                onTags = { showTags = true },
                onDismiss = { controlsVisible = false },
                onShare = { context.shareText(url) },
                onOpenOriginal = { openOriginal(url) },
                annotationCount = annotations.size,
                onAnnotations = {
                    search.updateQuery("")
                    showAnnotations = true
                },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
            if (activeHighlight != null && !noteCardOpen) {
                HighlightPill(
                    annotation = activeHighlight,
                    articleSurface = articleColors.surface,
                    background = style.background,
                    onColor = { changeColor(activeHighlight.id, it) },
                    onEdit = { openNote(activeHighlight.id, activeHighlight.note) },
                    onCopy = { copyText(activeHighlight.quote.orEmpty()) },
                    onRemove = {
                        annotationAction {
                            annotationRepository.delete(activeHighlight.id, bookmarkId)
                            highlightId = null
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp),
                )
            }
            AnimatedVisibility(
                visible = noteCardOpen,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding(),
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                AnnotationNoteCard(
                    annotation = noteAnnotation,
                    draft = noteDraft,
                    onDraftChange = { noteDraft = it },
                    articleSurface = articleColors.surface,
                    background = style.background,
                    maxHeight = (maxHeight * 0.62f).coerceIn(180.dp, 420.dp),
                    onColor = { color -> noteAnnotation?.let { changeColor(it.id, color) } },
                    saving = savingNote,
                    onSave = { note ->
                        if (!savingNote) {
                            savingNote = true
                            annotationAction {
                                try {
                                    if (noteAnnotation == null) {
                                        annotationRepository.create(BookmarkAnnotation(bookmarkId = bookmarkId, note = note), url, html)
                                    } else annotationRepository.update(noteAnnotation.id, bookmarkId, note = note)
                                    closeNote()
                                } finally {
                                    savingNote = false
                                }
                            }
                        }
                    },
                    onRemoveNote = {
                        noteAnnotation?.let { existing ->
                            annotationAction {
                                if (existing.isHighlight) annotationRepository.update(existing.id, bookmarkId, note = null)
                                else annotationRepository.delete(existing.id, bookmarkId)
                                closeNote()
                            }
                        }
                    },
                    onClose = ::closeNote,
                )
            }
        }
    }

    if (showAnnotations) {
        ArticleAnnotationsSheet(
            annotations = annotations,
            articleSurface = articleColors.surface,
            background = style.background,
            onClose = { showAnnotations = false },
            onNewNote = {
                showAnnotations = false
                highlightId = null
                openNote(0L)
            },
            onShare = { context.shareText(annotationMarkdown(bookmark.title, url, annotations)) },
            onCopy = { copyText(annotationMarkdown(bookmark.title, url, annotations)) },
            onJump = { id ->
                if (navigation.jump?.invoke(id) == true) {
                    showAnnotations = false
                    controlsVisible = false
                    highlightId = id
                } else {
                    Toast.makeText(context, R.string.reader_passage_unavailable, Toast.LENGTH_SHORT).show()
                }
            },
            onEdit = { id ->
                showAnnotations = false
                highlightId = annotations.firstOrNull { it.id == id && it.isHighlight }?.id
                openNote(id, annotations.firstOrNull { it.id == id }?.note)
            },
            onDelete = { id -> annotationAction { annotationRepository.delete(id, bookmarkId) } },
        )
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
private fun ReaderSystemBars(background: Color) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = view.context.findActivity()?.window ?: return
    val darkIcons = background.luminance() > 0.179f
    DisposableEffect(window, view, darkIcons) {
        val controller = WindowCompat.getInsetsController(window, view)
        val previousStatus = controller.isAppearanceLightStatusBars
        val previousNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
        onDispose {
            controller.isAppearanceLightStatusBars = previousStatus
            controller.isAppearanceLightNavigationBars = previousNavigation
        }
    }
}
