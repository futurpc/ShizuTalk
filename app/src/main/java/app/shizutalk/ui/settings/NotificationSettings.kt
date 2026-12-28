package app.shizutalk.ui.settings

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.shizutalk.R
import app.shizutalk.access.Access
import app.shizutalk.access.AccessWay
import app.shizutalk.work.ShizukuWatch

@Composable
fun NotificationsPage() {
    val context = LocalContext.current
    val settings = observedSettings()
    val builtIn = Access.way(context) == AccessWay.BUILT_IN
    Group {
        SwitchRow(stringResource(R.string.notify_one), stringResource(R.string.notify_one_hint), settings.notifyOnePerCall) { settings.notifyOnePerCall = it }
    }
    Section(stringResource(R.string.notify_about))
    Group {
        SwitchRow(stringResource(R.string.notify_saved), stringResource(R.string.notify_saved_hint), settings.notifySaved) { settings.notifySaved = it }
        SwitchRow(stringResource(R.string.notify_transcript), null, settings.notifyTranscript) { settings.notifyTranscript = it }
        SwitchRow(stringResource(R.string.notify_summary), null, settings.notifySummary) { settings.notifySummary = it }
        SwitchRow(stringResource(R.string.notify_offer), stringResource(R.string.notify_offer_hint), settings.notifyOffer) { settings.notifyOffer = it }
        SwitchRow(stringResource(R.string.notify_problems), stringResource(R.string.notify_problems_hint), settings.notifyProblems) { settings.notifyProblems = it }
        SwitchRow(stringResource(R.string.notify_update), stringResource(R.string.notify_update_hint), settings.notifyUpdate) { settings.notifyUpdate = it }
        SwitchRow(
            stringResource(if (builtIn) R.string.notify_built_in else R.string.notify_shizuku),
            stringResource(if (builtIn) R.string.notify_built_in_hint else R.string.notify_shizuku_hint),
            settings.notifyShizuku,
        ) {
            settings.notifyShizuku = it
            ShizukuWatch.refresh(context)
        }
    }
    Section(stringResource(R.string.settings_android))
    Group {
        ClickRow(stringResource(R.string.notify_system), stringResource(R.string.notify_system_hint)) {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
    }
    Note(stringResource(R.string.notify_service_hint))
}

@Composable
fun notificationsSummary(): String {
    val settings = observedSettings()
    val kinds = listOf(settings.notifySaved, settings.notifyTranscript, settings.notifySummary, settings.notifyOffer, settings.notifyProblems, settings.notifyShizuku)
    val on = kinds.count { it }
    val style = stringResource(if (settings.notifyOnePerCall) R.string.notify_summary_one else R.string.notify_summary_each)
    val count = when (on) {
        kinds.size -> stringResource(R.string.notify_summary_all)
        0 -> stringResource(R.string.notify_summary_none)
        else -> stringResource(R.string.notify_summary_some, on, kinds.size)
    }
    return "$style · $count"
}
