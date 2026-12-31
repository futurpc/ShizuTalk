package app.shizutalk

import android.Manifest
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.shizutalk.calls.AppCalls
import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.ui.AppLanguage
import app.shizutalk.ui.CallsSelection
import app.shizutalk.ui.FloatingNavFab
import app.shizutalk.ui.FloatingNavItem
import app.shizutalk.ui.FloatingNavOverlay
import app.shizutalk.ui.floatingNavPadding
import app.shizutalk.ui.SearchSession
import app.shizutalk.ui.SearchScreen
import app.shizutalk.ui.CallJump
import app.shizutalk.ui.PlayRequest
import app.shizutalk.widget.WidgetPreview
import app.shizutalk.ui.onboarding.OnboardingScreen
import app.shizutalk.work.Notifications
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.shizutalk.ui.UpdateFromNotice
import app.shizutalk.update.UpdateNotice
import app.shizutalk.update.Updates
import app.shizutalk.calls.ContactPhotos
import app.shizutalk.data.CallStore
import app.shizutalk.data.Retention
import app.shizutalk.data.JobState
import app.shizutalk.data.Settings
import app.shizutalk.transcription.Speech
import app.shizutalk.ui.CallScreen
import app.shizutalk.ui.HomeScreen
import app.shizutalk.ui.LockGate
import app.shizutalk.ui.PageMotion
import app.shizutalk.ui.settings.SettingsPage
import app.shizutalk.ui.settings.SettingsPageScreen
import app.shizutalk.ui.settings.SettingsScreen
import app.shizutalk.ui.settings.SettingsSearch
import app.shizutalk.ui.settings.SettingsSearchScreen
import app.shizutalk.search.AiSearch
import app.shizutalk.security.AppLock
import app.shizutalk.ui.RecycleBinScreen
import app.shizutalk.ui.SetupScreen
import app.shizutalk.ui.ShizuTalkTheme
import app.shizutalk.ui.readiness
import app.shizutalk.work.CallService
import app.shizutalk.work.Foreground
import app.shizutalk.work.Jobs
import app.shizutalk.summary.NanoLimits
import app.shizutalk.access.Access

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_CALL_ID = "callId"
        const val EXTRA_PLAY = "play"
        const val EXTRA_SETUP = "setup"
        const val EXTRA_PAGE = "settingsPage"
        const val PAGE_STORAGE = "storage"
        const val PAGE_AI_SEARCH = "ai-search"
    }

    private val openCall = mutableStateOf<String?>(null)
    private val openSetup = mutableStateOf(false)
    private val openPage = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val themeMode = Settings.get(this).themeMode
        themeMode.apply(this)
        if (themeMode.forcesLight) setTheme(R.style.Theme_ShizuTalk_ChosenLight)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openCallFrom(intent)
        openSetup.value = savedInstanceState == null && intent.getBooleanExtra(EXTRA_SETUP, false)
        if (savedInstanceState == null && intent.getBooleanExtra(UpdateNotice.EXTRA_UPDATE, false)) UpdateNotice.requested.value = true
        if (savedInstanceState == null) openPage.value = intent.getStringExtra(EXTRA_PAGE)
        CallRecord.unknownTitle = getString(R.string.unknown_number)
        CallRecord.appCallTitle = getString(R.string.app_call_title)
        WidgetPreview.publish(this)
        val uiRtl = AppLanguage.isRtl(this)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (uiRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                ShizuTalkTheme { LockGate { AppRoot(openCall, openSetup, openPage) } }
            }
        }
    }

    private fun openCallFrom(intent: Intent) {
        val id = intent.getStringExtra(EXTRA_CALL_ID) ?: return
        val reopened = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        PlayRequest.callId.value = id.takeIf { !reopened && PlayRequest.allowed(this, intent.getStringExtra(EXTRA_PLAY)) }
        openCall.value = id
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    override fun onResume() {
        super.onResume()
        Foreground.resumed = true
        ContactPhotos.refresh()
    }

    override fun onPause() {
        Foreground.resumed = false
        super.onPause()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        AppLock.get(this).onLaunch()
        super.startActivityForResult(intent, requestCode, options)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun startIntentSenderForResult(
        intent: IntentSender,
        requestCode: Int,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
        options: Bundle?,
    ) {
        AppLock.get(this).onLaunch()
        super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openCallFrom(intent)
        if (intent.getBooleanExtra(EXTRA_SETUP, false)) openSetup.value = true
        if (intent.getBooleanExtra(UpdateNotice.EXTRA_UPDATE, false)) UpdateNotice.requested.value = true
        intent.getStringExtra(EXTRA_PAGE)?.let { openPage.value = it }
    }
}

private const val TABS = "tabs"
private const val SETTINGS_TAB = "settingsTab"
private const val CALL_SEARCH = "search"
private const val SETTINGS_SEARCH = "settingsSearch"

private val BackStackSaver = listSaver<SnapshotStateList<String>, String>(save = { it.toList() }, restore = { it.toMutableStateList() })

@Composable
private fun AppRoot(openCall: MutableState<String?>, openSetup: MutableState<Boolean>, openPage: MutableState<String?>) {
    val context = LocalContext.current
    val settings = Settings.get(context)
    val stack = rememberSaveable(saver = BackStackSaver) {
        when {
            !settings.onboardingDone -> mutableStateListOf("onboarding")
            !settings.disclaimerAccepted -> mutableStateListOf(TABS, "setup")
            else -> mutableStateListOf(TABS)
        }
    }
    var readiness by remember { mutableStateOf(readiness(context)) }
    val calls by CallStore.calls.collectAsState()
    val bin by CallStore.bin.collectAsState()
    val folders by CallStore.folders.collectAsState()
    var callFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val jobs by Jobs.running.collectAsState()
    val settingsVersion by settings.version.collectAsState()
    val update by Updates.state.collectAsState()
    val scope = rememberCoroutineScope()
    fun refresh() { readiness = readiness(context) }
    fun go(target: String) {
        if (stack.last() == target) return
        stack.remove(target)
        stack.add(target)
    }
    fun close(key: String) {
        if (stack.size > 1 && stack.last() == key) stack.removeAt(stack.lastIndex)
    }
    fun reset(vararg keys: String) {
        if (stack.toList() == keys.toList()) return
        stack.clear()
        stack.addAll(keys)
    }

    UpdateFromNotice()
    LaunchedEffect(openCall.value) {
        openCall.value?.let { reset(TABS, "call:$it"); openCall.value = null }
    }
    LaunchedEffect(openSetup.value) {
        if (openSetup.value && stack.last() != "onboarding" && stack.last() != "setup") reset(TABS, "setup")
        openSetup.value = false
    }
    LaunchedEffect(openPage.value) {
        val page = openPage.value?.let(SettingsPage::of)
        if (page != null && stack.last() != "onboarding" && stack.last() != "setup") {
            reset(*listOfNotNull(TABS, SETTINGS_TAB, page.parent?.let { "settings:${it.key}" }, "settings:${page.key}").toTypedArray())
        }
        openPage.value = null
    }
    LaunchedEffect(jobs.keys.filter { it.startsWith("pack:") }.size) { refresh() }
    LifecycleResumeEffect(Unit) {
        refresh()
        Access.refresh(context)
        reconcile(context)
        scope.launch { Updates.check(context, manual = false) }
        onPauseOrDispose {}
    }
    val nanoUntil by NanoLimits.until.collectAsState()
    LifecycleResumeEffect(nanoUntil) {
        val retry = if (nanoUntil > 0L) scope.launch {
            delay((nanoUntil - System.currentTimeMillis()).coerceAtLeast(0L) + 500L)
            queueNanoWork(context)
        } else null
        onPauseOrDispose { retry?.cancel() }
    }
    DisposableEffect(Unit) {
        val changed: () -> Unit = { scope.launch { refresh() } }
        Access.addListener(changed)
        onDispose { Access.removeListener(changed) }
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tabs = setOf(TABS, SETTINGS_TAB)
    val tabsBottom = floatingNavPadding()
    Box(Modifier.fillMaxSize()) {
        NavDisplay(
            backStack = stack,
            modifier = Modifier.background(MaterialTheme.colorScheme.background),
            onBack = { close(stack.last()) },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            transitionSpec = { PageMotion.between(initialState, targetState, rtl) },
            popTransitionSpec = { PageMotion.between(initialState, targetState, rtl) },
            predictivePopTransitionSpec = { PageMotion.swipeBack(initialState, targetState, rtl) },
            entryProvider = { key ->
                NavEntry(key, metadata = if (key in tabs) PageMotion.tab else emptyMap()) { s ->
                    when {
                        s == "onboarding" || s == "replay" -> OnboardingScreen(replay = s == "replay") {
                            if (s == "replay") {
                                close(s)
                            } else {
                                settings.onboardingDone = true
                                if (settings.disclaimerAccepted) reset(TABS) else reset(TABS, "setup")
                            }
                        }
                        s == "bin" -> RecycleBinScreen(bin, onBack = { close(s) })
                        s == "setup" -> SetupScreen(readiness, jobs[readiness.pack.jobKey()], onBack = { close(s) }, onChanged = ::refresh)
                        s == CALL_SEARCH -> SearchScreen(
                            calls = calls,
                            folders = folders,
                            onOpen = { id, at ->
                                if (at != null) CallJump.request(id, at)
                                go("call:$id")
                            },
                            onClose = { close(s) },
                        )
                        s == SETTINGS_SEARCH -> SettingsSearchScreen(onOpen = { go("settings:${it.page.key}") }, onClose = { close(s) })
                        s.startsWith("settings:") -> {
                            val page = SettingsPage.of(s.removePrefix("settings:"))
                            if (page == null) {
                                LaunchedEffect(Unit) { close(s) }
                            } else {
                                SettingsPageScreen(
                                    page, readiness, jobs,
                                    onBack = { close(s) },
                                    onOpenSetup = { go("setup") },
                                    onReplayIntro = { go("replay") },
                                    onOpenBin = { go("bin") },
                                    onOpenPage = { go("settings:${it.key}") },
                                    onChanged = ::refresh,
                                )
                            }
                        }
                        s.startsWith("call:") -> {
                            val id = s.removePrefix("call:")
                            val call = calls.firstOrNull { it.id == id }
                            if (call == null) {
                                LaunchedEffect(Unit) { close(s) }
                            } else {
                                CallScreen(
                                    call = call,
                                    job = jobs[id],
                                    packInstalled = readiness.packInstalled,
                                    onBack = { close(s) },
                                    onTranscribe = { pack -> CallService.process(context, id, transcribe = true, summarize = settings.autoSummarize, pack = pack) },
                                    onSummarize = { CallService.process(context, id, transcribe = false, summarize = true) },
                                    onDelete = { CallStore.trash(listOf(id)); close(s) },
                                )
                            }
                        }
                        else -> Box(Modifier.fillMaxSize()) {
                            val bottom = tabsBottom
                            if (s != SETTINGS_TAB) {
                                HomeScreen(
                                    calls = calls,
                                    jobs = jobs,
                                    readiness = readiness,
                                    recordMode = settingsVersion.let { settings.recordMode },
                                    transcribeOn = settingsVersion.let { settings.autoTranscribe },
                                    filter = callFilter,
                                    onFilter = { callFilter = it },
                                    onOpenCall = { go("call:$it") },
                                    onOpenSetup = { go("setup") },
                                    onOpenTranscripts = { go("settings:${SettingsPage.TRANSCRIPTS.key}") },
                                    update = update,
                                    onUpdate = { r -> scope.launch { Updates.install(context, r) } },
                                    onUpdateLater = { Updates.dismiss(context) },
                                    onDeleteCalls = { ids -> CallStore.trash(ids) },
                                    binCount = bin.size,
                                    onOpenBin = { go("bin") },
                                    onOpenSearch = { SearchSession.start(); go(CALL_SEARCH) },
                                    bottomPadding = bottom,
                                )
                            } else {
                                SettingsScreen(
                                    readiness, bottom,
                                    onOpen = { go("settings:${it.key}") },
                                    onSearch = { SettingsSearch.start(); go(SETTINGS_SEARCH) },
                                )
                            }
                        }
                    }
                }
            },
        )
        TabBar(
            tab = if (stack.last() == SETTINGS_TAB) "settings" else "calls",
            visible = stack.last() in tabs,
            onTab = { if (it == "settings") go(SETTINGS_TAB) else close(SETTINGS_TAB) },
            canRecord = readiness.canRecord,
        )
    }
}

@Composable
private fun BoxScope.TabBar(
    tab: String,
    visible: Boolean,
    onTab: (String) -> Unit,
    canRecord: Boolean,
) {
    val context = LocalContext.current
    val settings = Settings.get(context)
    val version by settings.version.collectAsState()
    val inCall = version.let { settings.inCall } && canRecord
    val recordingNow = version.let { settings.activeCallId != null }
    val items = listOf(
        FloatingNavItem("calls", Icons.Rounded.Call, stringResource(R.string.home_title)),
        FloatingNavItem("settings", Icons.Rounded.Settings, stringResource(R.string.settings_title)),
    )
    val current = if (items.any { it.key == tab }) tab else "calls"
    val fab: (@Composable () -> Unit)? = when {
        current != "calls" || !inCall -> null
        recordingNow -> ({
            FloatingNavFab(Icons.Rounded.Stop, stringResource(R.string.action_stop_recording), onClick = { CallService.stopRecording(context) })
        })
        else -> ({
            FloatingNavFab(Icons.Rounded.FiberManualRecord, stringResource(R.string.record_this_call), onClick = {
                val settings = Settings.get(context)
                CallService.startRecording(context, settings.callDirection ?: Direction.UNKNOWN, settings.callNumber)
            })
        })
    }
    val hidden = current == "calls" && CallsSelection.active
    FloatingNavOverlay(items = items, selectedKey = current, onSelect = onTab, fab = fab, visible = visible && !hidden)
}

private fun queueNanoWork(context: android.content.Context) {
    CallStore.calls.value
        .filter { it.summaryState == JobState.QUEUED && it.transcript == JobState.DONE }
        .forEach { CallService.process(context, it.id, transcribe = false, summarize = true) }
    if (Settings.get(context).activeCallId == null) CallService.headlines(context, CallStore.calls.value.filter { it.needsHeadline }.map { it.id })
}

private fun reconcile(context: android.content.Context) {
    val settings = Settings.get(context)
    Retention.sweep(context)
    CallStore.calls.value.filter { !CallService.handles(it.id) }.forEach { call ->
        if (call.transcript == JobState.RUNNING) {
            CallStore.update(call.id) { it.copy(transcript = JobState.FAILED, transcriptError = context.getString(R.string.error_interrupted)) }
        }
        if (call.summaryState == JobState.RUNNING) {
            CallStore.update(call.id) { it.copy(summaryState = JobState.FAILED, summaryError = context.getString(R.string.error_interrupted)) }
        }
    }
    val tm = context.getSystemService(TelephonyManager::class.java)
    val idle = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED &&
        runCatching { tm.callStateForSubscription == TelephonyManager.CALL_STATE_IDLE }.getOrDefault(false)
    if (idle && settings.lastPhoneState != "IDLE") {
        settings.lastPhoneState = "IDLE"
        settings.callDirection = null
        Notifications.cancelOffer(context)
    }
    val appCall = AppCalls.going(context)
    if (settings.activeCallId != null && idle && !appCall) {
        CallService.stopRecording(context)
        return
    }
    AppCalls.watch(context)
    AiSearch.wake()
    CallService.resumeWaiting(context)
    queueNanoWork(context)
    CallService.replaceLostPack(context)
    CallService.transcribeMissed(context)
}
