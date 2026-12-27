package com.desarrollodroide.pagekeeper.ui.settings

import com.desarrollodroide.pagekeeper.BuildConfig
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun DefaultsSection(
    makeArchivePublic: Boolean,
    onMakeArchivePublicChanged: (Boolean) -> Unit,
    createEbook: Boolean,
    onCreateEbookChanged: (Boolean) -> Unit,
    createArchive: Boolean,
    onCreateArchiveChanged: (Boolean) -> Unit,
    autoAddBookmark: Boolean,
    onAutoAddBookmarkChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsGroup(title = "Defaults", modifier = modifier, accent = SettingsAccents.defaults) {
        if (!BuildConfig.STANDALONE) {
            SwitchOption(
                title = "Make bookmark publicly available",
                icon = Icons.Filled.Public,
                checked = makeArchivePublic,
                onCheckedChange = onMakeArchivePublicChanged
            )
            SwitchOption(
                title = "Create archive",
                icon = Icons.Filled.Archive,
                checked = createArchive,
                onCheckedChange = onCreateArchiveChanged
            )
            SwitchOption(
                title = "Create Ebook",
                icon = Icons.Filled.Book,
                checked = createEbook,
                onCheckedChange = onCreateEbookChanged
            )
        }
        if (BuildConfig.STANDALONE) AutoDownloadArticlesOption()
        SwitchOption(
            title = "Add bookmark automatically",
            icon = Icons.Filled.BookmarkAdd,
            checked = autoAddBookmark,
            onCheckedChange = onAutoAddBookmarkChanged
        )
    }
}


@Composable
private fun AutoDownloadArticlesOption(preferences: SettingsPreferenceDataSource = koinInject()) {
    val enabled by preferences.autoDownloadArticlesFlow.collectAsStateWithLifecycle(initialValue = true)
    val scope = rememberCoroutineScope()
    SwitchOption(
        title = "Download articles automatically",
        icon = Icons.Outlined.CloudDownload,
        checked = enabled,
        onCheckedChange = { value -> scope.launch { preferences.setAutoDownloadArticles(value) } },
    )
}
