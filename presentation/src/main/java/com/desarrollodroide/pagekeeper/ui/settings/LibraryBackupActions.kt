package com.desarrollodroide.pagekeeper.ui.settings

import com.desarrollodroide.pagekeeper.ui.components.DialogTone
import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.DialogConfirmButton
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog
import com.desarrollodroide.pagekeeper.R
import androidx.compose.ui.res.stringResource
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.data.backup.BookmarkFileFormat
import com.desarrollodroide.data.backup.LibraryBackup
import com.desarrollodroide.data.backup.PreparedBookmarkImport
import com.desarrollodroide.pagekeeper.ui.components.InfiniteProgressDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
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
    transfer: LibraryBackupViewModel,
    onReplacement: () -> Unit,
): LibraryBackupActions {
    var exporting by rememberSaveable { mutableStateOf(false) }
    val busy = transfer.busy
    var result by transfer::result
    var prepared by transfer::prepared
    var confirmingReplacement by transfer::confirmingReplacement

    LaunchedEffect(transfer.replacementCompleted) {
        if (transfer.replacementCompleted) {
            transfer.replacementCompleted = false
            onReplacement()
        }
    }

    val html = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BookmarkFileFormat.HTML.mimeType)) {
        it?.let { uri -> transfer.export(uri, BookmarkFileFormat.HTML) }
    }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BookmarkFileFormat.JSON.mimeType)) {
        it?.let { uri -> transfer.export(uri, BookmarkFileFormat.JSON) }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BookmarkFileFormat.ZIP.mimeType)) {
        it?.let { uri -> transfer.export(uri, BookmarkFileFormat.ZIP) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(transfer::prepare)
    }

    if (busy) InfiniteProgressDialog(onDismissRequest = {})
    result?.let { message ->
        ShioriAlertDialog(
            onDismissRequest = { result = null },
            title = stringResource(R.string.backup_transfer_title),
            text = { Text(message) },
            confirmButton = { DialogConfirmButton(stringResource(R.string.action_ok), onClick = { result = null }) },
        )
    }
    if (exporting) ShioriAlertDialog(
        onDismissRequest = { exporting = false },
        title = stringResource(R.string.backup_export_title),
        text = {
            Column {
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    exporting = false
                    html.launch("shiori-bookmarks.html")
                }) { Text(stringResource(R.string.backup_export_html)) }
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    exporting = false
                    json.launch("shiori-bookmarks.json")
                }) { Text(stringResource(R.string.backup_export_json)) }
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    exporting = false
                    zip.launch("shiori-backup-${LocalDate.now()}.zip")
                }) { Text(stringResource(R.string.backup_export_zip)) }
            }
        },
        confirmButton = {},
        dismissButton = { DialogDismissButton(stringResource(R.string.action_cancel)) { exporting = false } },
    )
    prepared?.let { selection ->
        if (confirmingReplacement) {
            ShioriAlertDialog(
                onDismissRequest = { confirmingReplacement = false },
                title = stringResource(R.string.backup_replace_title),
                tone = DialogTone.Danger,
                text = { Text(stringResource(R.string.backup_replace_detail)) },
                confirmButton = {
                    DialogConfirmButton(
                        text = stringResource(R.string.backup_replace_action),
                        destructive = true,
                        onClick = { transfer.restore(selection, replace = true) },
                    )
                },
                dismissButton = {
                    DialogDismissButton(stringResource(R.string.action_back)) { confirmingReplacement = false }
                },
            )
        } else {
            ShioriAlertDialog(
                onDismissRequest = { prepared = null },
                title = stringResource(R.string.backup_import_title),
                text = {
                    Text(buildString {
                        append("Found ${selection.bookmarks} bookmarks. Merge keeps your existing library and combines tags on duplicate links.")
                        if (selection.skipped > 0) append(" ${selection.skipped} unsupported links will be skipped.")
                    })
                },
                confirmButton = {
                    DialogConfirmButton(stringResource(R.string.backup_import_merge), onClick = { transfer.restore(selection, replace = false) })
                },
                dismissButton = {
                    DialogDismissButton(stringResource(R.string.action_cancel)) { prepared = null }
                    if (selection.canReplace) {
                        DialogDismissButton(stringResource(R.string.backup_import_replace)) { confirmingReplacement = true }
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


internal class LibraryBackupViewModel(
    private val backup: LibraryBackup,
    private val resolver: ContentResolver,
) : ViewModel() {
    var prepared by mutableStateOf<PreparedBookmarkImport?>(null)
    var confirmingReplacement by mutableStateOf(false)
    var result by mutableStateOf<String?>(null)
    var replacementCompleted by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set

    fun export(uri: Uri, format: BookmarkFileFormat) {
        runOperation("Could not write the export. Try a different destination.") {
            val count = backup.export(format) { checkNotNull(resolver.openOutputStream(uri, "wt")) }
            result = "Exported $count bookmarks."
        }
    }

    fun prepare(uri: Uri) {
        runOperation("Could not read the file. Choose a valid bookmark or backup file.") {
            prepared = backup.prepare { checkNotNull(resolver.openInputStream(uri)) }
            confirmingReplacement = false
        }
    }

    fun restore(selection: PreparedBookmarkImport, replace: Boolean) {
        runOperation("Could not restore the library from this file.") {
            prepared = null
            confirmingReplacement = false
            val imported = backup.restore(selection, replace)
            if (replace) replacementCompleted = true
            result = buildString {
                append("Added ${imported.added} bookmarks and merged ${imported.merged} duplicates.")
                if (imported.skipped > 0) append(" Skipped ${imported.skipped} unsupported links.")
                if (!imported.settingsRestored) append(" The library was restored. Some settings could not be applied.")
            }
        }
    }

    private fun runOperation(failure: String, operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                result = e.message?.takeIf(String::isNotBlank) ?: failure
            } catch (_: Exception) {
                result = failure
            } finally {
                busy = false
            }
        }
    }
}
