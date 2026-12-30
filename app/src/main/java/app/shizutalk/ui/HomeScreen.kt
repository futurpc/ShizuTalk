@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import android.content.Context
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhonelinkErase
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.shizutalk.R
import app.shizutalk.calls.Converts
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Notes
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.data.JobState
import app.shizutalk.data.RecordMode
import app.shizutalk.data.Settings
import app.shizutalk.drive.DriveFetch
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.drive.DriveSync
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.update.Updates
import app.shizutalk.work.CallService
import app.shizutalk.work.Jobs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    calls: List<CallRecord>,
    jobs: Map<String, Jobs.Progress>,
    readiness: Readiness,
    recordMode: RecordMode,
    transcribeOn: Boolean,
    filter: String?,
    onFilter: (String?) -> Unit,
    onOpenCall: (String) -> Unit,
    onOpenSetup: () -> Unit,
    onOpenTranscripts: () -> Unit,
    update: Updates.State,
    onUpdate: (Updates.Release) -> Unit,
    onUpdateLater: () -> Unit,
    onDeleteCalls: (List<String>) -> Unit,
    binCount: Int,
    onOpenBin: () -> Unit,
    onOpenSearch: () -> Unit,
    bottomPadding: Dp,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val folders by CallStore.folders.collectAsState()
    val current = CallsView.validFilter(filter, folders)
    val visible = remember(calls, current) { CallsView.inFilter(calls, current) }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val selecting = selected.isNotEmpty()
    var confirmDelete by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Folder?>(null) }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drive = DrivePrefs.get(context)
    drive.version.collectAsState().value
    val swipes = rememberCallSwipes()
    var fetching by rememberSaveable { mutableStateOf(listOf<String>()) }
    val fetches by DriveFetch.states.collectAsState()
    fun say(text: String, long: Boolean = false) = swipes.say(text, long)
    LaunchedEffect(fetching, fetches) {
        if (fetching.isEmpty() || fetching.any { fetches[it]?.running == true }) return@LaunchedEffect
        val failed = fetching.count { fetches[it]?.error != null }
        val done = fetching.count { CallStore.get(it)?.audioDeleted == false }
        fetching = emptyList()
        val res = context.resources
        val text = listOfNotNull(
            res.getQuantityString(R.plurals.drive_downloaded, done, done).takeIf { done > 0 },
            res.getQuantityString(R.plurals.drive_download_failed, failed, failed).takeIf { failed > 0 },
        ).joinToString(" ")
        if (text.isNotEmpty()) say(text, long = failed > 0)
    }
    if (moving) {
        val shared = remember(selected, calls) { CallsView.sharedCategory(calls.filter { it.id in selected }) }
        FolderPickerDialog(folders, shared.id, mixed = shared.mixed, onPick = { CallStore.move(selected, it); moving = false; selected = emptyList() }, onDismiss = { moving = false })
    }
    if (creating) {
        CategoryEditDialog(null, onSave = { name, icon -> onFilter(CallStore.createFolder(name, icon).id); creating = false }, onDismiss = { creating = false })
    }
    renaming?.let { id -> folders.firstOrNull { it.id == id } }?.let { f ->
        CategoryEditDialog(f, onSave = { name, icon -> CallStore.editFolder(f.id, name, icon); renaming = null }, onDismiss = { renaming = null })
    }
    choosing?.let { id ->
        folders.firstOrNull { it.id == id }?.let { CategoryRulesDialog(it, calls) { choosing = null } }
    }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.folder_delete_title, f.name)) },
            text = { Text(stringResource(R.string.folder_delete_text)) },
            confirmButton = { DialogConfirm(stringResource(R.string.delete), onClick = { CallStore.deleteFolder(f.id); deleting = null }, danger = true) },
            dismissButton = { DialogCancel(onClick = { deleting = null }) },
        )
    }
    val ids = remember(calls) { calls.map { it.id }.toSet() }
    LaunchedEffect(ids) { selected = selected.filter { it in ids } }
    BackHandler(enabled = selecting) { selected = emptyList() }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    val chosen = calls.filter { it.id in selected }
    val allPinned = chosen.isNotEmpty() && chosen.all { it.pinned }
    fun backUp() {
        val request = DriveSync.backUpCalls(context, selected)
        selected = emptyList()
        backupNote(context, request)?.let { (text, long) -> say(text, long) }
    }
    fun download() {
        val ids = DriveFetch.toPhone(context, chosen)
        selected = emptyList()
        if (ids.isEmpty()) return
        fetching = (fetching + ids).distinct()
        say(context.resources.getQuantityString(R.plurals.drive_downloading_calls, ids.size, ids.size))
    }
    var sharing by rememberSaveable { mutableStateOf(listOf<String>()) }
    fun share() {
        val ready = CallsView.shareable(chosen)
        val inDrive = chosen.count { it.onlyInDrive }
        selected = emptyList()
        if (inDrive > 0) say(context.resources.getQuantityString(R.plurals.share_only_in_drive, inDrive, inDrive), long = true)
        if (ready.isEmpty()) return
        shareCalls(context, ready)
        sharing = ready.map { it.id }
    }
    if (sharing.isNotEmpty()) {
        val mixing = remember(sharing) { calls.any { it.id in sharing && it.channels == 2 } }
        ShareCalls(sharing, mixing) { sharing = emptyList() }
    }
    if (converting) ConvertDialog(selected, onDownload = { converting = false; download() }.takeIf { drive.connected }) { converting = false; selected = emptyList() }
    var removingCopies by remember { mutableStateOf(false) }
    if (removingCopies) {
        RemoveCopyDialog(onConfirm = {
            removingCopies = false
            val ids = chosen.filter { it.copyInDrive }.map { it.id }
            selected = emptyList()
            scope.launch {
                val removed = DriveSync.removeFromPhone(context, ids)
                say(removedNote(context, removed, ids.size - removed), long = removed < ids.size)
            }
        }, onDismiss = { removingCopies = false })
    }
    var askTranscribe by remember { mutableStateOf<TranscribePlan?>(null) }
    fun startTranscribing(ids: List<String>) {
        askTranscribe = null
        selected = emptyList()
        val summarize = Settings.get(context).autoSummarize
        ids.forEach { CallService.process(context, it, transcribe = true, summarize = summarize) }
    }
    fun transcribeChosen() {
        val ids = chosen.filter { canTranscribeMany(it, readiness.packInstalled, drive.connected) }.map { it.id }
        scope.launch {
            val plan = withContext(Dispatchers.IO) { transcribePlan(ids) { CallStore.transcript(it)?.edited == true } }
            if (plan.edited.isEmpty()) startTranscribing(plan.plain) else askTranscribe = plan
        }
    }
    askTranscribe?.let { plan ->
        TranscribeManyDialog(plan, onStart = ::startTranscribing, onDismiss = { askTranscribe = null })
    }
    fun act(action: BarAction) {
        when (action) {
            BarAction.PIN -> { pinCalls(context, selected, !allPinned); selected = emptyList() }
            BarAction.SHARE -> share()
            BarAction.BACK_UP -> backUp()
            BarAction.DOWNLOAD -> download()
            BarAction.CATEGORY -> moving = true
            BarAction.CONVERT -> converting = true
            BarAction.REMOVE_COPY -> removingCopies = true
            BarAction.TRANSCRIBE -> transcribeChosen()
            BarAction.DELETE -> confirmDelete = true
        }
    }
    if (confirmDelete) {
        val plan = remember(selected, calls) { CallsView.deletePlan(calls, selected) }
        val n = plan.unpinned.size + plan.pinned.size
        val days = Settings.get(LocalContext.current).binDays
        val binText = if (days > 0) stringResource(R.string.delete_calls_text, periodFor(days)) else stringResource(R.string.delete_calls_text_never)
        fun delete(ids: List<String>) { confirmDelete = false; onDeleteCalls(ids); selected = emptyList() }
        if (plan.pinned.isNotEmpty() && plan.unpinned.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                icon = { Icon(Symbols.StarFilled, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                title = { Text(pluralStringResource(R.plurals.delete_pinned_title, plan.pinned.size, plan.pinned.size)) },
                text = { Text(pluralStringResource(R.plurals.delete_pinned_selected, n, n) + " " + pluralStringResource(R.plurals.delete_pinned_count, plan.pinned.size, plan.pinned.size) + " " + binText) },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        DangerTextButton(stringResource(R.string.delete_pinned_all), onClick = { delete(plan.unpinned + plan.pinned) })
                        DialogConfirm(stringResource(R.string.delete_pinned_keep), onClick = { delete(plan.unpinned) })
                    }
                },
                dismissButton = { DialogCancel(onClick = { confirmDelete = false }) },
            )
        } else {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(pluralStringResource(R.plurals.delete_calls_title, n, n)) },
                text = {
                    val pinnedNote = if (plan.pinned.isNotEmpty()) pluralStringResource(R.plurals.delete_all_pinned, n, n) + " " else ""
                    Text(pinnedNote + binText)
                },
                confirmButton = {
                    DialogConfirm(stringResource(R.string.delete), onClick = { delete(plan.unpinned + plan.pinned) }, danger = true)
                },
                dismissButton = { DialogCancel(onClick = { confirmDelete = false }) },
            )
        }
    }
    LaunchedEffect(selecting) { CallsSelection.active = selecting }
    DisposableEffect(Unit) { onDispose { CallsSelection.active = false } }
    val listState = rememberLazyListState()
    val drag = rememberDragSelect(
        listState,
        order = remember(visible, current) { DragSelect.order(visible, current) },
        idOf = { key -> (key as? String)?.removePrefix("$current/") },
        selection = { selected },
        onChange = { selected = it },
    )
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = selected.size.takeIf { it > 0 },
                contentKey = { it != null },
                transitionSpec = {
                    (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { -it / 3 })
                        .togetherWith(fadeOut(motion.fastEffectsSpec()))
                },
                label = "selectionBar",
            ) { count ->
            if (count != null) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { selected = emptyList() }) { Icon(Symbols.Close, contentDescription = stringResource(R.string.selection_clear)) }
                    },
                    title = {
                        AnimatedContent(
                            targetState = count,
                            transitionSpec = {
                                val up = targetState > initialState
                                (slideInVertically(motion.fastSpatialSpec()) { if (up) it else -it } + fadeIn(motion.fastEffectsSpec()))
                                    .togetherWith(slideOutVertically(motion.fastSpatialSpec()) { if (up) -it else it } + fadeOut(motion.fastEffectsSpec()))
                            },
                            label = "selectedCount",
                        ) { n -> Text(pluralStringResource(R.plurals.selected_count, n, n)) }
                    },
                    actions = {
                        val selectable = visible.filterNot { it.inProgress }.map { it.id }
                        if (count < selectable.size) {
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { selected = selectable }) {
                                Icon(Symbols.SelectAll, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                Text(stringResource(R.string.select_all))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium) },
                    actions = {
                        if (binCount > 0) BinAction(binCount, onOpenBin)
                        if (calls.isNotEmpty()) {
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onOpenSearch) {
                                Icon(Symbols.Search, contentDescription = stringResource(R.string.search_open))
                            }
                        }
                    },
                    scrollBehavior = scroll,
                )
            }
            }
        },
    ) { padding ->
        val warning = CallsView.warning(
            readiness.disclaimer, readiness.access, readiness.phone, readiness.notifications, readiness.packInstalled, transcribeOn, readiness.way,
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize().dragToSelect(drag),
        ) {
            if (update is Updates.State.Available || update is Updates.State.Downloading) {
                item(key = "update") { Box(Modifier.listMotion(this).padding(bottom = 6.dp)) { UpdateCard(update, onUpdate, onUpdateLater) } }
            }
            if (warning != null) {
                item(key = "warning") {
                    Box(Modifier.listMotion(this).padding(bottom = 6.dp)) {
                        WarningBanner(warning, readiness.pack, onClick = if (warning == HomeWarning.SPEECH) onOpenTranscripts else onOpenSetup)
                    }
                }
            }
            if (calls.isNotEmpty() || folders.isNotEmpty()) {
                item(key = "categories") {
                    Box(Modifier.listMotion(this)) {
                        CategoryChips(
                            folders, current,
                            onSelect = { onFilter(it); selected = emptyList() },
                            onNew = { creating = true },
                            onRename = { renaming = it.id },
                            onContacts = { choosing = it.id },
                            onDelete = { deleting = it },
                        )
                    }
                }
            }
            if (calls.isEmpty()) {
                item(key = "empty") { Box(Modifier.listMotion(this)) { EmptyState(recordMode) } }
            } else if (visible.isEmpty()) {
                item(key = "$current/empty") {
                    Box(Modifier.listMotion(this)) {
                        val builtIn = BuiltInFilter.of(current)
                        if (builtIn != null) {
                            EmptyFilter(builtIn.icon, builtIn.tint(), stringResource(builtIn.emptyTitle), if (builtIn == BuiltInFilter.PINNED) stringResource(R.string.filter_empty_pinned_text) else null)
                        } else {
                            val name = folders.firstOrNull { it.id == current }?.name.orEmpty()
                            EmptyFilter(Icons.AutoMirrored.Rounded.Label, MaterialTheme.colorScheme.onSecondaryContainer, stringResource(R.string.category_empty_title, name), stringResource(R.string.folder_empty)) {
                                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { choosing = current }) { Text(stringResource(R.string.category_rules)) }
                            }
                        }
                    }
                }
            } else {
                val (pinnedCalls, others) = CallsView.pinnedFirst(visible, current)
                val entries = buildList {
                    if (pinnedCalls.isNotEmpty()) {
                        add(HomeEntry.Header("pinned-header", null, first = true))
                        pinnedCalls.forEachIndexed { index, call -> add(HomeEntry.Row(call, index, pinnedCalls.size)) }
                    }
                    CallsView.byDay(others) { dayLabel(context, it.startedAt) }.forEachIndexed { groupIndex, (day, group) ->
                        add(HomeEntry.Header("day-$day", day, first = groupIndex == 0 && pinnedCalls.isEmpty()))
                        group.forEachIndexed { index, call -> add(HomeEntry.Row(call, index, group.size)) }
                    }
                }
                items(entries, key = { entry -> "$current/${entry.key}" }, contentType = { entry -> entry is HomeEntry.Row }) { entry ->
                    when (entry) {
                        is HomeEntry.Header -> Text(
                            entry.text ?: stringResource(R.string.pinned_section),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.listMotion(this).padding(start = 8.dp, top = animatedDp(if (entry.first) 8.dp else 16.dp, instant = false), bottom = 4.dp),
                        )
                        is HomeEntry.Row -> {
                            val call = entry.call
                            val shape = animatedSegmentShape(segmentOf(entry.index, entry.size), instant = false)
                            Box(Modifier.listMotion(this).zIndex(liftOnChange(call.pinned))) {
                                SwipeableCall(swipes, call, shape, enabled = !selecting) { swipe ->
                                    CallRow(
                                        call, jobs[call.id],
                                        shape = shape,
                                        selected = call.id in selected,
                                        onLongClick = if (call.inProgress) null else ({ toggle(call.id) }),
                                        modifier = swipe,
                                    ) {
                                        if (drag.longPressed) return@CallRow
                                        if (selecting) { if (!call.inProgress) toggle(call.id) } else onOpenCall(call.id)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    CallSwipesHost(swipes, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding))
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = chosen.takeIf { it.isNotEmpty() },
        contentKey = { it != null },
        modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = {
            (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 } + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.9f))
                .togetherWith(fadeOut(motion.fastEffectsSpec()) + slideOutVertically(motion.fastSpatialSpec()) { it / 2 })
                .using(SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() })
        },
        label = "selectionToolbar",
    ) { picked ->
        if (picked == null) return@AnimatedContent
        val pinnedAll = picked.all { it.pinned }
        val canDownload = drive.connected && picked.any { it.onlyInDrive }
        val transcribable = picked.filter { canTranscribeMany(it, readiness.packInstalled, drive.connected) }
        val again = transcribable.any { it.transcript == JobState.DONE }
        val bar = CallsView.selectionBar(
            backUp = drive.active, download = canDownload, convert = Converts.offered(picked, canDownload), share = CallsView.shareable(picked).isNotEmpty(),
            removeCopy = drive.connected && picked.any { it.copyInDrive }, transcribe = transcribable.isNotEmpty(),
        )
        val toolbarShape = FloatingToolbarDefaults.ContainerShape
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.floatingLift(toolbarShape, MaterialTheme.colorScheme.primary),
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            shape = toolbarShape,
        ) {
            bar.shown.forEach { action ->
                SelectionAction(action.icon(pinnedAll), action.label(pinnedAll, short = true, again), danger = action == BarAction.DELETE, onClick = { act(action) })
            }
            if (bar.more.isNotEmpty()) {
                Box {
                    var open by remember { mutableStateOf(false) }
                    SelectionAction(Icons.Rounded.MoreVert, stringResource(R.string.selection_more), onClick = { open = true })
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        bar.more.forEach { action ->
                            DropdownMenuItem(
                                text = { Text(action.label(pinnedAll, short = false, again)) },
                                leadingIcon = { Icon(action.icon(pinnedAll), contentDescription = null) },
                                onClick = { open = false; act(action) },
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TranscribeManyDialog(plan: TranscribePlan, onStart: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val edited = plan.edited.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transcribe_again_title)) },
        text = {
            Text(
                if (plan.plain.isEmpty()) pluralStringResource(R.plurals.transcribe_again_edited_all, edited, edited)
                else pluralStringResource(R.plurals.transcribe_again_edited_some, edited, edited),
            )
        },
        confirmButton = {
            if (plan.plain.isEmpty()) {
                DialogConfirm(stringResource(R.string.transcribe_again), onClick = { onStart(plan.edited) })
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DangerTextButton(stringResource(R.string.transcribe_again_include_edited), onClick = { onStart(plan.plain + plan.edited) })
                    DialogConfirm(stringResource(R.string.transcribe_again_skip_edited), onClick = { onStart(plan.plain) })
                }
            }
        },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

private sealed interface HomeEntry {
    val key: String

    data class Header(override val key: String, val text: String?, val first: Boolean) : HomeEntry

    data class Row(val call: CallRecord, val index: Int, val size: Int) : HomeEntry {
        override val key: String get() = call.id
    }
}

private fun BarAction.icon(allPinned: Boolean): ImageVector = when (this) {
    BarAction.PIN -> if (allPinned) Symbols.Star else Symbols.StarFilled
    BarAction.SHARE -> Icons.Rounded.Share
    BarAction.BACK_UP -> Icons.Rounded.CloudUpload
    BarAction.DOWNLOAD -> Icons.Rounded.CloudDownload
    BarAction.CATEGORY -> Symbols.Label
    BarAction.CONVERT -> Symbols.Convert
    BarAction.REMOVE_COPY -> Icons.Rounded.PhonelinkErase
    BarAction.TRANSCRIBE -> Icons.Rounded.Refresh
    BarAction.DELETE -> Symbols.Delete
}

@Composable
private fun BarAction.label(allPinned: Boolean, short: Boolean, again: Boolean): String = stringResource(
    when (this) {
        BarAction.PIN -> if (allPinned) R.string.unpin else R.string.pin
        BarAction.SHARE -> R.string.share
        BarAction.BACK_UP -> R.string.selection_backup
        BarAction.DOWNLOAD -> if (short) R.string.selection_download else R.string.drive_download
        BarAction.CATEGORY -> R.string.selection_category
        BarAction.CONVERT -> R.string.convert_short
        BarAction.REMOVE_COPY -> R.string.drive_remove_copy
        BarAction.TRANSCRIBE -> if (again) R.string.transcribe_again else R.string.transcribe
        BarAction.DELETE -> R.string.delete
    },
)

fun backupNote(context: Context, request: DriveSync.Request): Pair<String, Boolean>? {
    val n = request.calls
    if (n == 0) return null
    val res = context.resources
    val waiting = when (request.waiting) {
        DriveSync.Waiting.WIFI -> R.string.drive_waiting_wifi
        DriveSync.Waiting.NETWORK -> R.string.drive_waiting_network
        DriveSync.Waiting.CHARGING -> R.string.drive_waiting_charging
        DriveSync.Waiting.SOON, null -> null
    }
    return if (waiting == null) res.getQuantityString(R.plurals.drive_backing_up, n, n) to false
    else res.getQuantityString(R.plurals.drive_backup_queued, n, n) + "\n" + res.getString(waiting) to true
}

object CallsSelection {
    var active by mutableStateOf(false)
}

@Composable
internal fun SelectionAction(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else LocalContentColor.current
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick, role = Role.Button)
            .widthIn(min = 72.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
}

@Composable
private fun WarningBanner(warning: HomeWarning, pack: SpeechPack, onClick: () -> Unit) {
    val (text, action) = when (warning) {
        HomeWarning.SETUP -> stringResource(R.string.warning_setup) to R.string.warning_action_setup
        HomeWarning.SHIZUKU_MISSING -> stringResource(R.string.warning_shizuku_missing) to R.string.warning_action_fix
        HomeWarning.SHIZUKU_STOPPED -> stringResource(R.string.warning_shizuku_stopped) to R.string.warning_action_fix
        HomeWarning.SHIZUKU -> stringResource(R.string.warning_shizuku) to R.string.warning_action_fix
        HomeWarning.BUILT_IN_UNPAIRED -> stringResource(R.string.warning_built_in_unpaired) to R.string.warning_action_fix
        HomeWarning.BUILT_IN_STOPPED -> stringResource(R.string.warning_built_in_stopped) to R.string.warning_action_fix
        HomeWarning.PERMISSION -> stringResource(R.string.warning_permission) to R.string.warning_action_fix
        HomeWarning.SPEECH -> packMissingText(LocalContext.current, pack) to R.string.warning_action_download
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.errorContainer)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (warning == HomeWarning.SPEECH) Icons.Rounded.Translate else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
            Text(stringResource(action), fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryChips(
    folders: List<Folder>,
    current: String?,
    onSelect: (String?) -> Unit,
    onNew: () -> Unit,
    onRename: (Folder) -> Unit,
    onContacts: (Folder) -> Unit,
    onDelete: (Folder) -> Unit,
) {
    val settings = Settings.get(LocalContext.current)
    val version by settings.version.collectAsState()
    val byId = folders.associateBy { it.id }
    val stored = remember(version, folders) { ChipOrder.merge(settings.chipOrder, BuiltInFilter.entries.map { it.key } + folders.map { it.id }) }
    var dragged by remember { mutableStateOf<List<String>?>(null) }
    fun shown(): List<String> = dragged?.let { ChipOrder.merge(it, stored) } ?: stored
    val order = shown()
    LaunchedEffect(stored) { if (dragged == stored) dragged = null }
    val earlier = stringResource(R.string.chip_move_earlier)
    val later = stringResource(R.string.chip_move_later)
    val menuLabel = stringResource(R.string.more_options)
    val drag = rememberChipDragState(
        hasMenu = { it in byId },
        onMove = { from, to -> shown().let { now -> dragged = ChipOrder.moveTo(now, from, now.indexOf(to)) } },
        onDrop = { shown().let { now -> if (now != stored) settings.chipOrder = now else dragged = null } },
    )
    LookaheadScope {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            CategoryChip(stringResource(R.string.category_all), current == null, onClick = { onSelect(null) })
            if (folders.isEmpty()) {
                CategoryChip(stringResource(R.string.folder_new), false, icon = Icons.Rounded.Add, onClick = onNew)
            } else {
                CategoryChip(null, false, icon = Icons.Rounded.Add, description = stringResource(R.string.folder_new), onClick = onNew)
            }
            order.forEachIndexed { index, id ->
                key(id) {
                    val builtIn = BuiltInFilter.of(id)
                    val folder = byId[id]
                    fun move(by: Int) { settings.chipOrder = ChipOrder.move(shown(), id, by) }
                    val actions = buildList {
                        if (index > 0) add(CustomAccessibilityAction(earlier) { move(-1); true })
                        if (index < order.lastIndex) add(CustomAccessibilityAction(later) { move(1); true })
                    }
                    val select = { onSelect(if (current == id) null else id) }
                    ReorderableChip(drag, id) { lifted ->
                        if (builtIn != null) {
                            CategoryChip(stringResource(builtIn.label), current == id, icon = builtIn.icon, iconTint = builtIn.tint(), actions = actions, lifted = lifted, drag = drag, dragKey = id, onClick = select)
                        } else if (folder != null) {
                            CategoryChip(folder.name, current == id, custom = folder.icon, actions = actions, lifted = lifted, drag = drag, dragKey = id, menuLabel = menuLabel, onMenu = { drag.openMenu(id) }, onClick = select)
                            DropdownMenu(expanded = drag.menuKey == id, onDismissRequest = drag::closeMenu) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.folder_rename)) },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = { drag.closeMenu(); onRename(folder) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.category_rules)) },
                                    leadingIcon = { Icon(Icons.Rounded.FilterList, contentDescription = null) },
                                    onClick = { drag.closeMenu(); onContacts(folder) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.folder_delete), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { drag.closeMenu(); onDelete(folder) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryChip(
    label: String?,
    selected: Boolean,
    icon: ImageVector? = null,
    custom: String? = null,
    iconTint: Color? = null,
    description: String? = null,
    actions: List<CustomAccessibilityAction> = emptyList(),
    lifted: Boolean = false,
    drag: ChipDragState? = null,
    dragKey: String? = null,
    menuLabel: String? = null,
    onMenu: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val shape = RoundedCornerShape(8.dp)
    val container by animateColorAsState(
        when {
            selected -> colors.secondaryContainer
            lifted -> colors.surfaceContainerHigh
            else -> colors.secondaryContainer.copy(alpha = 0f)
        },
        motion.fastEffectsSpec(),
        label = "chipContainer",
    )
    val lift by animateDpAsState(if (lifted) FilterChipDefaults.filterChipElevation().draggedElevation else 0.dp, motion.fastEffectsSpec(), label = "chipLift")
    val outline by animateColorAsState(if (selected) colors.outlineVariant.copy(alpha = 0f) else colors.outlineVariant, motion.fastEffectsSpec(), label = "chipOutline")
    val tint by animateColorAsState(if (selected) colors.onSecondaryContainer else iconTint ?: colors.onSurfaceVariant, motion.fastEffectsSpec(), label = "chipIcon")
    val ink by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.onSurface, motion.fastEffectsSpec(), label = "chipLabel")
    Row(
        Modifier
            .height(32.dp)
            .graphicsLayer {
                shadowElevation = lift.toPx()
                this.shape = shape
            }
            .clip(shape)
            .background(container)
            .border(1.dp, outline, shape)
            .clickable(onClick = onClick, role = Role.Tab)
            .then(if (drag != null && dragKey != null) Modifier.dragToReorder(drag, dragKey) else Modifier)
            .semantics {
                this.selected = selected
                if (description != null) contentDescription = description
                if (actions.isNotEmpty()) customActions = actions
                if (onMenu != null) onLongClick(menuLabel) { onMenu(); true }
            }
            .padding(start = if (selected || icon != null || custom != null) 8.dp else 16.dp, end = if (label == null) 8.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val leading = if (selected) Icons.Rounded.Check else icon
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            if (label != null) Spacer(Modifier.width(8.dp))
        } else if (custom != null) {
            CategoryIcon(custom, 18.dp, tint, Symbols.Label)
            Spacer(Modifier.width(8.dp))
        }
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        }
    }
}

private val BuiltInFilter.label: Int
    get() = when (this) {
        BuiltInFilter.INCOMING -> R.string.filter_incoming
        BuiltInFilter.OUTGOING -> R.string.filter_outgoing
        BuiltInFilter.PINNED -> R.string.filter_pinned
    }

private val BuiltInFilter.emptyTitle: Int
    get() = when (this) {
        BuiltInFilter.INCOMING -> R.string.filter_empty_incoming
        BuiltInFilter.OUTGOING -> R.string.filter_empty_outgoing
        BuiltInFilter.PINNED -> R.string.filter_empty_pinned
    }

private val BuiltInFilter.icon: ImageVector
    get() = when (this) {
        BuiltInFilter.INCOMING -> Symbols.CallReceived
        BuiltInFilter.OUTGOING -> Symbols.CallMade
        BuiltInFilter.PINNED -> Symbols.StarFilled
    }

@Composable
private fun BuiltInFilter.tint(): Color = when (this) {
    BuiltInFilter.INCOMING -> directionColor(Direction.INCOMING)
    BuiltInFilter.OUTGOING -> directionColor(Direction.OUTGOING)
    BuiltInFilter.PINNED -> MaterialTheme.colorScheme.tertiary
}

@Composable
private fun EmptyState(mode: RecordMode) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(88.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(40.dp))
        }
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(mode.hint()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun EmptyFilter(icon: ImageVector, tint: Color, title: String, text: String?, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(top = 40.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(72.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        action()
    }
}

@Composable
fun CallRow(
    call: CallRecord,
    job: Jobs.Progress?,
    shape: Shape = MaterialTheme.shapes.medium,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            selected -> 0.985f
            else -> 1f
        },
        animationSpec = motion.fastSpatialSpec(),
        label = "rowScale",
    )
    val background by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainerLow, motion.defaultEffectsSpec(), label = "rowColor")
    val avatar by animateColorAsState(if (selected) colors.primary else colors.primaryContainer, motion.defaultEffectsSpec(), label = "avatarColor")
    val corner by animateIntAsState(if (selected) 30 else 50, motion.defaultSpatialSpec(), label = "avatarShape")
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .semantics { if (onLongClick != null) this.onLongClick(action = { onLongClick(); true }) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(AvatarSize).clip(RoundedCornerShape(percent = corner)).background(avatar)) {
            AnimatedContent(
                targetState = selected,
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (scaleIn(motion.fastSpatialSpec(), initialScale = 0.4f) + fadeIn(motion.fastEffectsSpec()))
                        .togetherWith(scaleOut(motion.fastSpatialSpec(), targetScale = 0.4f) + fadeOut(motion.fastEffectsSpec()))
                },
                label = "avatarContent",
            ) { isSelected ->
                if (isSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(22.dp))
                } else {
                    CallAvatar(call, colors.onPrimaryContainer)
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(isolate(call.title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CallHeadline(call)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (directionIcon(call.direction) != null) {
                    DirectionArrow(call.direction, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                call.appPackage?.let { CallAppIcon(it, 14.dp, gap = 4.dp) }
                Text(
                    rowSubtitle(call, job),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (call.inProgress) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (call.inProgress) FontWeight.SemiBold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                CallsView.formatLabel(call)?.let { label ->
                    Spacer(Modifier.width(8.dp))
                    FormatTag(label, selected)
                }
                if (CallsView.hasOwnNote(call)) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Symbols.Note, contentDescription = stringResource(R.string.row_own_note), tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatTime(context, call.startedAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(
                    visible = call.pinned,
                    enter = scaleIn(motion.fastSpatialSpec(), initialScale = 0.3f) + fadeIn(motion.fastEffectsSpec()),
                    exit = scaleOut(motion.fastSpatialSpec(), targetScale = 0.3f) + fadeOut(motion.fastEffectsSpec()),
                ) {
                    Icon(Symbols.StarFilled, contentDescription = stringResource(R.string.pinned), tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                }
                if (call.summaryState == JobState.DONE) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.summary_ready), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                }
                DriveMark(call)
            }
        }
    }
}

@Composable
private fun FormatTag(label: String, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (selected) colors.onSecondary else colors.onSecondaryContainer,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) colors.secondary else colors.secondaryContainer)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
fun CallHeadline(call: CallRecord) {
    val text = call.headline?.takeIf { it.isNotBlank() }?.let(Notes::oneLine) ?: return
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun rowSubtitle(call: CallRecord, job: Jobs.Progress?): String {
    val app = call.appName?.takeUnless { call.titledByApp }?.let { isolate(it) + " · " }.orEmpty()
    return app + rowStatus(call, job)
}

@Composable
private fun rowStatus(call: CallRecord, job: Jobs.Progress?): String {
    if (call.inProgress) return stringResource(R.string.row_recording)
    if (call.error != null) return stringResource(R.string.row_failed)
    val duration = formatDuration(call.durationMs)
    val status = when {
        job != null -> job.fraction?.let { stringResource(R.string.row_working_percent, (it * 100).toInt()) } ?: stringResource(R.string.row_working)
        call.summaryState == JobState.DONE -> stringResource(R.string.row_summary)
        call.transcript == JobState.DONE && call.noSpeech -> stringResource(R.string.row_no_speech)
        call.transcript == JobState.DONE -> stringResource(R.string.row_transcript)
        call.transcript == JobState.QUEUED || call.transcript == JobState.RUNNING -> stringResource(R.string.row_working)
        else -> null
    }
    return if (status != null) "$duration · $status" else duration
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BinAction(count: Int, onClick: () -> Unit) {
    val label = stringResource(R.string.recycle_bin)
    val amount = pluralStringResource(R.plurals.folder_calls, count, count)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClick, modifier = Modifier.semantics { stateDescription = amount }) {
                Icon(Symbols.Delete, contentDescription = label)
            }
            BadgedBox(badge = { Badge { Text(CallsView.binBadge(count).orEmpty()) } }, modifier = Modifier.clearAndSetSemantics {}) {
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}
