@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui.settings

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRules
import app.shizutalk.data.RuleEntry
import app.shizutalk.data.RuleList
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.DialogConfirm

@Composable
fun VibrateRow() {
    val rules = CallRules.get(LocalContext.current)
    var vibrate by remember { mutableStateOf(rules.vibrate) }
    SwitchRow(stringResource(R.string.vibrate_title), stringResource(R.string.vibrate_hint), vibrate) { rules.vibrate = it; vibrate = it }
}

private sealed interface Pending {
    data class Add(val entry: RuleEntry) : Pending
    data class Edit(val entry: RuleEntry, val list: RuleList) : Pending
}

@Composable
fun ExceptionsSection() {
    val context = LocalContext.current
    val rules = CallRules.get(context)
    val version by rules.version.collectAsState()
    val items = remember(version) {
        RuleList.entries.flatMap { list -> rules.entries(list).map { it to list } }.sortedBy { (it.first.name ?: it.first.number).lowercase() }
    }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var removing by remember { mutableStateOf<Pair<RuleEntry, RuleList>?>(null) }
    var typing by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { pending = Pending.Add(RuleEntry(it, c.getString(1))) } }
        }
    }
    Section(stringResource(R.string.rec_exceptions_section))
    Group {
        if (items.isEmpty()) {
            ClickRow(stringResource(R.string.rec_exceptions_empty), stringResource(R.string.rec_exceptions_empty_hint))
        }
        items.forEach { (entry, list) ->
            ExceptionRow(entry, list, onClick = { pending = Pending.Edit(entry, list) }, onRemove = { removing = entry to list })
        }
        Row(
            Modifier.tile().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                runCatching { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
            }) {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.rec_add_contact), Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
            OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { typing = true }) {
                Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.rec_add_number), Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
    Note(stringResource(R.string.rec_exceptions_hint))
    if (typing) NumberDialog(onDismiss = { typing = false }) { number -> typing = false; pending = Pending.Add(RuleEntry(number, null)) }
    when (val p = pending) {
        is Pending.Add -> ActionDialog(p.entry, current = null, onDismiss = { pending = null }, onRemove = null) { list ->
            rules.add(list, p.entry)
            pending = null
        }
        is Pending.Edit -> ActionDialog(p.entry, current = p.list, onDismiss = { pending = null }, onRemove = { rules.remove(p.list, p.entry.number); pending = null }) { list ->
            if (list != p.list) rules.add(list, p.entry)
            pending = null
        }
        null -> Unit
    }
    removing?.let { (entry, list) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.rec_remove_title, entry.name ?: entry.number)) },
            text = { Text(stringResource(R.string.rec_remove_body)) },
            confirmButton = { DialogConfirm(stringResource(R.string.rules_remove), onClick = { rules.remove(list, entry.number); removing = null }, danger = true) },
            dismissButton = { DialogCancel({ removing = null }) },
        )
    }
}

@Composable
private fun ExceptionRow(entry: RuleEntry, list: RuleList, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.tile().clickable(onClick = onClick).heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.name ?: entry.number, style = MaterialTheme.typography.titleMedium)
            val action = stringResource(if (list == RuleList.ALWAYS) R.string.rules_always else R.string.rules_never)
            Text(
                if (entry.name != null) "$action · ${entry.number}" else action,
                style = MaterialTheme.typography.bodyMedium,
                color = if (list == RuleList.NEVER) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onRemove) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.rules_remove))
        }
    }
}

@Composable
private fun NumberDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rec_add_number)) },
        text = {
            OutlinedTextField(
                typed, { typed = it },
                label = { Text(stringResource(R.string.rules_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { DialogConfirm(stringResource(R.string.rules_add), onClick = { onDone(typed.trim()) }, enabled = typed.any(Char::isDigit)) },
        dismissButton = { DialogCancel(onDismiss) },
    )
}

@Composable
private fun ActionDialog(entry: RuleEntry, current: RuleList?, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onPick: (RuleList) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name ?: entry.number) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.rec_exception_question), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                RuleList.entries.forEach { list ->
                    ChoiceLine(
                        title = stringResource(if (list == RuleList.ALWAYS) R.string.rules_always else R.string.rules_never),
                        hint = stringResource(if (list == RuleList.ALWAYS) R.string.rec_always_hint else R.string.rec_never_hint),
                        selected = list == current,
                    ) { onPick(list) }
                }
            }
        },
        confirmButton = {
            if (onRemove != null) DialogConfirm(stringResource(R.string.rules_remove), onClick = onRemove, danger = true) else DialogCancel(onDismiss)
        },
        dismissButton = if (onRemove != null) ({ DialogCancel(onDismiss) }) else null,
    )
}

@Composable
private fun ChoiceLine(title: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
