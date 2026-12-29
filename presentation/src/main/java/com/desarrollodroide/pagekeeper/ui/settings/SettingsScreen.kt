package com.desarrollodroide.pagekeeper.ui.settings

import com.desarrollodroide.pagekeeper.R
import com.desarrollodroide.pagekeeper.ui.components.CompactScreenHeader
import androidx.compose.ui.text.style.TextAlign
import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.DialogConfirmButton
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog
import com.desarrollodroide.pagekeeper.ui.components.DialogTone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.toShape
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.data.helpers.SHIORI_STANDALONE_GITHUB_URL
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import com.desarrollodroide.pagekeeper.ui.components.ErrorDialog
import com.desarrollodroide.pagekeeper.ui.components.InfiniteProgressDialog
import com.desarrollodroide.pagekeeper.ui.components.UiState
import com.desarrollodroide.pagekeeper.ui.components.ContentMaxWidth
import kotlinx.coroutines.flow.MutableStateFlow
import com.desarrollodroide.pagekeeper.BuildConfig
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsScreen(
    settingsViewModel: SettingsViewModel,
    backupViewModel: LibraryBackupViewModel,
    onNavigateToTermsOfUse: () -> Unit,
    onNavigateToPrivacyPolicy: () -> Unit,
    onNavigateToSourceCode: () -> Unit,
    onNavigateToTags: () -> Unit,
    onBack: () -> Unit
) {
    val tagsUiState by settingsViewModel.tagsState.collectAsStateWithLifecycle()
    val tagToHide by settingsViewModel.tagToHide.collectAsStateWithLifecycle()
    val compactView by settingsViewModel.compactView.collectAsStateWithLifecycle()
    val autoAddBookmark by settingsViewModel.autoAddBookmark.collectAsStateWithLifecycle()

    val autoDownloadArticles = settingsViewModel.autoDownloadArticles?.collectAsStateWithLifecycle()?.value
    val readerFontSize = settingsViewModel.readerFontSize?.collectAsStateWithLifecycle()?.value
    val offlineArticleBytes = settingsViewModel.offlineArticleBytes?.collectAsStateWithLifecycle()?.value
    val thumbnailBytes = settingsViewModel.thumbnailBytes?.collectAsStateWithLifecycle()?.value
    val storageMessage by settingsViewModel.storageMessage.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    val storageMessageText = storageMessage?.let { stringResource(it) }
    LaunchedEffect(storageMessage, storageMessageText) {
        if (storageMessageText != null) {
            snackbarHost.showSnackbar(storageMessageText)
            settingsViewModel.dismissStorageMessage()
        }
    }
    LaunchedEffect(settingsViewModel) { settingsViewModel.refreshCacheSize() }
    val backupActions = backupViewModel.let {
        rememberLibraryBackupActions(it, onReplacement = settingsViewModel::refreshBackupAppearance)
    }

    Scaffold(
        topBar = { CompactScreenHeader(title = stringResource(R.string.settings_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHost) },
        containerColor = MaterialTheme.colorScheme.surface
    ) { paddingValues ->

        Box(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            SettingsContent(
                tagsUiState = tagsUiState,
                themeMode = settingsViewModel.themeMode,
                onThemeChange = settingsViewModel::setThemeMode,
                onDynamicColorsChange = settingsViewModel::setUseDynamicColors,
                compactView = compactView,
                onCompactViewChanged = { isCompact ->
                    settingsViewModel.setCompactView(isCompact)
                },
                autoAddBookmark = autoAddBookmark,
                onAutoAddBookmarkChanged = { isAuto ->
                    settingsViewModel.setAutoAddBookmark(isAuto)
                },
                onNavigateToTermsOfUse = onNavigateToTermsOfUse,
                onNavigateToPrivacyPolicy = onNavigateToPrivacyPolicy,
                onNavigateToSourceCode = onNavigateToSourceCode,
                onNavigateToTags = onNavigateToTags,
                useDynamicColors = settingsViewModel.useDynamicColors,
                onHideTagChanged = settingsViewModel::setHideTag,
                hideTag = tagToHide,
                cacheSize = settingsViewModel.cacheSize,
                onClearCache = settingsViewModel::clearImageCache,
                autoDownloadArticles = autoDownloadArticles,
                onAutoDownloadArticlesChanged = settingsViewModel::setAutoDownloadArticles,
                readerFontSize = readerFontSize,
                onReaderFontSizeChange = settingsViewModel::setReaderFontSize,
                offlineArticleBytes = offlineArticleBytes,
                thumbnailBytes = thumbnailBytes,
                onClearArticles = settingsViewModel::clearOfflineArticles,
                onLibraryMaintenance = settingsViewModel::queueLibraryMaintenance,
                backupActions = backupActions,
            )
        }
    }
}

@Composable
private fun SettingsContent(
    autoAddBookmark: Boolean?,
    onAutoAddBookmarkChanged: (Boolean) -> Unit,
    compactView: Boolean?,
    onCompactViewChanged: (Boolean) -> Unit,
    onNavigateToSourceCode: () -> Unit,
    onNavigateToTermsOfUse: () -> Unit,
    onNavigateToPrivacyPolicy: () -> Unit,
    onNavigateToTags: () -> Unit,
    themeMode: State<ThemeMode>,
    onThemeChange: (ThemeMode) -> Unit = {},
    onDynamicColorsChange: (Boolean) -> Unit = {},
    useDynamicColors: State<Boolean>,
    tagsUiState: UiState<List<Tag>>,
    onHideTagChanged: (Tag?) -> Unit,
    hideTag: Tag?,
    cacheSize: StateFlow<String>,
    onClearCache: () -> Unit,
    autoDownloadArticles: Boolean? = null,
    onAutoDownloadArticlesChanged: (Boolean) -> Unit = {},
    readerFontSize: ReaderFontSize? = null,
    onReaderFontSizeChange: (ReaderFontSize) -> Unit = {},
    offlineArticleBytes: Long? = null,
    thumbnailBytes: Long? = null,
    onClearArticles: () -> Unit = {},
    onLibraryMaintenance: (Boolean) -> Unit = {},
    backupActions: LibraryBackupActions? = null,
) {
    val context = LocalContext.current
    LazyColumn(
        // Centred and capped: settings rows stretched the full 1280dp of a tablet otherwise.
        modifier = Modifier
            .widthIn(max = ContentMaxWidth)
            .fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The account first: which server this is, and the way out. Then the app's own settings,
        // most used first, and the small print last.

        item {
            FeedSection(
                compactView = compactView,
                onCompactViewChanged = onCompactViewChanged,
                tagsUiState = tagsUiState,
                onHideTagChanged = onHideTagChanged,
                hideTag = hideTag,
                onNavigateToTags = onNavigateToTags
            )
        }
        item {
            VisualSection(
                themeMode = themeMode,
                dynamicColors = useDynamicColors,
                onThemeChange = onThemeChange,
                onDynamicColorsChange = onDynamicColorsChange,
                readerFontSize = readerFontSize,
                onReaderFontSizeChange = onReaderFontSizeChange,
            )
        }
        item {
            DefaultsSection(
                autoAddBookmark = autoAddBookmark,
                onAutoAddBookmarkChanged = onAutoAddBookmarkChanged,
                autoDownloadArticles = autoDownloadArticles,
                onAutoDownloadArticlesChanged = onAutoDownloadArticlesChanged,
            )
        }
        item {
            DataSection(
                cacheSize = cacheSize,
                onClearCache = onClearCache,
                thumbnailBytes = thumbnailBytes,
                offlineArticleBytes = offlineArticleBytes,
                onClearArticles = onClearArticles,
                onLibraryMaintenance = onLibraryMaintenance,
            )
        }
        if (backupActions != null) item { LibraryBackupSection(backupActions) }
        item {
            AboutSection(
                onNavigateToTermsOfUse = onNavigateToTermsOfUse,
                onNavigateToPrivacyPolicy = onNavigateToPrivacyPolicy,
                onSendFeedback = {
                    context.openUrlInBrowser("$SHIORI_STANDALONE_GITHUB_URL/issues")
                },
                onNavigateToSourceCode = onNavigateToSourceCode
            )
        }
        item {
            VersionFooter()
        }
    }
}

/** App and server version, once, at the bottom of the list. */
@Composable
private fun VersionFooter() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        VersionPill(
            icon = Icons.Default.Smartphone,
            text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
            contentDescription = stringResource(R.string.settings_version_label),
        )
    }
}

@Composable
private fun VersionPill(
    icon: ImageVector,
    text: String,
    contentDescription: String,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * "Settings" set large over a coral flower, collapsing as the list scrolls the way the library and
 * Tags headers do: the big word shrinks away and a small one takes its place beside Back.
 */
@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    SettingsContent(
        autoAddBookmark = false,
        onAutoAddBookmarkChanged = { },
        compactView = false,
        onCompactViewChanged = {},
        onNavigateToSourceCode = {},
        onNavigateToTermsOfUse = {},
        onNavigateToPrivacyPolicy = {},
        onNavigateToTags = {},
        themeMode = remember { mutableStateOf(ThemeMode.AUTO) },
        useDynamicColors = remember { mutableStateOf(false) },
        tagsUiState = UiState(isLoading = false),
        onHideTagChanged = {},
        hideTag = null,
        cacheSize = MutableStateFlow("Calculating..."),
        onClearCache = {},
        readerFontSize = ReaderFontSize.STANDARD,
        autoDownloadArticles = true,
        offlineArticleBytes = 0L,
        thumbnailBytes = 0L,
    )
}