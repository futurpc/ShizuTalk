package app.shizutalk.ui.settings

import android.app.Activity
import android.content.Context
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.drive.CallStoreHost
import app.shizutalk.drive.DriveAuth
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.drive.DriveSync
import app.shizutalk.drive.SyncRules
import app.shizutalk.ui.DangerTextButton
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.DialogConfirm
import app.shizutalk.ui.formatTime
import com.google.android.gms.common.api.CommonStatusCodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DriveAction { CONNECT, RESTORE }

@Composable
fun observedDrive(): DrivePrefs {
    val prefs = DrivePrefs.get(LocalContext.current)
    prefs.version.collectAsState().value
    return prefs
}

private fun failText(context: Context, r: DriveAuth.Result.Failed): String = when {
    r.transient -> context.getString(R.string.error_network)
    r.code == CommonStatusCodes.API_NOT_CONNECTED || r.code == 1 || r.code == 2 || r.code == 3 -> context.getString(R.string.drive_error_unavailable)
    else -> context.getString(R.string.drive_error_connect, r.code.toString())
}

@Composable
fun DriveSection() {
    val context = LocalContext.current
    val prefs = observedDrive()
    val status by DriveSync.status.collectAsState()
    val restore by DriveSync.restore.collectAsState()
    val calls by CallStore.calls.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<DriveAction?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var noteIsError by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<DriveSync.Offer?>(null) }
    var pending by remember { mutableStateOf<DriveAction?>(null) }
    var askDisconnect by remember { mutableStateOf(false) }
    var pickPhone by remember { mutableStateOf(false) }
    val noneText = stringResource(R.string.drive_restore_none)
    val revokeFailedText = stringResource(R.string.drive_disconnect_failed)

    fun show(text: String?, error: Boolean) {
        note = text
        noteIsError = error
    }

    fun failed(r: DriveAuth.Result.Failed) {
        busy = null
        if (!r.canceled) show(failText(context, r), true)
    }

    suspend fun proceed(action: DriveAction, granted: DriveAuth.Result.Granted) {
        try {
            val found = if (action == DriveAction.CONNECT) DriveSync.connect(context, granted) else DriveSync.offer(context, granted)
            if (found.items.isNotEmpty()) offer = found
            else if (action == DriveAction.RESTORE) show(noneText, false)
        } catch (e: Exception) {
            show(DriveSync.message(context, e), true)
        } finally {
            busy = null
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val action = pending
        pending = null
        if (action == null || result.resultCode != Activity.RESULT_OK) {
            busy = null
            return@rememberLauncherForActivityResult
        }
        when (val r = DriveAuth.fromIntent(context, result.data)) {
            is DriveAuth.Result.Granted -> scope.launch { proceed(action, r) }
            is DriveAuth.Result.Failed -> failed(r)
            is DriveAuth.Result.NeedsConsent -> busy = null
        }
    }

    fun start(action: DriveAction) {
        if (busy != null) return
        show(null, false)
        busy = action
        scope.launch {
            when (val r = DriveSync.authorize(context, prefs.account.takeIf { prefs.connected })) {
                is DriveAuth.Result.Granted -> proceed(action, r)
                is DriveAuth.Result.NeedsConsent -> {
                    pending = action
                    runCatching { consent.launch(IntentSenderRequest.Builder(r.intent).build()) }.onFailure {
                        pending = null
                        busy = null
                    }
                }
                is DriveAuth.Result.Failed -> failed(r)
            }
        }
    }

    offer?.let { o ->
        AlertDialog(
            onDismissRequest = { offer = null },
            title = { Text(stringResource(R.string.drive_restore_title)) },
            text = {
                val inBin = o.items.count { it.inBin }
                val fresh = o.items.size - inBin
                val parts = buildList {
                    if (fresh > 0) add(pluralStringResource(R.plurals.drive_restore_text, fresh, fresh))
                    if (inBin > 0) add(pluralStringResource(R.plurals.drive_restore_bin, inBin, inBin))
                }
                Text(parts.joinToString("\n\n"))
            },
            confirmButton = {
                DialogConfirm(stringResource(R.string.drive_restore_confirm), onClick = {
                    offer = null
                    DriveSync.restore(context, o)
                })
            },
            dismissButton = { DialogCancel(onClick = { offer = null }, text = stringResource(R.string.drive_not_now)) },
        )
    }
    if (askDisconnect) {
        AlertDialog(
            onDismissRequest = { askDisconnect = false },
            title = { Text(stringResource(R.string.drive_disconnect_title)) },
            text = { Text(stringResource(R.string.drive_disconnect_text)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.drive_disconnect), danger = true, onClick = {
                    askDisconnect = false
                    show(null, false)
                    scope.launch {
                        if (!DriveSync.disconnect(context)) show(revokeFailedText, false)
                    }
                })
            },
            dismissButton = { DialogCancel(onClick = { askDisconnect = false }) },
        )
    }
    if (pickPhone) {
        AlertDialog(
            onDismissRequest = { pickPhone = false },
            title = { Text(stringResource(R.string.drive_on_phone)) },
            text = {
                Column(Modifier.selectableGroup()) {
                    PlaceOption(prefs.keepOnPhone, stringResource(R.string.drive_keep), stringResource(R.string.drive_keep_hint)) {
                        pickPhone = false
                        prefs.keepOnPhone = true
                    }
                    PlaceOption(!prefs.keepOnPhone, stringResource(R.string.drive_remove), stringResource(R.string.drive_remove_hint)) {
                        pickPhone = false
                        if (prefs.keepOnPhone) {
                            prefs.keepOnPhone = false
                            DriveSync.schedule(context, now = false, replace = false)
                        }
                    }
                }
            },
            confirmButton = { DialogCancel(onClick = { pickPhone = false }) },
        )
    }

    Section(stringResource(R.string.drive_section))
    Group {
        if (!prefs.connected) {
            ClickRow(
                stringResource(R.string.drive_connect),
                stringResource(if (busy == DriveAction.CONNECT) R.string.drive_connecting else R.string.drive_connect_hint),
            ) { start(DriveAction.CONNECT) }
        } else {
            ClickRow(
                prefs.account ?: stringResource(R.string.drive_section),
                when {
                    busy == DriveAction.CONNECT -> stringResource(R.string.drive_connecting)
                    prefs.needsReconnect -> stringResource(R.string.drive_needs_reconnect)
                    else -> stringResource(R.string.drive_connected)
                },
                if (prefs.needsReconnect) ({ start(DriveAction.CONNECT) }) else null,
            )
            SwitchRow(stringResource(R.string.drive_backup), stringResource(R.string.drive_backup_hint), prefs.enabled) {
                prefs.enabled = it
                DriveSync.settingsChanged(context)
            }
            if (prefs.enabled) {
                SwitchRow(stringResource(R.string.drive_wifi), null, prefs.wifiOnly) {
                    prefs.wifiOnly = it
                    DriveSync.settingsChanged(context)
                }
                SwitchRow(stringResource(R.string.drive_charging), null, prefs.chargingOnly) {
                    prefs.chargingOnly = it
                    DriveSync.settingsChanged(context)
                }
                SwitchRow(stringResource(R.string.drive_pinned), stringResource(R.string.drive_pinned_hint), prefs.pinnedOnly) {
                    prefs.pinnedOnly = it
                    DriveSync.schedule(context, now = false, replace = false)
                }
                ClickRow(stringResource(R.string.drive_on_phone), stringResource(if (prefs.keepOnPhone) R.string.drive_keep else R.string.drive_remove)) {
                    pickPhone = true
                }
                BackupRow(status, calls.size)
            }
            val r = restore
            when {
                r != null && !r.finished -> ProgressRow(
                    stringResource(R.string.drive_restoring, (r.done + 1).coerceAtMost(r.total), r.total),
                    if (r.total > 0) r.done.toFloat() / r.total else 0f,
                )
                r != null -> ClickRow(
                    pluralStringResource(R.plurals.drive_restored, r.restored, r.restored),
                    if (r.failed > 0) pluralStringResource(R.plurals.drive_restore_failed, r.failed, r.failed) else null,
                ) { DriveSync.dismissRestore() }
                else -> ClickRow(
                    stringResource(R.string.drive_restore),
                    stringResource(if (busy == DriveAction.RESTORE) R.string.drive_checking else R.string.drive_restore_hint),
                ) { start(DriveAction.RESTORE) }
            }
        }
    }
    if (prefs.connected) {
        Note(stringResource(R.string.drive_delete_note))
        DangerTextButton(stringResource(R.string.drive_disconnect), onClick = { askDisconnect = true })
    }
    note?.let { Note(it, if (noteIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
}

private fun backupTime(context: Context, at: Long): String =
    if (DateUtils.isToday(at)) formatTime(context, at)
    else DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

@Composable
private fun BackupRow(status: DriveSync.Status, callCount: Int) {
    val context = LocalContext.current
    val prefs = DrivePrefs.get(context)
    val version by prefs.version.collectAsState()
    if (status.running && status.total > 0) {
        ProgressRow(stringResource(R.string.drive_running, (status.done + 1).coerceAtMost(status.total), status.total), status.fraction)
        return
    }
    val waiting by produceState<DriveSync.Waiting?>(null, version) {
        while (true) {
            value = withContext(Dispatchers.IO) { DriveSync.waiting(context) }
            delay(2_000)
        }
    }
    val counts by produceState(0 to 0, callCount, version, status.running) {
        value = withContext(Dispatchers.IO) {
            val host = CallStoreHost(context)
            val options = prefs.options
            val calls = CallStore.calls.value
            calls.count { SyncRules.pending(it, host.localSize(it), options) } to calls.count { SyncRules.eligible(it, options) && SyncRules.stuck(it.drive) }
        }
    }
    val (pendingCount, stuckCount) = counts
    val lines = buildList {
        val error = prefs.lastError
        when {
            error != null -> add(stringResource(R.string.drive_failed, error))
            prefs.lastBackup > 0 -> add(stringResource(R.string.drive_last, backupTime(context, prefs.lastBackup)))
            else -> add(stringResource(R.string.drive_never))
        }
        if (stuckCount > 0) add(pluralStringResource(R.plurals.drive_stuck, stuckCount, stuckCount))
        if (pendingCount > 0) {
            add(pluralStringResource(R.plurals.drive_pending, pendingCount, pendingCount))
            when (waiting) {
                DriveSync.Waiting.WIFI -> add(stringResource(R.string.drive_waiting_wifi))
                DriveSync.Waiting.NETWORK -> add(stringResource(R.string.drive_waiting_network))
                DriveSync.Waiting.CHARGING -> add(stringResource(R.string.drive_waiting_charging))
                DriveSync.Waiting.SOON -> add(stringResource(R.string.drive_waiting_soon))
                null -> Unit
            }
        }
    }
    ClickRow(stringResource(R.string.drive_now), lines.joinToString(" · ")) { DriveSync.backUpNow(context) }
}
