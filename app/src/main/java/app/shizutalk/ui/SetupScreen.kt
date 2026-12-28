@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.Settings
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessWay
import app.shizutalk.ui.settings.FloatingSetupCard
import app.shizutalk.work.CallService
import app.shizutalk.work.Jobs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(readiness: Readiness, packJob: Jobs.Progress?, onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    var pickLanguage by remember { mutableStateOf(false) }
    if (pickLanguage) {
        LanguagePickerDialog(
            readiness.pack,
            onPick = { Settings.get(context).packId = it.id; pickLanguage = false; onChanged() },
            onDismiss = { pickLanguage = false },
        )
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium) },
                navigationIcon = { IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) } },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!readiness.supportedPixel) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), shape = MaterialTheme.shapes.large) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Text(
                                stringResource(R.string.setup_not_pixel),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
            item {
                Step(1, stringResource(R.string.step_law_title), stringResource(R.string.step_law_text), readiness.disclaimer) {
                    Button(shapes = ButtonDefaults.shapes(), onClick = { Settings.get(context).disclaimerAccepted = true; onChanged() }) { Text(stringResource(R.string.step_law_accept)) }
                }
            }
            item { AccessStep(readiness, onChanged) }
            item {
                Step(3, stringResource(R.string.step_phone_title), stringResource(R.string.step_phone_text), readiness.phone) {
                    Button(shapes = ButtonDefaults.shapes(), onClick = {
                        permissions.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS))
                    }) { Text(stringResource(R.string.allow)) }
                }
            }
            item {
                Step(4, stringResource(R.string.step_notifications_title), stringResource(R.string.step_notifications_text), readiness.notifications) {
                    Button(shapes = ButtonDefaults.shapes(), onClick = { permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }) { Text(stringResource(R.string.allow)) }
                }
            }
            item {
                Step(5, stringResource(R.string.step_battery_title), stringResource(R.string.step_battery_text), readiness.battery) {
                    @SuppressLint("BatteryLife")
                    val intent = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    Button(shapes = ButtonDefaults.shapes(), onClick = { runCatching { context.startActivity(intent) } }) { Text(stringResource(R.string.allow)) }
                }
            }
            item {
                val name = if (readiness.pack.isMultilingual) stringResource(R.string.pack_multilingual) else packTitle(readiness.pack)
                Step(
                    6, stringResource(R.string.step_pack_title), stringResource(R.string.step_pack_text, name, formatBytes(readiness.pack.bytes())), readiness.packInstalled,
                    always = { TextButton(onClick = { pickLanguage = true }) { Text(stringResource(R.string.language_other)) } },
                ) {
                    if (packJob != null) {
                        Text(packJob.fraction?.let { stringResource(R.string.row_working_percent, (it * 100).toInt()) } ?: packJob.label)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ActionButton(stringResource(R.string.pack_download), onClick = { CallService.download(context, readiness.pack) }, icon = Icons.Rounded.Download)
                            TextButton(onClick = { pickLanguage = true }) { Text(stringResource(R.string.language_other)) }
                        }
                    }
                }
            }
            item { FloatingSetupCard() }
            item { AudioCheckCard(readiness.access) }
        }
    }
}

@Composable
private fun AccessStep(readiness: Readiness, onChanged: () -> Unit) {
    val context = LocalContext.current
    val done = readiness.access == AccessStatus.READY
    var changing by rememberSaveable { mutableStateOf(false) }
    if (changing) AccessWayDialog(readiness.way, onDismiss = { changing = false }, onChanged = onChanged)
    val text = when {
        !done -> stringResource(R.string.access_text)
        readiness.way == AccessWay.BUILT_IN -> stringResource(R.string.built_in_ready_text)
        readiness.accessAs == "root" -> stringResource(R.string.step_shizuku_root)
        readiness.shizukuLegacyDenied -> stringResource(R.string.step_shizuku_ready_legacy)
        else -> stringResource(R.string.step_shizuku_ready)
    }
    Step(
        2, if (done && readiness.way == AccessWay.SHIZUKU) readiness.way.label() else stringResource(R.string.access_title), text, done,
        always = {
            if (readiness.way == AccessWay.BUILT_IN) BuiltInAuto()
            TextButton(onClick = { changing = true }) { Text(stringResource(R.string.access_change)) }
        },
    ) {
        AccessWayPicker(readiness.way.takeIf { readiness.wayPicked }) {
            Access.pick(context, it)
            onChanged()
        }
        if (readiness.wayPicked) {
            val next = when (readiness.access) {
                AccessStatus.NOT_INSTALLED -> R.string.step_shizuku_install
                AccessStatus.NOT_PAIRED -> R.string.built_in_pair_text.takeIf { readiness.developerOptions }
                AccessStatus.NOT_RUNNING -> if (readiness.way == AccessWay.BUILT_IN) R.string.built_in_start_text else R.string.step_shizuku_start
                AccessStatus.TOO_OLD -> R.string.shizuku_too_old
                AccessStatus.NO_PERMISSION -> R.string.step_shizuku_allow
                AccessStatus.READY -> null
            }
            if (next != null) Text(stringResource(next), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (readiness.way == AccessWay.BUILT_IN) BuiltInActions(readiness, onChanged) else ShizukuActions(readiness.access, onChanged)
        }
    }
}

@Composable
private fun Step(number: Int, title: String, text: String, done: Boolean, always: (@Composable () -> Unit)? = null, action: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (done) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(32.dp).background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.done), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                else Text(number.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!done) action() else always?.invoke()
            }
        }
    }
}
