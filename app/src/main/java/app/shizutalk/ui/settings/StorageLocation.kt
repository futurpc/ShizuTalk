package app.shizutalk.ui.settings

import app.shizutalk.ui.DialogConfirm
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.AppProgress
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.data.Copies
import app.shizutalk.data.FolderMoves
import app.shizutalk.data.Placement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StorageLocationSection() {
    val context = LocalContext.current
    val settings = observedSettings()
    val calls by CallStore.calls.collectAsState()
    val progress by FolderMoves.progress.collectAsState()
    val folder = settings.storageFolder?.let(Uri::parse)
    val folderName by produceState<String?>(null, folder) {
        value = folder?.let { f -> withContext(Dispatchers.IO) { Copies.folderName(context, f) } }
    }
    val shownName = folderName ?: stringResource(R.string.storage_folder_unknown)
    val movable = calls.count(Placement::movable)
    val returnable = calls.count(Placement::returnable)
    var choose by remember { mutableStateOf(false) }
    var askMove by remember { mutableStateOf(false) }
    var askBack by remember { mutableStateOf(false) }
    var backFrom by remember { mutableStateOf("") }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                val first = settings.storageFolder == null
                settings.storageFolder = uri.toString()
                if (first) settings.storageFolderSince = System.currentTimeMillis()
                if (first && CallStore.calls.value.any(Placement::movable)) askMove = true
            }
        }
    }

    if (choose) {
        AlertDialog(
            onDismissRequest = { choose = false },
            title = { Text(stringResource(R.string.storage_place_title)) },
            text = {
                Column(Modifier.selectableGroup()) {
                    PlaceOption(folder == null, stringResource(R.string.storage_place_app), stringResource(R.string.storage_place_app_hint)) {
                        choose = false
                        if (folder != null) {
                            backFrom = shownName
                            settings.storageFolder = null
                            if (CallStore.calls.value.any(Placement::returnable)) askBack = true
                        }
                    }
                    PlaceOption(folder != null, stringResource(R.string.storage_place_folder), stringResource(R.string.storage_place_folder_hint)) {
                        choose = false
                        pickFolder.launch(null)
                    }
                }
            },
            confirmButton = { DialogCancel(onClick = { choose = false }) },
        )
    }
    if (askMove) {
        AlertDialog(
            onDismissRequest = { askMove = false },
            title = { Text(stringResource(R.string.storage_move_title)) },
            text = { Text(pluralStringResource(R.plurals.storage_move_text, movable, shownName, movable)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.storage_move_confirm), onClick = { askMove = false; FolderMoves.moveAll(context, toFolder = true) })
            },
            dismissButton = { DialogCancel(onClick = { askMove = false }, text = stringResource(R.string.storage_move_only_new)) },
        )
    }
    if (askBack) {
        AlertDialog(
            onDismissRequest = { askBack = false },
            title = { Text(stringResource(R.string.storage_back_title)) },
            text = { Text(pluralStringResource(R.plurals.storage_back_text, returnable, backFrom, returnable)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.storage_back_confirm), onClick = { askBack = false; FolderMoves.moveAll(context, toFolder = false) })
            },
            dismissButton = { DialogCancel(onClick = { askBack = false }, text = stringResource(R.string.storage_back_leave)) },
        )
    }

    Section(stringResource(R.string.storage_place_section))
    Group {
        ClickRow(
            stringResource(R.string.storage_place_title),
            if (folder == null) stringResource(R.string.storage_place_app_summary)
            else stringResource(R.string.storage_place_in_folder, shownName),
        ) { choose = true }
        if (folder != null) {
            ClickRow(stringResource(R.string.storage_change_folder), stringResource(R.string.storage_change_folder_hint, shownName)) { pickFolder.launch(null) }
        }
        val p = progress
        when {
            p != null && !p.finished -> ProgressRow(
                stringResource(if (p.toFolder) R.string.storage_moving_to_folder else R.string.storage_moving_to_app, p.done, p.total),
                if (p.total > 0) p.done.toFloat() / p.total else 0f,
            )
            p != null -> ClickRow(
                pluralStringResource(R.plurals.storage_moved, p.total - p.failed, p.total - p.failed),
                if (p.failed > 0) pluralStringResource(R.plurals.storage_move_failed, p.failed, p.failed) else null,
            ) { FolderMoves.dismiss() }
            folder != null && movable > 0 -> ClickRow(
                pluralStringResource(R.plurals.storage_move_rest, movable, movable),
                stringResource(R.string.storage_move_rest_hint),
            ) { askMove = true }
            folder == null && returnable > 0 -> ClickRow(
                pluralStringResource(R.plurals.storage_back_rest, returnable, returnable),
                stringResource(R.string.storage_back_rest_hint),
            ) { FolderMoves.moveAll(context, toFolder = false) }
        }
    }
}

@Composable
internal fun PlaceOption(selected: Boolean, title: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ProgressRow(title: String, fraction: Float) {
    Column(Modifier.tile().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        AppProgress(fraction, Modifier.fillMaxWidth().padding(top = 10.dp))
    }
}
