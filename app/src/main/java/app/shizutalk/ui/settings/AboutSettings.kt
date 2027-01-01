package app.shizutalk.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.BuildConfig
import app.shizutalk.R
import app.shizutalk.ui.DialogConfirm
import app.shizutalk.ui.UpdateDialog
import app.shizutalk.update.UpdateNotice
import app.shizutalk.update.Updates
import kotlinx.coroutines.launch

const val PROJECT_URL = "https://github.com/futurpc/ShizuTalk"

@Composable
fun AboutPage(onReplayIntro: () -> Unit) {
    val context = LocalContext.current
    val settings = observedSettings()
    val scope = rememberCoroutineScope()
    val update by Updates.state.collectAsState()
    var updateDialog by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    if (showLicenses) LicensesDialog { showLicenses = false }
    if (updateDialog) {
        UpdateDialog(
            update,
            onUpdate = { r -> scope.launch { Updates.install(context, r) } },
            onDismiss = { updateDialog = false; if (update !is Updates.State.Downloading) Updates.dismiss(context) },
            full = true,
        )
    }
    Group {
        ClickRow(stringResource(R.string.about_version), BuildConfig.VERSION_NAME + " · " + stringResource(R.string.update_check)) {
            updateDialog = true
            scope.launch { Updates.check(context, manual = true) }
        }
        SwitchRow(stringResource(R.string.update_auto), stringResource(R.string.update_auto_hint), settings.autoUpdateCheck) {
            settings.autoUpdateCheck = it
            UpdateNotice.schedule(context)
        }
        ClickRow(stringResource(R.string.about_updates), stringResource(R.string.about_updates_hint)) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT_URL))) }
        }
    }
    Section(stringResource(R.string.settings_more))
    Group {
        ClickRow(stringResource(R.string.intro_replay), stringResource(R.string.intro_replay_hint)) { onReplayIntro() }
        ClickRow(stringResource(R.string.about_licenses), stringResource(R.string.about_licenses_hint)) { showLicenses = true }
        ClickRow(stringResource(R.string.about_credits), stringResource(R.string.about_credits_text))
    }
    Section(stringResource(R.string.settings_good_to_know))
    Group {
        ClickRow(stringResource(R.string.about_privacy), stringResource(R.string.about_privacy_text))
        ClickRow(stringResource(R.string.about_law), stringResource(R.string.about_law_text))
    }
}

@Composable
fun aboutSummary(update: Updates.State): String {
    val version = stringResource(R.string.about_summary_version, BuildConfig.VERSION_NAME)
    return if (update is Updates.State.Available) version + " · " + stringResource(R.string.about_summary_update) else version
}

@Composable
private fun LicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text = remember { context.resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_licenses)) },
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = { DialogConfirm(stringResource(R.string.done), onClick = onDismiss) },
    )
}
