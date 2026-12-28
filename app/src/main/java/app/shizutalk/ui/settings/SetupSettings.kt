package app.shizutalk.ui.settings

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.shizutalk.R
import app.shizutalk.access.AccessText
import app.shizutalk.access.AccessWay
import app.shizutalk.data.CallRules
import app.shizutalk.data.Settings
import app.shizutalk.data.ThemeMode
import app.shizutalk.ui.AccessWayDialog
import app.shizutalk.ui.AudioCheckCard
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.DialogConfirm
import app.shizutalk.ui.Readiness
import app.shizutalk.ui.label

@Composable
fun SetupPage(readiness: Readiness, onOpenSetup: () -> Unit, onChanged: () -> Unit) {
    var changing by rememberSaveable { mutableStateOf(false) }
    if (changing) AccessWayDialog(readiness.way, onDismiss = { changing = false }, onChanged = onChanged)
    val status = when (readiness.way) {
        AccessWay.SHIZUKU -> stringResource(AccessText.status(readiness.way, readiness.access), readiness.accessAs ?: "")
        AccessWay.BUILT_IN -> stringResource(AccessText.status(readiness.way, readiness.access))
    }
    Group {
        ClickRow(readiness.way.label(), status) { onOpenSetup() }
        ClickRow(stringResource(R.string.access_title), stringResource(R.string.access_picked, readiness.way.label())) { changing = true }
        ClickRow(stringResource(R.string.setup_open), pluralStringResource(R.plurals.setup_open_hint, readiness.steps, readiness.stepsDone, readiness.steps)) { onOpenSetup() }
    }
    Group { Box(Modifier.settingAnchor(stringResource(R.string.check_title))) { AudioCheckCard(readiness.access, idleColor = tileColor()) } }
    ResetSettingsRow()
}

@Composable
private fun ResetSettingsRow() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    Group { ClickRow(stringResource(R.string.reset_settings), stringResource(R.string.reset_settings_hint)) { confirm = true } }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.reset_settings_title)) },
            text = { Text(stringResource(R.string.reset_settings_text)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.reset_settings_confirm), onClick = {
                    confirm = false
                    val settings = Settings.get(context)
                    val before = settings.themeMode
                    settings.resetToDefaults(CallRules.get(context))
                    val after = settings.themeMode
                    after.apply(context)
                    Toast.makeText(context, R.string.reset_settings_done, Toast.LENGTH_SHORT).show()
                    if (ThemeMode.changesWindowTheme(before, after)) activity?.recreate()
                })
            },
            dismissButton = { DialogCancel(onClick = { confirm = false }) },
        )
    }
}

@Composable
fun setupSummary(readiness: Readiness): String {
    val access = stringResource(AccessText.summary(readiness.way, readiness.access))
    val steps = if (readiness.stepsDone >= readiness.steps) stringResource(R.string.setup_summary_done)
    else pluralStringResource(R.plurals.setup_summary_steps, readiness.steps, readiness.stepsDone, readiness.steps)
    return "$access · $steps"
}
