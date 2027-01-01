package app.shizutalk.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.data.Retention
import app.shizutalk.ui.AutoDeleteDialog
import app.shizutalk.ui.formatSize
import app.shizutalk.ui.periodLabel
import app.shizutalk.ui.periodAfter

@Composable
fun StoragePage(onOpenBin: () -> Unit) {
    val context = LocalContext.current
    val settings = observedSettings()
    val calls by CallStore.calls.collectAsState()
    val bin by CallStore.bin.collectAsState()
    val use = rememberSpaceUse()
    var pickRetention by remember { mutableStateOf(false) }
    var pickBin by remember { mutableStateOf(false) }
    if (pickRetention) {
        AutoDeleteDialog(settings.autoDeleteDays, onPick = {
            settings.autoDeleteDays = it
            pickRetention = false
            Retention.sweep(context)
        }, onDismiss = { pickRetention = false })
    }
    if (pickBin) {
        AutoDeleteDialog(settings.binDays, onPick = {
            settings.binDays = it
            pickBin = false
            Retention.sweep(context)
        }, onDismiss = { pickBin = false }, title = stringResource(R.string.bin_auto_title))
    }
    Group { SpaceUseCard(use, calls.size) }

    Section(stringResource(R.string.settings_recordings))
    Group {
        val days = settings.autoDeleteDays
        ClickRow(
            stringResource(R.string.auto_delete_title),
            if (days > 0) periodLabel(days) + " · " + stringResource(R.string.auto_delete_pinned) else periodLabel(days),
        ) { pickRetention = true }
        if (days > 0) {
            SwitchRow(stringResource(R.string.auto_delete_keep_text), stringResource(R.string.auto_delete_keep_text_hint), settings.autoDeleteKeepText) {
                settings.autoDeleteKeepText = it
            }
        }
    }

    Section(stringResource(R.string.recycle_bin))
    Group {
        ClickRow(
            stringResource(R.string.bin_open),
            if (bin.isEmpty()) stringResource(R.string.bin_none) else pluralStringResource(R.plurals.folder_calls, bin.size, bin.size),
        ) { onOpenBin() }
        ClickRow(stringResource(R.string.bin_auto_title), periodLabel(settings.binDays)) { pickBin = true }
    }

    StorageLocationSection()

    ServerSection()

    DriveSection()

    ImportSection()
}

@Composable
fun storageSummary(used: Long?): String {
    val settings = observedSettings()
    val parts = mutableListOf<String>()
    if (used != null && used > 0) parts += stringResource(R.string.storage_summary_used, formatSize(used))
    parts += if (settings.autoDeleteDays > 0) stringResource(R.string.storage_summary_delete, periodAfter(settings.autoDeleteDays))
    else stringResource(R.string.storage_summary_keep)
    if (observedDrive().active) parts += stringResource(R.string.drive_summary_on)
    return parts.joinToString(" · ")
}
