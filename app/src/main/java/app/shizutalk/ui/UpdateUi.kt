@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.update.UpdateNotice
import app.shizutalk.update.Updates
import kotlinx.coroutines.launch

@Composable
fun UpdateCard(state: Updates.State, onUpdate: (Updates.Release) -> Unit, onLater: () -> Unit) {
    val release = when (state) {
        is Updates.State.Available -> state.release
        is Updates.State.Downloading -> state.release
        else -> return
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            release.notes.forEach { Bullet(it, MaterialTheme.colorScheme.onTertiaryContainer) }
            if (state is Updates.State.Downloading) {
                Text(stringResource(R.string.update_downloading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                val f = state.fraction
                AppProgress(f, Modifier.fillMaxWidth())
            } else {
                Text(stringResource(R.string.update_allow_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { onUpdate(release) }) { Text(stringResource(R.string.update_install)) }
                    TextButton(onClick = onLater) { Text(stringResource(R.string.update_later), color = MaterialTheme.colorScheme.onTertiaryContainer) }
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String, color: Color) {
    Row {
        Text("•", color = color, modifier = Modifier.padding(end = 8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
fun UpdateFromNotice() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val requested by UpdateNotice.requested.collectAsState()
    val state by Updates.state.collectAsState()
    LaunchedEffect(requested) {
        if (!requested) return@LaunchedEffect
        UpdateNotice.clear(context)
        if (state !is Updates.State.Available && state !is Updates.State.Downloading) Updates.check(context, manual = true)
    }
    if (!requested) return
    UpdateDialog(
        state = state,
        onUpdate = { r -> scope.launch { Updates.install(context, r) } },
        onDismiss = {
            UpdateNotice.requested.value = false
            if (state !is Updates.State.Downloading) Updates.dismiss(context)
        },
        full = true,
    )
}

@Composable
fun UpdateDialog(state: Updates.State, onUpdate: (Updates.Release) -> Unit, onDismiss: () -> Unit, full: Boolean = false) {
    val text = when (state) {
        Updates.State.Checking -> stringResource(R.string.update_checking)
        Updates.State.UpToDate -> stringResource(R.string.update_latest)
        is Updates.State.Failed -> state.message
        else -> null
    }
    if (text != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.update_check)) },
            text = { Text(text) },
            confirmButton = { DialogConfirm(stringResource(R.string.done), onClick = onDismiss) },
        )
        return
    }
    val release = when (state) {
        is Updates.State.Available -> state.release
        is Updates.State.Downloading -> state.release
        else -> return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_available, release.version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReleaseNotes(release, full)
                }
                if (state is Updates.State.Downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.update_downloading), style = MaterialTheme.typography.bodySmall)
                        AppProgress(state.fraction, Modifier.fillMaxWidth())
                    }
                } else {
                    Text(stringResource(R.string.update_allow_hint), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (state is Updates.State.Available) DialogConfirm(stringResource(R.string.update_install), onClick = { onUpdate(release) })
        },
        dismissButton = if (state is Updates.State.Available) ({ DialogCancel(onDismiss, stringResource(R.string.update_later)) }) else null,
    )
}

@Composable
private fun ReleaseNotes(release: Updates.Release, full: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (!full || release.changelog.isEmpty()) {
        release.notes.forEach { Bullet(it, color) }
        return
    }
    release.changelog.forEach { section ->
        if (section.title.isNotBlank()) {
            Text(section.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp))
        }
        section.items.forEach { Bullet(it, color) }
    }
}
