package com.desarrollodroide.pagekeeper.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.desarrollodroide.data.backup.BookmarkFileFormat
import com.desarrollodroide.data.backup.LibraryBackup
import com.desarrollodroide.data.backup.PreparedBookmarkImport
import com.desarrollodroide.pagekeeper.ui.components.InfiniteProgressDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.time.LocalDate

internal class LibraryBackupActions(
    val importFile: () -> Unit,
    val exportFile: () -> Unit,
)

@Composable
internal fun LibraryBackupSection(actions: LibraryBackupActions) {
    SettingsGroup(title = "Backup and import", accent = SettingsAccents.data) {
        ClickableOption(
            title = "Import bookmarks or restore a backup",
            icon = Icons.Outlined.CloudDownload,
            subtitle = "Browser HTML, JSON, or ZIP",
            onClick = actions.importFile,
        )
        ClickableOption(
            title = "Export library",
            icon = Icons.Outlined.CloudUpload,
            subtitle = "Browser HTML, JSON, or full ZIP backup",
            onClick = actions.exportFile,
        )
    }
}

@Composable
internal fun rememberLibraryBackupActions(
    onReplacement: () -> Unit,
    backup: LibraryBackup = koinInject(),
): LibraryBackupActions {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var exporting by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<PreparedBookmarkImport?>(null) }
    var confirmingReplacement by rememberSaveable { mutableStateOf(false) }

    fun runOperation(failure: String, operation: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                result = e.message?.takeIf { it.endsWith(".") } ?: failure
            } catch (_: Exception) {
                result = failure
            } finally {
                busy = false
            }
        }
    }

    fun export(uri: Uri?, format: BookmarkFileFormat) {
        if (uri == null) return
        runOperation("Could not write the export. Try a different destination.") {
            val count = backup.export(format) {
                checkNotNull(resolver.openOutputStream(uri, "wt"))
            }
            result = "Exported $count bookmarks."
        }
    }

    val html = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BookmarkFileFormat.HTML.mimeType)) {
        export(it, BookmarkFileFormat.HTML)
    }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BookmarkFileFormat.JSON.mimeType)) {
        export(it, BookmarkFileFormat.JSON)
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BookmarkFileFormat.ZIP.mimeType)) {
        export(it, BookmarkFileFormat.ZIP)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runOperation("Could not read the file. Choose a valid bookmark or backup file.") {
                prepared = backup.prepare { checkNotNull(resolver.openInputStream(uri)) }
                confirmingReplacement = false
            }
        }
    }

    fun restore(selection: PreparedBookmarkImport, replace: Boolean) {
        prepared = null
        confirmingReplacement = false
        runOperation("Could not restore the library from this file.") {
            val imported = backup.restore(selection, replace)
            if (replace) onReplacement()
            result = buildString {
                append("Added ${imported.added} bookmarks and merged ${imported.merged} duplicates.")
                if (imported.skipped > 0) append(" Skipped ${imported.skipped} unsupported links.")
                if (!imported.settingsRestored) append(" The library was restored. Some settings could not be applied.")
            }
        }
    }

    if (busy) InfiniteProgressDialog(onDismissRequest = {})
    result?.let { message ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text("Library transfer") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { result = null }) { Text("OK") } },
        )
    }
    if (exporting) AlertDialog(
        onDismissRequest = { exporting = false },
        title = { Text("Export library") },
        text = {
            Column {
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    exporting = false
                    html.launch("shiori-bookmarks.html")
                }) { Text("Browser bookmarks (.html)") }
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    exporting = false
                    json.launch("shiori-bookmarks.json")
                }) { Text("Bookmarks and metadata (.json)") }
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    exporting = false
                    zip.launch("shiori-backup-${LocalDate.now()}.zip")
                }) { Text("Full backup with offline articles (.zip)") }
            }
        },
        confirmButton = { TextButton(onClick = { exporting = false }) { Text("Cancel") } },
    )
    prepared?.let { selection ->
        if (confirmingReplacement) {
            AlertDialog(
                onDismissRequest = { confirmingReplacement = false },
                title = { Text("Replace the entire library?") },
                text = { Text("This removes your current bookmarks, tags, and offline articles, then restores the selected ZIP.") },
                confirmButton = {
                    TextButton(onClick = { restore(selection, replace = true) }) { Text("Replace library") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingReplacement = false }) { Text("Back") }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { prepared = null },
                title = { Text("Import bookmarks") },
                text = {
                    Text(buildString {
                        append("Found ${selection.bookmarks} bookmarks. Merge keeps your existing library and combines tags on duplicate links.")
                        if (selection.skipped > 0) append(" ${selection.skipped} unsupported links will be skipped.")
                    })
                },
                confirmButton = {
                    TextButton(onClick = { restore(selection, replace = false) }) { Text("Merge") }
                },
                dismissButton = {
                    TextButton(onClick = { prepared = null }) { Text("Cancel") }
                    if (selection.canReplace) {
                        TextButton(onClick = { confirmingReplacement = true }) { Text("Replace…") }
                    }
                },
            )
        }
    }

    return LibraryBackupActions(
        importFile = { if (!busy) importer.launch(arrayOf("*/*")) },
        exportFile = { if (!busy) exporting = true },
    )
}
