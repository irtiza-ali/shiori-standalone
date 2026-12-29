package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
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
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.ui.components.DialogConfirmButton
import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog

@Composable
internal fun RemoveSelectionTagsDialog(
    tags: List<Tag>,
    onDismiss: () -> Unit,
    onRemove: (Set<Int>) -> Unit,
) {
    var checked by rememberSaveable { mutableStateOf(intArrayOf()) }
    ShioriAlertDialog(
        title = "Remove tags",
        onDismissRequest = onDismiss,
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                tags.forEach { tag ->
                    val selected = tag.id in checked
                    Row(
                        Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox) {
                            checked = if (it) checked + tag.id else checked.filterNot { id -> id == tag.id }.toIntArray()
                        }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Text(tag.name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {
            DialogConfirmButton("Remove", enabled = checked.isNotEmpty(), onClick = { onRemove(checked.toSet()) })
        },
        dismissButton = { DialogDismissButton("Cancel", onClick = onDismiss) },
    )
}
