package app.shizutalk.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.ThemeMode
import app.shizutalk.ui.AppLanguage
import app.shizutalk.ui.AppLanguageDialog
import app.shizutalk.ui.ConnectedChoice

@Composable
fun AppearancePage() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val settings = observedSettings()
    val mode = settings.themeMode
    var picking by remember { mutableStateOf(false) }
    var language by remember { mutableIntStateOf(AppLanguage.chosen(context)) }
    LifecycleResumeEffect(Unit) {
        language = AppLanguage.chosen(context)
        onPauseOrDispose {}
    }
    Group {
        val themeTitle = stringResource(R.string.appearance_theme)
        Column(Modifier.tile().settingAnchor(themeTitle).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(themeTitle, style = MaterialTheme.typography.titleMedium)
            ConnectedChoice(ThemeMode.entries, mode, { stringResource(themeLabel(it)) }, weight = { if (it == ThemeMode.SYSTEM) 1.6f else 1f }) {
                settings.themeMode = it
                it.apply(context)
                if (ThemeMode.changesWindowTheme(mode, it)) activity?.recreate()
            }
            Text(
                stringResource(if (mode == ThemeMode.SYSTEM) R.string.theme_system_hint else R.string.theme_fixed_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SwitchRow(stringResource(R.string.appearance_dynamic), stringResource(R.string.appearance_dynamic_hint), settings.dynamicColor) {
            settings.dynamicColor = it
        }
        ClickRow(
            stringResource(R.string.app_language),
            AppLanguage.languages.getOrNull(language)?.let { stringResource(it.name) } ?: stringResource(R.string.language_system),
        ) { picking = true }
    }
    SwipeSection()
    if (picking) {
        AppLanguageDialog(language, onPick = {
            picking = false
            language = it
            AppLanguage.choose(context, it)
        }, onDismiss = { picking = false })
    }
}

@Composable
fun appearanceSummary(): String {
    val settings = observedSettings()
    val theme = stringResource(themeLabel(settings.themeMode))
    return if (settings.dynamicColor) stringResource(R.string.appearance_summary_dynamic, theme) else theme
}

fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}
