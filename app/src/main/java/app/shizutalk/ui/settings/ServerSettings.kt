package app.shizutalk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.server.ServerAlert
import app.shizutalk.server.ServerPrefs
import app.shizutalk.server.ServerProblem
import app.shizutalk.server.ServerSync
import app.shizutalk.server.ServerText
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.DialogConfirm
import app.shizutalk.ui.formatDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun ServerProblem.text(): Int = when (this) {
    ServerProblem.KEY -> R.string.server_problem_key
    ServerProblem.NETWORK -> R.string.server_problem_network
    ServerProblem.REFUSED -> R.string.server_problem_refused
}

@Composable
fun ServerSection() {
    val context = LocalContext.current
    val prefs = ServerPrefs.get(context)
    prefs.version.collectAsState().value
    var editing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    Section(stringResource(R.string.server_section))
    Group {
        if (prefs.connected) {
            val count = prefs.sentCount
            val status = prefs.problem?.let { stringResource(it.text()) }
                ?: if (prefs.lastSent == 0L) stringResource(R.string.server_nothing_sent)
                else pluralStringResource(R.plurals.server_sent, count, count, formatDateTime(context, prefs.lastSent))
            SwitchRow(stringResource(R.string.server_send), status, prefs.enabled) { on ->
                prefs.enabled = on
                if (on) ServerSync.schedule(context, 0) else ServerSync.cancel(context)
            }
            ClickRow(stringResource(R.string.server_change), prefs.address) { editing = true }
            ClickRow(stringResource(R.string.server_disconnect), null) { leaving = true }
        } else {
            ClickRow(stringResource(R.string.server_connect), stringResource(R.string.server_connect_hint)) { editing = true }
        }
    }
    Note(stringResource(R.string.server_note))
    if (editing) ServerDialog(prefs) { editing = false }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.server_disconnect)) },
            text = { Text(stringResource(R.string.server_disconnect_text)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.server_disconnect), onClick = {
                    leaving = false
                    ServerSync.cancel(context)
                    prefs.disconnect()
                    ServerAlert.cancel(context)
                }, danger = true)
            },
            dismissButton = { DialogCancel(onClick = { leaving = false }) },
        )
    }
}

@Composable
private fun ServerDialog(prefs: ServerPrefs, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(prefs.address.orEmpty()) }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<ServerProblem?>(null) }
    val goodAddress = ServerText.address(address)
    val goodKey = ServerText.key(key)
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.server_connect)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    address, { address = it; problem = null },
                    label = { Text(stringResource(R.string.server_address)) },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    key, { key = it; problem = null },
                    label = { Text(stringResource(R.string.server_key)) },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(problem?.text() ?: R.string.server_key_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            DialogConfirm(stringResource(if (busy) R.string.server_checking else R.string.server_connect_button), enabled = !busy && goodAddress != null && goodKey != null, onClick = {
                if (goodAddress != null && goodKey != null) {
                    busy = true
                    scope.launch {
                        problem = withContext(Dispatchers.IO) { ServerSync.check(goodAddress, goodKey) }
                        busy = false
                        if (problem == null) {
                            prefs.connect(goodAddress, goodKey)
                            ServerAlert.cancel(context)
                            ServerSync.schedule(context, 0)
                            onClose()
                        }
                    }
                }
            })
        },
        dismissButton = { DialogCancel(onClick = { if (!busy) onClose() }) },
    )
}
