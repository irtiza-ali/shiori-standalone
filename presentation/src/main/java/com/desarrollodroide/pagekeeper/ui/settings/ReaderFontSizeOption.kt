package com.desarrollodroide.pagekeeper.ui.settings

import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog
import com.desarrollodroide.pagekeeper.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.desarrollodroide.data.local.preferences.ReaderFontSize

@Composable
internal fun ReaderFontSizeOption(fontSize: ReaderFontSize?, onChange: (ReaderFontSize) -> Unit) {
    var showChoices by rememberSaveable { mutableStateOf(false) }
    if (fontSize == null) {
        SettingsRow(icon = Icons.Filled.FormatSize, title = stringResource(R.string.reader_font_size))
        return
    }
    ClickableOption(
        title = stringResource(R.string.reader_font_size),
        icon = Icons.Filled.FormatSize,
        subtitle = "${fontSize.percent}%",
        onClick = { showChoices = true },
    )
    if (showChoices) {
        ShioriAlertDialog(
            onDismissRequest = { showChoices = false },
            title = stringResource(R.string.reader_font_size),
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    ReaderFontSize.entries.forEach { choice ->
                        Row(
                            modifier = Modifier.fillMaxWidth().selectable(
                                selected = choice == fontSize,
                                role = Role.RadioButton,
                                onClick = {
                                    onChange(choice)
                                    showChoices = false
                                },
                            ).padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = choice == fontSize, onClick = null)
                            Text("${choice.percent}%", Modifier.padding(start = 16.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { DialogDismissButton(stringResource(R.string.action_cancel)) { showChoices = false } },
        )
    }
}
