@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessWay
import app.shizutalk.data.Settings
import app.shizutalk.shizuku.ShizukuLink
import app.shizutalk.wireless.AdbSwitches
import app.shizutalk.wireless.QuietStart
import app.shizutalk.wireless.WirelessNotices
import app.shizutalk.wireless.WirelessPrefs
import app.shizutalk.wireless.WirelessService
import app.shizutalk.wireless.WirelessStart

@Composable
fun AccessWay.label(): String = stringResource(if (this == AccessWay.SHIZUKU) R.string.section_shizuku else R.string.way_built_in)

@Composable
private fun AccessWay.hint(): String = stringResource(if (this == AccessWay.SHIZUKU) R.string.way_shizuku_hint else R.string.way_built_in_hint)

@Composable
fun AccessWayPicker(picked: AccessWay?, onPick: (AccessWay) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AccessWay.entries.forEach { way ->
            ChoiceRow(selected = way == picked, enabled = true, onClick = { onPick(way) }) {
                Text(way.label(), style = MaterialTheme.typography.titleMedium)
                Text(way.hint(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun AccessWayDialog(current: AccessWay, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(Settings.get(context).activeCallId != null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.access_title)) },
        text = {
            if (recording) {
                Text(stringResource(R.string.access_recording))
            } else {
                AccessWayPicker(current) {
                    if (Access.pick(context, it)) {
                        onDismiss()
                        onChanged()
                    } else {
                        recording = true
                    }
                }
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun ShizukuActions(status: AccessStatus, onChanged: () -> Unit) {
    val context = LocalContext.current
    when (status) {
        AccessStatus.NOT_INSTALLED, AccessStatus.TOO_OLD -> StepButton(stringResource(R.string.step_shizuku_get)) {
            open(context, Intent(Intent.ACTION_VIEW, Uri.parse(ShizukuLink.DOWNLOAD_URL)))
        }
        AccessStatus.NOT_RUNNING -> StepButton(stringResource(R.string.step_shizuku_open)) {
            context.packageManager.getLaunchIntentForPackage(ShizukuLink.SHIZUKU_PACKAGE)?.let { open(context, it) }
        }
        AccessStatus.NO_PERMISSION -> StepButton(stringResource(R.string.step_shizuku_allow_button)) { ShizukuLink.requestPermission { onChanged() } }
        else -> Unit
    }
}

@Composable
fun BuiltInActions(readiness: Readiness, onChanged: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val busy by WirelessStart.busy.collectAsState()
    val last by WirelessStart.last.collectAsState()
    val pairing = readiness.access == AccessStatus.NOT_PAIRED
    LaunchedEffect(busy) { if (!busy) onChanged() }
    val proceed = {
        if (pairing) {
            WirelessService.pair(context)
            openDeveloperOptions(context)
        } else {
            WirelessService.start(context)
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        onChanged()
        val denied = answers.filterValues { !it }.keys
        when {
            denied.isEmpty() -> proceed()
            denied.none { activity?.shouldShowRequestPermissionRationale(it) == true } -> openAppInfo(context)
        }
    }
    val needed = buildList {
        if (!readiness.notifications && pairing) add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= NEARBY_SDK && !WirelessStart.nearbyAllowed(context)) add(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
    if (busy) {
        LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
        return
    }
    if (pairing && !readiness.developerOptions) {
        Text(stringResource(R.string.built_in_developer), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        StepButton(stringResource(R.string.built_in_about_phone)) { open(context, Intent(AndroidSettings.ACTION_DEVICE_INFO_SETTINGS)) }
        return
    }
    if (needed.contains(Manifest.permission.ACCESS_LOCAL_NETWORK)) {
        Text(stringResource(R.string.built_in_nearby), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    last?.takeIf { it != WirelessStart.Outcome.NEARBY_DENIED && !pairing }?.let {
        Text(stringResource(WirelessNotices.reason(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
    BuiltInAuto()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(stringResource(if (pairing) R.string.built_in_pair else R.string.built_in_start)) {
            if (needed.isEmpty()) proceed() else permissions.launch(needed.toTypedArray())
        }
        if (last == WirelessStart.Outcome.SWITCHED_OFF || last == WirelessStart.Outcome.NOT_FOUND) {
            TextButton(onClick = { openDeveloperOptions(context) }) { Text(stringResource(R.string.built_in_open_wireless)) }
        }
    }
}

@Composable
fun BuiltInAuto() {
    val context = LocalContext.current
    val prefs = remember { WirelessPrefs.get(context) }
    var on by remember { mutableStateOf(prefs.startByItself) }
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch) {
            on = it
            setBuiltInAuto(context, it)
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.built_in_auto), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.built_in_auto_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppSwitch(checked = on, onCheckedChange = null)
    }
}

fun setBuiltInAuto(context: Context, on: Boolean) {
    WirelessPrefs.get(context).startByItself = on
    val switches = AdbSwitches(context)
    if (on) {
        if (Access.ready(context)) switches.keepPairing()
        QuietStart.arm(context)
    } else {
        switches.releasePairing()
        QuietStart.disarm(context)
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Button(shapes = ButtonDefaults.shapes(), onClick = onClick) { Text(label) }
}

private const val NEARBY_SDK = 37
private const val HIGHLIGHT = ":settings:fragment_args_key"
private const val HIGHLIGHT_ARGS = ":settings:show_fragment_args"
private const val WIRELESS_ROW = "toggle_adb_wireless"

private fun openDeveloperOptions(context: Context) = open(
    context,
    Intent(AndroidSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        .putExtra(HIGHLIGHT, WIRELESS_ROW)
        .putExtra(HIGHLIGHT_ARGS, Bundle().apply { putString(HIGHLIGHT, WIRELESS_ROW) }),
)

private fun openAppInfo(context: Context) =
    open(context, Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, R.string.nothing_opens_this, android.widget.Toast.LENGTH_LONG).show()
    }
}
