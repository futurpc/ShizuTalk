package app.shizutalk.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.calls.CallApps
import app.shizutalk.data.AppKey
import app.shizutalk.data.CallRules
import app.shizutalk.ui.AppLanguage
import app.shizutalk.ui.AppSwitch
import app.shizutalk.ui.CallAppIcon
import app.shizutalk.ui.ConnectedChoice
import app.shizutalk.ui.isolate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberCallApps(): CallApps.Choices? {
    val context = LocalContext.current
    val apps by produceState(CallApps.cachedChoices()) {
        value = withContext(Dispatchers.IO) { runCatching { CallApps.choices(context) }.getOrDefault(CallApps.Choices(emptyList(), emptyList())) }
    }
    return apps
}

@Composable
fun callAppsSummary(): String {
    val context = LocalContext.current
    val rules = CallRules.get(context)
    val version by rules.version.collectAsState()
    val apps = rememberCallApps()
    val off = remember(version, apps) {
        apps?.all.orEmpty().filterNot(rules::recordsApp).map { app ->
            val name = CallApps.name(context, app.packageName)
            isolate(if (app.work) CallApps.workLabel(context, name) else name)
        }
    }
    return if (off.isEmpty()) stringResource(R.string.call_apps_all) else stringResource(R.string.call_apps_off, AppLanguage.list(context, off))
}

@Composable
fun CallAppsPage() {
    val context = LocalContext.current
    val rules = CallRules.get(context)
    val version by rules.version.collectAsState()
    val choices = rememberCallApps()
    var workTab by rememberSaveable { mutableStateOf(false) }
    val work = workTab && !choices?.work.isNullOrEmpty()
    val apps = if (work) choices?.work else choices?.personal
    Section(stringResource(R.string.call_apps_list))
    if (!choices?.work.isNullOrEmpty()) {
        ConnectedChoice(
            listOf(false, true), work,
            label = { stringResource(if (it) R.string.call_apps_work else R.string.call_apps_personal) },
            modifier = Modifier.padding(bottom = 12.dp),
        ) { workTab = it }
    }
    Group {
        when {
            apps == null -> Unit
            apps.isEmpty() -> ClickRow(stringResource(R.string.call_apps_empty), stringResource(R.string.call_apps_empty_hint))
            else -> apps.forEach { packageName ->
                val app = AppKey(packageName, work)
                key(app) {
                    val on = remember(version) { rules.recordsApp(app) }
                    CallAppRow(packageName, CallApps.name(context, packageName), on) {
                        rules.setApp(app, it, everywhere = !work && packageName !in choices?.work.orEmpty())
                    }
                }
            }
        }
    }
    Note(stringResource(R.string.call_apps_hint))
    Note(stringResource(R.string.call_apps_unsure))
}

@Composable
private fun CallAppRow(packageName: String, name: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.tile()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { CallAppIcon(packageName, 36.dp) }
        Text(
            isolate(name),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        AppSwitch(checked = on, onCheckedChange = null)
    }
}
