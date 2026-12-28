package app.shizutalk.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.security.AppLock
import app.shizutalk.security.LockPolicy
import app.shizutalk.ui.DialogConfirm

@Composable
fun PrivacyPage() {
    val activity = requireNotNull(LocalActivity.current)
    val lock = AppLock.get(activity)
    var enabled by remember { mutableStateOf(lock.enabled) }
    var after by remember { mutableStateOf(lock.lockAfterMs) }
    var hide by remember { mutableStateOf(lock.hideRecents) }
    var pickAfter by remember { mutableStateOf(false) }
    val available = remember { AppLock.available(activity) }
    val title = stringResource(R.string.lock_prompt_title)
    Group {
        SwitchRow(
            stringResource(R.string.lock_title),
            stringResource(if (available || enabled) R.string.lock_hint else R.string.lock_unavailable),
            enabled,
        ) { on ->
            if (!on) {
                lock.setEnabled(false)
                enabled = false
            } else if (AppLock.available(activity)) {
                lock.authenticate(activity, title) { ok ->
                    if (ok) {
                        lock.setEnabled(true)
                        enabled = true
                    }
                }
            }
        }
        if (enabled) ClickRow(stringResource(R.string.lock_after), afterLabel(after)) { pickAfter = true }
        SwitchRow(stringResource(R.string.hide_recents), stringResource(R.string.hide_recents_hint), hide) { lock.hideRecents = it; hide = it }
    }
    if (pickAfter) {
        AlertDialog(
            onDismissRequest = { pickAfter = false },
            title = { Text(stringResource(R.string.lock_after)) },
            text = {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LockPolicy.choices.forEach { ms ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = ms == after, role = Role.RadioButton) {
                                lock.lockAfterMs = ms
                                after = ms
                                pickAfter = false
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = ms == after, onClick = null)
                            Text(afterLabel(ms), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { DialogConfirm(stringResource(R.string.done), onClick = { pickAfter = false }) },
        )
    }
}

@Composable
private fun afterLabel(ms: Long): String = stringResource(
    when (ms) {
        LockPolicy.ONE_MINUTE -> R.string.lock_after_1m
        LockPolicy.FIVE_MINUTES -> R.string.lock_after_5m
        else -> R.string.lock_after_now
    },
)

@Composable
fun privacySummary(): String {
    val lock = AppLock.get(LocalContext.current)
    lock.version.collectAsState().value
    val parts = mutableListOf(
        stringResource(
            when {
                !lock.enabled -> R.string.privacy_summary_lock_off
                lock.lockAfterMs == LockPolicy.ONE_MINUTE -> R.string.privacy_summary_lock_1m
                lock.lockAfterMs == LockPolicy.FIVE_MINUTES -> R.string.privacy_summary_lock_5m
                else -> R.string.privacy_summary_lock_now
            },
        ),
    )
    if (lock.hideRecents) parts += stringResource(R.string.privacy_summary_hidden)
    return parts.joinToString(" · ")
}
