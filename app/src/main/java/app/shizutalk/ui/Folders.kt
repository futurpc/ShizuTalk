package app.shizutalk.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.LabelOff
import androidx.compose.material.icons.rounded.NewLabel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.data.Folder

@Composable
fun NameDialog(
    title: String,
    label: String,
    initial: String,
    allowBlank: Boolean = false,
    hint: String? = null,
    multiLine: Boolean = false,
    maxLength: Int = 80,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, if (multiLine) TextRange(initial.length) else TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val canSave = allowBlank || value.text.isNotBlank()
    val counter = multiLine && value.text.length >= maxLength - 50
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { v ->
                    value = when {
                        v.text.length <= maxLength -> v
                        value.text.length < maxLength -> TextFieldValue(v.text.take(maxLength), TextRange(minOf(v.selection.end, maxLength)))
                        else -> value
                    }
                },
                label = { Text(label) },
                supportingText = if (hint != null || counter) {
                    {
                        Row {
                            Text(hint.orEmpty(), modifier = Modifier.weight(1f))
                            if (counter) Text("${value.text.length}/$maxLength", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                } else null,
                singleLine = !multiLine,
                minLines = if (multiLine) 3 else 1,
                maxLines = if (multiLine) 8 else 1,
                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                keyboardOptions = if (multiLine) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences) else KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canSave) onSave(value.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { DialogConfirm(stringResource(R.string.save), onClick = { onSave(value.text) }, enabled = canSave) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun FolderPickerDialog(folders: List<Folder>, current: String?, mixed: Boolean = false, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        CategoryEditDialog(null, onSave = { name, icon ->
            creating = false
            onPick(CallStore.createFolder(name, icon).id)
        }, onDismiss = { creating = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to_folder)) },
        text = {
            Column(Modifier.selectableGroup().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                FolderChoice(stringResource(R.string.no_folder), !mixed && current == null, null, Icons.AutoMirrored.Rounded.LabelOff) { onPick(null) }
                folders.forEach { f -> FolderChoice(f.name, !mixed && current == f.id, f.icon, Icons.AutoMirrored.Rounded.Label) { onPick(f.id) } }
                TextButton(onClick = { creating = true }) {
                    Icon(Icons.Rounded.NewLabel, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.folder_new), modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun FolderChoice(name: String, selected: Boolean, icon: String?, fallback: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Box(Modifier.padding(start = 12.dp)) { CategoryIcon(icon, 20.dp, MaterialTheme.colorScheme.onSurfaceVariant, fallback) }
        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
    }
}
