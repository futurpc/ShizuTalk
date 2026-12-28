package app.shizutalk.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.shizutalk.R
import app.shizutalk.calls.FloatingButton
import app.shizutalk.calls.OverlayAccess
import app.shizutalk.data.CallRules
import app.shizutalk.access.Access
import app.shizutalk.ui.ActionButton
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.DialogConfirm
import app.shizutalk.work.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class OverlayFixer(private val context: Context, private val scope: CoroutineScope) {
    var state by mutableStateOf(OverlayAccess.state(context))
        private set
    var granting by mutableStateOf(false)
        private set
    private var access by mutableStateOf(accessReady())
    private var accessFailed by mutableStateOf(false)

    val viaAccess: Boolean get() = access && !accessFailed

    fun refresh() {
        state = OverlayAccess.state(context)
        access = accessReady()
        if (state == OverlayAccess.State.ALLOWED) {
            Notifications.cancelFloating(context)
            if (CallRules.get(context).floatingButton) FloatingButton.showIfInCall(context)
        }
    }

    fun allow(onFailed: () -> Unit = {}) {
        if (granting) return
        scope.launch {
            granting = true
            val granted = OverlayAccess.grant(context.applicationContext)
            if (!granted && access) accessFailed = true
            refresh()
            granting = false
            if (!granted) onFailed()
        }
    }

    private fun accessReady(): Boolean = Access.ready(context)

    fun openOverlaySettings() {
        OverlayAccess.lastTrip = OverlayAccess.Trip.OVERLAY
        open(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    }

    fun openAppInfo() {
        OverlayAccess.lastTrip = OverlayAccess.Trip.APP_INFO
        open(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }

    private fun open(action: String) {
        runCatching { context.startActivity(Intent(action, Uri.parse("package:" + context.packageName))) }
    }
}

@Composable
fun rememberOverlayFixer(): OverlayFixer {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fixer = remember { OverlayFixer(context, scope) }
    LifecycleResumeEffect(fixer) {
        fixer.refresh()
        onPauseOrDispose { }
    }
    return fixer
}

@Composable
fun FloatingButtonRow() {
    val context = LocalContext.current
    val rules = CallRules.get(context)
    val fixer = rememberOverlayFixer()
    var on by remember { mutableStateOf(rules.floatingButton) }
    var asking by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        on = rules.floatingButton
        onPauseOrDispose { }
    }
    SwitchRow(stringResource(R.string.floating_title), stringResource(R.string.floating_hint), on) { v ->
        rules.floatingButton = v
        on = v
        when {
            !v -> {
                FloatingButton.hide(context)
                Notifications.cancelFloating(context)
            }
            fixer.state == OverlayAccess.State.ALLOWED -> FloatingButton.showIfInCall(context)
            else -> fixer.allow(onFailed = { if (fixer.state == OverlayAccess.State.MISSING) asking = true })
        }
    }
    if (on && !fixer.granting && fixer.state != OverlayAccess.State.ALLOWED) {
        OverlayFix(fixer, Modifier.tile())
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.floating_permission_title)) },
            text = { Text(stringResource(R.string.floating_permission_body)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.floating_permission_open), onClick = {
                    asking = false
                    fixer.openOverlaySettings()
                })
            },
            dismissButton = {
                DialogCancel({
                    asking = false
                    rules.floatingButton = false
                    on = false
                })
            },
        )
    }
}

@Composable
fun FloatingSetupCard() {
    val context = LocalContext.current
    val rules = CallRules.get(context)
    rules.version.collectAsState().value
    val fixer = rememberOverlayFixer()
    if (!rules.floatingButton || fixer.granting || fixer.state == OverlayAccess.State.ALLOWED) return
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        OverlayFix(fixer, title = stringResource(R.string.floating_title))
    }
}

@Composable
fun OverlayFix(fixer: OverlayFixer, modifier: Modifier = Modifier, title: String? = null) {
    val (text, button, action) = when {
        fixer.viaAccess -> Triple(R.string.floating_missing, R.string.allow) { fixer.allow() }
        fixer.state == OverlayAccess.State.RESTRICTED_SEEN -> Triple(R.string.floating_restricted, R.string.floating_open_app_info) { fixer.openAppInfo() }
        fixer.state == OverlayAccess.State.RESTRICTED -> Triple(R.string.floating_restricted_first, R.string.floating_permission_open) { fixer.openOverlaySettings() }
        else -> Triple(R.string.floating_missing, R.string.floating_permission_open) { fixer.openOverlaySettings() }
    }
    Row(modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(32.dp).background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                ActionButton(stringResource(button), onClick = action)
                if (!fixer.viaAccess && fixer.state == OverlayAccess.State.RESTRICTED_SEEN) {
                    TextButton(onClick = { fixer.openOverlaySettings() }) { Text(stringResource(R.string.floating_permission_open)) }
                }
            }
        }
    }
}
