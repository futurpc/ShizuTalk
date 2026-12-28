@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import android.content.Context
import androidx.compose.material3.AlertDialog
import app.shizutalk.drive.DriveFetch
import app.shizutalk.drive.DrivePrefs

@Composable
fun DrivePlayer(call: CallRecord, player: PlayerState) {
    val context = LocalContext.current
    val prefs = DrivePrefs.get(context)
    prefs.version.collectAsState().value
    val fetches by DriveFetch.states.collectAsState()
    val fetch = fetches[call.id]
    val connected = prefs.connected
    var playWhenReady by remember(call.id) { mutableStateOf(false) }
    LaunchedEffect(player.ready, playWhenReady) {
        if (player.ready && playWhenReady) {
            playWhenReady = false
            player.play()
        }
    }
    LaunchedEffect(fetch?.error) { if (fetch?.error != null) playWhenReady = false }
    val fetchToPlay = if (connected && fetch?.running != true) ({
        playWhenReady = true
        DriveFetch.start(context, call, toPhone = false)
    }) else null
    PlayerCard(call, player, onUnavailable = fetchToPlay) {
        DriveFooter(call, fetch, connected)
    }
}

@Composable
private fun DriveFooter(call: CallRecord, fetch: DriveFetch.State?, connected: Boolean) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val motion = MaterialTheme.motionScheme
    val running = fetch?.running == true
    var lastFraction by remember { mutableStateOf(fetch?.fraction) }
    LaunchedEffect(fetch) { if (fetch?.running == true) lastFraction = fetch.fraction }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Cloud, contentDescription = null, tint = muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            val label = when {
                fetch?.running == true -> withPercent(
                    context,
                    stringResource(if (fetch.toPhone) R.string.drive_downloading else R.string.drive_fetching),
                    fetch.fraction,
                )
                !connected -> stringResource(R.string.drive_connect_to_play)
                else -> stringResource(R.string.drive_only)
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.weight(1f))
            if (connected && fetch?.running != true) {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { DriveFetch.start(context, call, toPhone = true) },
                ) { Text(stringResource(R.string.drive_download)) }
            }
        }
        AnimatedVisibility(
            visible = running,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            AppProgress(lastFraction, Modifier.padding(top = 8.dp, end = 8.dp))
        }
        fetch?.error?.let { error ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    DriveFetch.dismiss(call.id)
                    DriveFetch.start(context, call, toPhone = fetch.toPhone)
                }) { Text(stringResource(R.string.drive_try_again)) }
            }
        }
    }
}

@Composable
fun RemoveCopyDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drive_remove_copy_title)) },
        text = { Text(stringResource(R.string.drive_remove_copy_text)) },
        confirmButton = { DialogConfirm(stringResource(R.string.drive_remove_copy), onClick = onConfirm) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

fun removedNote(context: Context, removed: Int, kept: Int): String = listOfNotNull(
    context.resources.getQuantityString(R.plurals.drive_copy_removed, removed, removed).takeIf { removed > 0 },
    context.resources.getQuantityString(R.plurals.drive_copy_kept, kept, kept).takeIf { kept > 0 },
).joinToString(" ")

@Composable
fun DriveMark(call: CallRecord) {
    if (!call.inDrive) return
    val only = call.audioDeleted
    Icon(
        if (only) Icons.Rounded.Cloud else Icons.Rounded.CloudDone,
        contentDescription = stringResource(if (only) R.string.drive_only else R.string.drive_in),
        tint = if (only) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp).padding(top = 2.dp),
    )
}
