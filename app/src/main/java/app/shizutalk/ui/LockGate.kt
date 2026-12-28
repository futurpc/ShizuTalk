@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.shizutalk.R
import app.shizutalk.security.AppLock

@Composable
fun LockGate(content: @Composable () -> Unit) {
    val activity = requireNotNull(LocalActivity.current)
    val lock = AppLock.get(activity)
    val locked by lock.locked.collectAsState()
    val version by lock.version.collectAsState()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(version) { lock.applyWindow(activity) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> lock.onForeground()
                Lifecycle.Event.ON_STOP -> lock.onBackground(activity.isChangingConfigurations)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val saved = rememberSaveableStateHolder()
    if (locked) LockScreen(activity, lock) else saved.SaveableStateProvider("app") { content() }
}

@Composable
private fun LockScreen(activity: Activity, lock: AppLock) {
    val title = stringResource(R.string.lock_prompt_title)
    fun ask() = lock.authenticate(activity, title) { ok -> if (ok) lock.unlock() }
    LifecycleResumeEffect(Unit) {
        if (lock.claimAutoPrompt()) ask()
        onPauseOrDispose {}
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.lock_screen_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.lock_screen_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(shapes = ButtonDefaults.shapes(), onClick = { ask() }) { Text(stringResource(R.string.lock_unlock)) }
        }
    }
}
