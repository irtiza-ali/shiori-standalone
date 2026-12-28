package com.desarrollodroide.pagekeeper.ui.settings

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun ReaderFontSizeOption(preferences: SettingsPreferenceDataSource = koinInject()) {
    val fontSize by preferences.readerFontSizeFlow.collectAsStateWithLifecycle(ReaderFontSize.STANDARD)
    var showChoices by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    ClickableOption(
        title = "Reader font size",
        icon = Icons.Filled.FormatSize,
        subtitle = "${fontSize.percent}%",
        onClick = { showChoices = true },
    )
    if (showChoices) {
        AlertDialog(
            onDismissRequest = { showChoices = false },
            title = { Text("Reader font size") },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    ReaderFontSize.entries.forEach { choice ->
                        Row(
                            modifier = Modifier.fillMaxWidth().selectable(
                                selected = choice == fontSize,
                                role = Role.RadioButton,
                                onClick = {
                                    scope.launch {
                                        preferences.setReaderFontSize(choice)
                                        showChoices = false
                                    }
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
            confirmButton = { TextButton(onClick = { showChoices = false }) { Text("Cancel") } },
        )
    }
}
