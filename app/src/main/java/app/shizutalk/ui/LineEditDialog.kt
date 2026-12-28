package app.shizutalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker

@Composable
fun LineEditDialog(
    segment: Segment,
    labeled: Boolean,
    them: String,
    onSave: (String, Speaker) -> Unit,
    onAddBelow: (String, Speaker) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(segment.text) }
    var speaker by remember { mutableStateOf(segment.speaker) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_line)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LineFields(text, { text = it }, speaker, { speaker = it }, labeled, them)
                Column {
                    LineAction(Icons.Rounded.Add, stringResource(R.string.line_add_below), enabled = text.isNotBlank()) { onAddBelow(text, speaker) }
                    LineAction(Icons.Rounded.Delete, stringResource(R.string.delete_line), danger = true, onClick = onDelete)
                }
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.save), onClick = { onSave(text, speaker) }, enabled = text.isNotBlank()) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun LineAddDialog(speaker: Speaker, labeled: Boolean, them: String, onAdd: (String, Speaker) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var who by remember { mutableStateOf(speaker) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.line_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LineFields(text, { text = it }, who, { who = it }, labeled, them, Modifier.focusRequester(focus))
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.line_add), onClick = { onAdd(text, who) }, enabled = text.isNotBlank()) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun LineFields(
    text: String,
    onText: (String) -> Unit,
    speaker: Speaker,
    onSpeaker: (Speaker) -> Unit,
    labeled: Boolean,
    them: String,
    fieldModifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        minLines = 3,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth().then(fieldModifier),
    )
    if (labeled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.said_by_me), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.speaker_is, if (speaker == Speaker.ME) stringResource(R.string.speaker_me) else them),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AppSwitch(checked = speaker == Speaker.ME, onCheckedChange = { onSpeaker(if (it) Speaker.ME else Speaker.THEM) })
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LineAction(icon: ImageVector, label: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.textButtonColors(contentColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label)
    }
}
