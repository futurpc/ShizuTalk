package app.shizutalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.calls.Converts
import app.shizutalk.calls.Formats
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.shell.AudioQuality
import app.shizutalk.ui.settings.ChoiceChips
import app.shizutalk.ui.settings.formatShort

@Composable
fun ConvertDialog(ids: List<String>, onDownload: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val progress by Converts.progress.collectAsState()
    val drive = DrivePrefs.get(context)
    drive.version.collectAsState().value
    val calls = remember(ids) { ids.mapNotNull { CallStore.get(it) } }
    val current = remember(calls) { calls.filter(Converts::onPhone).map { Formats.of(it) }.toSet() }
    val default = Settings.get(context).recordFormat
    var format by remember {
        mutableStateOf(if (current.singleOrNull() == default) AudioQuality.FORMATS.first { it != default } else default)
    }
    var started by remember { mutableStateOf(Converts.running) }
    val run = progress.takeIf { started }
    val plan = Converts.plan(calls, format)
    val blocked = run == null && plan.ready == 0
    val download = onDownload.takeIf { blocked && plan.inDrive > 0 }
    val close = {
        if (run?.finished == true) Converts.dismiss()
        onDismiss()
    }
    val count = if (plan.ready > 0) plan.ready else calls.size
    AlertDialog(
        onDismissRequest = close,
        title = {
            Text(
                if (count == 1) stringResource(R.string.convert_title_one)
                else pluralStringResource(R.plurals.convert_title_many, count, count),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    blocked -> Skipped(plan, drive.connected)
                    run == null -> {
                        ChoiceChips(AudioQuality.FORMATS, format, { stringResource(formatShort(it)) }) { format = it }
                        Text(
                            if (plan.todo.isEmpty()) stringResource(R.string.convert_same) else stringResource(R.string.convert_text),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Skipped(plan, drive.connected)
                        Text(
                            stringResource(
                                R.string.convert_default,
                                stringResource(formatShort(default)),
                                listOf(R.string.settings_title, R.string.section_recording, R.string.quality_title).map { stringResource(it) }.joinToString(" > "),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    !run.finished -> {
                        Text(stringResource(R.string.convert_working, (run.done + 1).coerceAtMost(run.total), run.total))
                        AppProgress(run.fraction)
                        Text(stringResource(R.string.convert_background), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    run.failed == 0 -> Text(pluralStringResource(R.plurals.convert_done, run.total, run.total, stringResource(formatShort(run.format))))
                    else -> {
                        val converted = run.total - run.failed
                        val failed = pluralStringResource(R.plurals.convert_failed_count, run.failed, run.failed)
                        Text(if (converted > 0) pluralStringResource(R.plurals.convert_done, converted, converted, stringResource(formatShort(run.format))) + " " + failed else failed)
                    }
                }
            }
        },
        confirmButton = {
            when {
                download != null -> DialogConfirm(stringResource(R.string.selection_download), onClick = download)
                blocked -> DialogConfirm(stringResource(R.string.import_ok), onClick = close)
                run == null -> DialogConfirm(stringResource(R.string.convert_action), enabled = plan.todo.isNotEmpty() && !Converts.running, onClick = {
                    started = Converts.start(context, plan.todo, format)
                })
                run.finished -> DialogConfirm(stringResource(R.string.done), onClick = close)
                else -> DialogCancel(onClick = close, text = stringResource(R.string.convert_hide))
            }
        },
        dismissButton = if (run == null && (!blocked || download != null)) ({ DialogCancel(onClick = close) }) else null,
    )
}

@Composable
private fun Skipped(plan: Converts.Plan, driveConnected: Boolean) {
    val drive = when (plan.driveNote(driveConnected)) {
        Converts.DriveNote.DOWNLOAD -> R.plurals.convert_skip_drive
        Converts.DriveNote.CONNECT -> R.plurals.convert_skip_drive_connect
        null -> null
    }
    if (drive != null) Text(pluralStringResource(drive, plan.inDrive, plan.inDrive), style = MaterialTheme.typography.bodyMedium)
    if (plan.gone > 0) Text(pluralStringResource(R.plurals.convert_skip_gone, plan.gone, plan.gone), style = MaterialTheme.typography.bodyMedium)
}
