package app.shizutalk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRules
import app.shizutalk.search.SearchModel
import app.shizutalk.security.AppLock
import app.shizutalk.summary.Summarizer
import app.shizutalk.ui.Readiness
import app.shizutalk.ui.Symbols
import app.shizutalk.update.Updates
import app.shizutalk.work.Jobs

enum class SettingsPage(val key: String, val title: Int, val icon: ImageVector, val parent: SettingsPage? = null) {
    RECORDING("recording", R.string.section_recording, Icons.Rounded.Mic),
    CALL_APPS("apps", R.string.call_apps_title, Icons.Rounded.Apps, RECORDING),
    STORAGE("storage", R.string.section_storage, Icons.Rounded.Storage),
    TRANSCRIPTS("transcripts", R.string.section_transcripts, Icons.AutoMirrored.Rounded.Notes),
    SUMMARIES("summaries", R.string.section_summaries, Icons.Rounded.AutoAwesome),
    AI_SEARCH("ai-search", R.string.ai_search_title, Symbols.Search),
    NOTIFICATIONS("notifications", R.string.section_notifications, Icons.Rounded.Notifications),
    APPEARANCE("appearance", R.string.section_appearance, Icons.Rounded.Palette),
    PRIVACY("privacy", R.string.section_privacy_security, Icons.Rounded.Lock),
    SETUP("setup", R.string.section_setup, Icons.Rounded.Build),
    ABOUT("about", R.string.section_about, Icons.Rounded.Info);

    companion object {
        fun of(key: String): SettingsPage? = entries.firstOrNull { it.key == key }
    }
}

private val groups = listOf(
    listOf(SettingsPage.RECORDING, SettingsPage.STORAGE, SettingsPage.TRANSCRIPTS, SettingsPage.SUMMARIES, SettingsPage.AI_SEARCH),
    listOf(SettingsPage.NOTIFICATIONS, SettingsPage.APPEARANCE, SettingsPage.PRIVACY),
    listOf(SettingsPage.SETUP, SettingsPage.ABOUT),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(readiness: Readiness, bottomPadding: Dp, onOpen: (SettingsPage) -> Unit, onSearch: () -> Unit) {
    val context = LocalContext.current
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val page = pageColor()
    var nano by remember { mutableStateOf<Summarizer.Availability?>(null) }
    LaunchedEffect(Unit) { nano = Summarizer.availability() }
    observedSettings()
    CallRules.get(context).version.collectAsState().value
    AppLock.get(context).version.collectAsState().value
    val update by Updates.state.collectAsState()
    val used = rememberSpaceUse()?.total
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = page,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium) },
                actions = {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onSearch) {
                        Icon(Symbols.Search, contentDescription = stringResource(R.string.settings_search_open))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = page),
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            groups.forEach { group ->
                item {
                    Group {
                        group.forEach { p ->
                            val (container, onContainer) = p.colors()
                            val summary = when (p) {
                                SettingsPage.RECORDING -> recordingSummary()
                                SettingsPage.CALL_APPS -> callAppsSummary()
                                SettingsPage.STORAGE -> storageSummary(used)
                                SettingsPage.TRANSCRIPTS -> transcriptsSummary(readiness)
                                SettingsPage.SUMMARIES -> summariesSummary(nano)
                                SettingsPage.AI_SEARCH -> aiSearchSummary()
                                SettingsPage.NOTIFICATIONS -> notificationsSummary()
                                SettingsPage.APPEARANCE -> appearanceSummary()
                                SettingsPage.PRIVACY -> privacySummary()
                                SettingsPage.SETUP -> setupSummary(readiness)
                                SettingsPage.ABOUT -> aboutSummary(update)
                            }
                            CategoryRow(p.icon, stringResource(p.title), summary, container, onContainer) { onOpen(p) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsPage.colors(): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (this) {
        SettingsPage.RECORDING, SettingsPage.CALL_APPS, SettingsPage.NOTIFICATIONS -> c.tertiaryContainer to c.onTertiaryContainer
        SettingsPage.STORAGE, SettingsPage.PRIVACY, SettingsPage.ABOUT -> c.secondaryContainer to c.onSecondaryContainer
        else -> c.primaryContainer to c.onPrimaryContainer
    }
}

@Composable
fun SettingsPageScreen(
    page: SettingsPage,
    readiness: Readiness,
    jobs: Map<String, Jobs.Progress>,
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    onReplayIntro: () -> Unit,
    onOpenBin: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    onChanged: () -> Unit,
) {
    val resources = LocalResources.current
    val focus = remember(page) { SettingsSearch.take(page)?.anchors(resources)?.takeIf { it.isNotEmpty() }?.let(::SettingsFocus) }
    CompositionLocalProvider(LocalSettingsFocus provides focus) {
    SettingsPageScaffold(stringResource(page.title), onBack) {
        when (page) {
            SettingsPage.RECORDING -> RecordingPage(readiness) { onOpenPage(SettingsPage.CALL_APPS) }
            SettingsPage.CALL_APPS -> CallAppsPage()
            SettingsPage.STORAGE -> StoragePage(onOpenBin)
            SettingsPage.TRANSCRIPTS -> TranscriptsPage(jobs, onChanged)
            SettingsPage.SUMMARIES -> SummariesPage(jobs, onChanged)
            SettingsPage.AI_SEARCH -> AiSearchPage(jobs[SearchModel.jobKey])
            SettingsPage.NOTIFICATIONS -> NotificationsPage()
            SettingsPage.APPEARANCE -> AppearancePage()
            SettingsPage.PRIVACY -> PrivacyPage()
            SettingsPage.SETUP -> SetupPage(readiness, onOpenSetup, onChanged)
            SettingsPage.ABOUT -> AboutPage(onReplayIntro)
        }
    }
    }
}
