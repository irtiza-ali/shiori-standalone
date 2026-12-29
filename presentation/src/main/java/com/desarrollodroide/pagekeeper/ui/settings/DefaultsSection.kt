package com.desarrollodroide.pagekeeper.ui.settings

import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun DefaultsSection(
    autoAddBookmark: Boolean?,
    autoDownloadArticles: Boolean?,
    onAutoDownloadArticlesChanged: (Boolean) -> Unit,
    onAutoAddBookmarkChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsGroup(title = "Defaults", modifier = modifier, accent = SettingsAccents.defaults) {

        SwitchOption(
            title = "Download articles automatically",
            icon = Icons.Outlined.CloudDownload,
            checked = autoDownloadArticles,
            onCheckedChange = onAutoDownloadArticlesChanged,
        )
        SwitchOption(
            title = "Add bookmark automatically",
            icon = Icons.Filled.BookmarkAdd,
            checked = autoAddBookmark,
            onCheckedChange = onAutoAddBookmarkChanged
        )
    }
}
