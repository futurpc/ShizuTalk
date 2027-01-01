@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.material3.IconButtonDefaults
import app.shizutalk.data.TranscriptEdits
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ContentCut
import app.shizutalk.data.Settings
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.height
import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PhonelinkErase
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallSides
import app.shizutalk.data.CallStore
import app.shizutalk.data.ContactLanguages
import app.shizutalk.work.CallService
import app.shizutalk.data.Direction
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import app.shizutalk.drive.CallText
import app.shizutalk.drive.DriveBackup
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.drive.DriveSync
import app.shizutalk.drive.callTextWords
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.shizutalk.summary.LocalModel
import app.shizutalk.summary.Summarizer
import app.shizutalk.summary.SummaryEngine
import app.shizutalk.work.Jobs
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechGate
import app.shizutalk.transcription.SpeechPack

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallScreen(
    call: CallRecord,
    job: Jobs.Progress?,
    packInstalled: Boolean,
    onBack: () -> Unit,
    onTranscribe: (SpeechPack?) -> Unit,
    onSummarize: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun say(text: String, long: Boolean = false) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }
    var transcriptState by remember(call.id, call.transcript) { mutableStateOf(CallStore.transcript(call.id)) }
    val transcript: Transcript? = transcriptState
    var editing by remember(call.id) { mutableStateOf<Int?>(null) }
    var adding by remember(call.id) { mutableStateOf<Int?>(null) }
    var addingAt by remember(call.id) { mutableStateOf<Long?>(null) }
    var reveal by remember(call.id) { mutableStateOf<Int?>(null) }
    fun saveLines(next: Transcript) {
        snackbar.currentSnackbarData?.dismiss()
        CallStore.saveTranscript(call.id, next)
        transcriptState = next
    }
    fun addLine(before: Transcript, next: Transcript) {
        saveLines(next)
        scope.launch {
            val result = snackbar.showSnackbar(resources.getString(R.string.line_added), actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) TranscriptEdits.undo(transcriptState, before, next)?.let(::saveLines)
        }
    }
    fun deleteLines(t: Transcript, indexes: Set<Int>) {
        val next = TranscriptEdits.delete(t, indexes, System.currentTimeMillis())
        saveLines(next)
        scope.launch {
            val text = if (indexes.size == 1) resources.getString(R.string.line_deleted) else resources.getQuantityString(R.plurals.lines_deleted, indexes.size, indexes.size)
            val result = snackbar.showSnackbar(text, actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) TranscriptEdits.undo(transcriptState, t, next)?.let(::saveLines)
        }
    }
    var picked by remember(call.id, transcript) { mutableStateOf(emptySet<Int>()) }
    fun toggleLine(index: Int) { picked = if (index in picked) picked - index else picked + index }
    val clipboard = LocalClipboard.current
    var editMode by rememberSaveable(call.id) { mutableStateOf(false) }
    val settings = Settings.get(context)
    var tipSeen by remember { mutableStateOf(settings.editTipSeen) }
    val markTipSeen = { if (!tipSeen) { tipSeen = true; settings.editTipSeen = true } }
    val lines = shownLines(call, transcript)
    val canEdit = canEditTranscript(call, transcript)
    LaunchedEffect(editing) { if (editing != null) markTipSeen() }
    LaunchedEffect(canEdit) { if (!canEdit) editMode = false }
    BackHandler(enabled = editMode) { editMode = false }
    LaunchedEffect(lines == 0) { if (lines == 0) picked = emptySet() }
    val lineMenu = transcript?.takeIf { picked.isNotEmpty() && lines > 0 }?.let { t ->
        val chosen = picked
        fun text() = linesText(t.segments.filterIndexed { i, _ -> i in chosen }) { speakerName(context, it, call) }
        LineMenu(
            onEdit = if (canEdit && chosen.size == 1) ({ picked = emptySet(); editing = chosen.single() }) else null,
            onCopy = {
                picked = emptySet()
                scope.launch { clipboard.setClipEntry(ClipData.newPlainText(resources.getString(R.string.transcript_title), text()).toClipEntry()) }
            },
            onShare = { picked = emptySet(); shareText(context, text()) },
            onDelete = if (canEdit) ({ deleteLines(t, chosen) }) else null,
        )
    }
    BackHandler(enabled = lineMenu != null) { picked = emptySet() }
    val them = call.name ?: stringResource(R.string.speaker_them)
    editing?.let { i ->
        val t = transcript
        val s = t?.segments?.getOrNull(i)
        if (t != null && s != null) {
            key(i) {
                LineEditDialog(
                    s, t.labeled, them,
                    onSave = { text, speaker ->
                        val next = TranscriptEdits.replace(t, i, text, speaker, System.currentTimeMillis())
                        if (next !== t) saveLines(next)
                        editing = null
                    },
                    onAddBelow = { text, speaker ->
                        val next = TranscriptEdits.replace(t, i, text, speaker, System.currentTimeMillis())
                        if (next !== t) saveLines(next)
                        editing = null
                        adding = i
                    },
                    onDelete = {
                        editing = null
                        deleteLines(t, setOf(i))
                    },
                    onDismiss = { editing = null },
                )
            }
        }
    }
    adding?.let { i ->
        val t = transcript
        val above = t?.segments?.getOrNull(i)
        if (t != null && above != null) {
            key("add", i) {
                LineAddDialog(
                    TranscriptEdits.nextSpeaker(above.speaker), t.labeled, them,
                    onAdd = { text, speaker ->
                        val next = TranscriptEdits.insertAfter(t, i, text, speaker, System.currentTimeMillis(), call.durationMs)
                        if (next !== t) addLine(t, next)
                        adding = null
                    },
                    onDismiss = { adding = null },
                )
            }
        }
    }
    addingAt?.let { at ->
        val t = transcript
        if (t != null) {
            val slot = TranscriptEdits.slotAt(t.segments, at, call.durationMs)
            val split = CallSides.splitAt(call, slot.startMs)
            key("add-at", at) {
                LineAddDialog(
                    TranscriptEdits.speakerAt(t.segments, slot.index, split), t.labeled || split, them,
                    onAdd = { text, speaker ->
                        val next = TranscriptEdits.insertAt(t, at, text, speaker, System.currentTimeMillis(), call.durationMs)
                        if (next !== t) {
                            addLine(t, next)
                            reveal = slot.index
                        }
                        addingAt = null
                    },
                    onDismiss = { addingAt = null },
                )
            }
        }
    }
    var nano by remember { mutableStateOf<Summarizer.Availability?>(null) }
    LaunchedEffect(Unit) { nano = Summarizer.availability() }
    val player = rememberPlayer(call)
    PlayWhenAsked(call.id, player)
    var menu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var describing by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }
    var removingCopy by remember { mutableStateOf(false) }
    var confirmTranscribe by remember { mutableStateOf(false) }
    var pickLanguage by rememberSaveable(call.id) { mutableStateOf(false) }
    val languages = remember(call.id, call.packId, packInstalled) {
        SpeechPack.installed((listOf(Speech.pack(context, call), Speech.pack(context)) + packsForPhone(context)).distinct(), Speech.modelsRoot(context))
    }
    val folders by CallStore.folders.collectAsState()
    if (converting) ConvertDialog(listOf(call.id)) { converting = false }
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(CallText.MIME)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = CallText.encode(call, transcriptState, DriveBackup.category(call, folders), callTextWords(context))
        scope.launch {
            val saved = withContext(Dispatchers.IO) { writeDocument(context, uri, bytes) }
            say(resources.getString(if (saved) R.string.text_file_saved else R.string.text_file_failed), long = !saved)
        }
    }
    if (renaming) {
        NameDialog(stringResource(R.string.call_rename), stringResource(R.string.call_name), call.title, allowBlank = true, onSave = {
            val name = it.trim()
            CallStore.rename(call.id, if (name.isEmpty() || name == (call.name ?: call.number)) null else name)
            renaming = false
        }, onDismiss = { renaming = false })
    }
    if (describing) {
        NameDialog(
            stringResource(R.string.edit_description), stringResource(R.string.description), call.headline.orEmpty(),
            allowBlank = true, hint = stringResource(R.string.description_hint), multiLine = true, maxLength = 500,
            onSave = {
                CallStore.setHeadline(call.id, it)
                if (it.isBlank()) CallService.headlines(context, listOf(call.id))
                describing = false
            },
            onDismiss = { describing = false },
        )
    }
    if (moving) {
        FolderPickerDialog(folders, call.folderId, onPick = { CallStore.move(listOf(call.id), it); moving = false }, onDismiss = { moving = false })
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var rangeMode by remember { mutableStateOf<RangeMode?>(null) }
    var m4a by remember { mutableStateOf(false) }
    val editable = !call.audioDeleted && !call.inProgress
    val drivePrefs = DrivePrefs.get(context)
    drivePrefs.version.collectAsState().value
    val driveConnected = drivePrefs.connected
    val busyJobs = call.transcript == JobState.RUNNING || call.transcript == JobState.QUEUED || call.summaryState == JobState.RUNNING
    rangeMode?.let { mode ->
        RangeSheet(call, transcript, mode, player, onDismiss = { rangeMode = null }, onTrimmed = { transcriptState = CallStore.transcript(call.id) })
    }
    if (m4a) M4aDialog(call, onDismiss = { m4a = false })
    ShareRecording(call)

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glowColor = if (call.inProgress) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val glow = rememberGlowState(call.id)
    val listState = rememberLazyListState()
    val together = CallSides.together(call)?.takeIf { CallSides.hasUnnamedLines(transcript) }
    val linesFrom = 4 + (if (showEditTip(tipSeen, lines, call.inProgress, editMode)) 1 else 0) + (if (editMode && canEdit) 1 else 0) +
        (if (together != null) 1 else 0) + (if (call.transcript == JobState.FAILED) 1 else 0)
    val pickedItem = picked.singleOrNull()?.let { linesFrom + it }
    val docked by remember(picked.size, pickedItem) {
        derivedStateOf { picked.size > 1 || (pickedItem != null && listState.layoutInfo.visibleItemsInfo.none { it.index == pickedItem }) }
    }
    LaunchedEffect(call.id, transcript) {
        val target = CallJump.take(call.id) ?: return@LaunchedEffect
        val segments = transcript?.segments ?: return@LaunchedEffect
        val index = segments.indexOfFirst { it.startMs == target }.takeIf { it >= 0 } ?: return@LaunchedEffect
        listState.animateScrollToItem(linesFrom + index)
        player.seek(target)
    }
    LaunchedEffect(reveal) {
        val item = linesFrom + (reveal ?: return@LaunchedEffect)
        withFrameNanos { }
        val info = listState.layoutInfo
        val shown = info.visibleItemsInfo.firstOrNull { it.index == item }
        val top = info.viewportStartOffset + info.beforeContentPadding
        val bottom = info.viewportEndOffset - info.afterContentPadding
        if (shown == null || shown.offset < top || shown.offset + shown.size > bottom) listState.animateScrollToItem(item)
        reveal = null
    }
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val motion = MaterialTheme.motionScheme
    val barColor by animateColorAsState(if (scrolled) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent, motion.defaultEffectsSpec(), label = "bar")

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    AmbientGlow(glow, glowColor, dark, Modifier.matchParentSize())
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = { SnackbarHost(snackbar) { Snackbar(it, shape = MaterialTheme.shapes.large) } },
        topBar = {
            AnimatedContent(
                targetState = picked.size.takeIf { lineMenu != null },
                contentKey = { it != null },
                transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "lineSelectionBar",
            ) { count ->
                if (count != null) {
                    LineSelectionBar(count, onClear = { picked = emptySet() }, onAll = { picked = transcript?.segments?.indices?.toSet().orEmpty() })
                    return@AnimatedContent
                }
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor),
                    title = {},
                    navigationIcon = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    },
                    actions = {
                        Box {
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { menu = true }) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share)) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (!call.audioDeleted) DropdownMenuItem(text = { Text(stringResource(R.string.share_recording)) }, onClick = {
                                    menu = false
                                    shareRecording(context, call)
                                })
                                if (editable) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.share_clip)) }, onClick = { menu = false; rangeMode = RangeMode.CLIP })
                                    if (!call.audioFile.endsWith(".m4a") || call.channels == 2) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.share_m4a)) }, onClick = { menu = false; m4a = true })
                                    }
                                }
                                if (transcript != null || call.summary != null) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.share_text)) }, onClick = {
                                        menu = false
                                        val text = buildString {
                                            appendLine(call.title)
                                            appendLine(formatDateTime(context, call.startedAt))
                                            call.summary?.let { appendLine(); appendLine(CallText.plainSummary(it)) }
                                            transcript?.let { t ->
                                                appendLine()
                                                t.segments.forEach { s ->
                                                    val who = speakerName(context, s.speaker, call)
                                                    appendLine(if (who != null) "$who: ${s.text}" else s.text)
                                                }
                                            }
                                        }
                                        shareText(context, text)
                                    })
                                }
                                if (CallText.wanted(call, transcript)) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.share_text_file)) }, onClick = {
                                        menu = false
                                        saveText.launch(DriveBackup.textName(call))
                                    })
                                }
                            }
                        }
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { pinCalls(context, listOf(call.id), !call.pinned) }) {
                            Icon(
                                if (call.pinned) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = stringResource(if (call.pinned) R.string.unpin else R.string.pin),
                                tint = if (call.pinned) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
                            )
                        }
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.delete)) }
                        Box {
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { more = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options)) }
                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.call_rename)) },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = { more = false; renaming = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_to_folder)) },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                                    onClick = { more = false; moving = true },
                                )
                                if (editable) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.trim)) },
                                        leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                                        enabled = !busyJobs,
                                        onClick = { more = false; rangeMode = RangeMode.TRIM },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.convert_menu)) },
                                        leadingIcon = { Icon(Symbols.Convert, contentDescription = null) },
                                        onClick = { more = false; converting = true },
                                    )
                                }
                                if (driveConnected && call.copyInDrive) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.drive_remove_copy)) },
                                        leadingIcon = { Icon(Icons.Rounded.PhonelinkErase, contentDescription = null) },
                                        enabled = !busyJobs,
                                        onClick = { more = false; removingCopy = true },
                                    )
                                }
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + if (picked.size > 1) 112.dp else 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { Header(call, onEditDescription = if (call.inProgress) null else ({ describing = true })) }
            item {
                if (call.onlyInDrive) {
                    DrivePlayer(call, player)
                } else if (call.audioDeleted) {
                    Text(
                        stringResource(if (call.audioMissing) R.string.storage_audio_missing else R.string.audio_deleted),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large).padding(20.dp),
                    )
                } else {
                    PlayerCard(call, player)
                }
            }
            item { SummaryCard(call, transcript, job, nano, TranscriptEdits.summaryOutdated(transcript, call.summary, call.summaryAt), onSummarize) }
            item {
                TranscriptHeader(
                    transcript?.takeIf { languages.size > 1 && !transcribing(call) }?.let { transcriptLanguage(it) },
                    canEdit, editMode,
                    canTranscribeAgain = canTranscribeAgain(call, transcript, packInstalled, driveConnected),
                    transcribeEnabled = !busyJobs,
                    onTranscribeAgain = { if (transcript != null && transcribeAgainAsks(transcript)) confirmTranscribe = true else onTranscribe(null) },
                    canPickLanguage = canTranscribeAgain(call, transcript, languages.size > 1, driveConnected),
                    onPickLanguage = { pickLanguage = true },
                    onAdd = { addingAt = player.position },
                ) { markTipSeen(); editMode = !editMode }
            }
            if (showEditTip(tipSeen, lines, call.inProgress, editMode)) {
                item(key = "edit-tip") { EditTip(onDismiss = markTipSeen, modifier = Modifier.animateItem(fadeInSpec = motion.defaultEffectsSpec(), placementSpec = motion.defaultSpatialSpec(), fadeOutSpec = motion.fastEffectsSpec())) }
            }
            if (editMode && canEdit) {
                item(key = "edit-hint") { Hint(stringResource(R.string.transcript_edit_hint), Modifier.animateItem(fadeInSpec = motion.defaultEffectsSpec(), placementSpec = motion.defaultSpatialSpec(), fadeOutSpec = motion.fastEffectsSpec())) }
            }
            when {
                call.transcript == JobState.RUNNING || call.transcript == JobState.QUEUED ->
                    item { Working(job?.takeIf { call.summaryState != JobState.RUNNING }?.fraction, stringResource(R.string.transcribing)) }
                transcript != null && transcript.segments.isNotEmpty() -> {
                    if (call.transcript == JobState.FAILED) item(key = "failed") { Hint(call.transcriptError ?: stringResource(R.string.transcript_failed)) }
                    if (together != null) item(key = "together") { TogetherNote(together) }
                    val keys = segmentKeys(transcript.segments)
                    itemsIndexed(transcript.segments, key = { i, _ -> keys[i] }) { i, s ->
                        Bubble(
                            s, call, editMode,
                            selected = i in picked,
                            menu = lineMenu?.takeIf { picked.singleOrNull() == i },
                            onLongClick = { toggleLine(i) },
                            modifier = Modifier.animateItem(fadeInSpec = motion.defaultEffectsSpec(), placementSpec = motion.defaultSpatialSpec(), fadeOutSpec = motion.fastEffectsSpec()),
                        ) { if (picked.isNotEmpty()) toggleLine(i) else if (editMode) editing = i else player.seekTo(s.startMs) }
                    }
                }
                transcript != null -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (call.transcript == JobState.FAILED) Hint(call.transcriptError ?: stringResource(R.string.transcript_failed))
                        Hint(stringResource(R.string.transcript_empty))
                        if (transcript.silent) Hint(stringResource(R.string.transcript_silent))
                    }
                }
                else -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (call.transcript == JobState.FAILED) Hint(call.transcriptError ?: stringResource(R.string.transcript_failed))
                        if (!audioReachable(call, driveConnected)) {
                            Unit
                        } else if (packInstalled) {
                            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { onTranscribe(null) }, enabled = !call.inProgress) { Text(stringResource(R.string.transcribe)) }
                        } else {
                            Hint(stringResource(R.string.transcribe_needs_pack))
                        }
                    }
                }
            }
        }
    }

    LineActionsDocked(
        lineMenu?.takeIf { docked },
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 12.dp),
    )
    EdgeLight(glow, glowColor, dark, Modifier.matchParentSize())
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = {
                val days = Settings.get(context).binDays
                Text(if (days > 0) stringResource(R.string.delete_text, periodFor(days)) else stringResource(R.string.delete_text_never))
            },
            confirmButton = { DialogConfirm(stringResource(R.string.delete), onClick = { confirmDelete = false; player.release(); onDelete() }, danger = true) },
            dismissButton = { DialogCancel(onClick = { confirmDelete = false }) },
        )
    }
    if (removingCopy) {
        RemoveCopyDialog(onConfirm = {
            removingCopy = false
            scope.launch {
                val removed = DriveSync.removeFromPhone(context, listOf(call.id))
                say(removedNote(context, removed, 1 - removed), long = removed == 0)
            }
        }, onDismiss = { removingCopy = false })
    }
    if (confirmTranscribe) {
        AlertDialog(
            onDismissRequest = { confirmTranscribe = false },
            title = { Text(stringResource(R.string.transcribe_again_title)) },
            text = { Text(stringResource(R.string.transcribe_again_text)) },
            confirmButton = { DialogConfirm(stringResource(R.string.transcribe_again), onClick = { confirmTranscribe = false; onTranscribe(null) }) },
            dismissButton = { DialogCancel(onClick = { confirmTranscribe = false }) },
        )
    }
    if (pickLanguage) {
        val contacts = ContactLanguages.get(context)
        val number = call.number?.takeIf { it.isNotBlank() }
        TranscribeLanguageDialog(
            current = transcript?.let { SpeechPack.byId(it.packId) }?.takeIf { it in languages } ?: Speech.pack(context, call),
            languages = languages,
            edited = transcript?.let(::transcribeAgainAsks) == true,
            enabled = !busyJobs,
            contact = number?.let { call.name?.takeIf(String::isNotBlank) ?: it },
            remembered = contacts.of(number) != null,
            onPick = { pack, remember ->
                pickLanguage = false
                if (number != null) {
                    if (remember) contacts.set(number, call.name?.takeIf(String::isNotBlank), pack.id) else contacts.remove(number)
                }
                onTranscribe(pack)
            },
            onDismiss = { pickLanguage = false },
        )
    }
}

@Composable
private fun Header(call: CallRecord, onEditDescription: (() -> Unit)?) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ContentDirection(call.title) {
            Text(isolate(call.title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.fillMaxWidth())
        }
        Description(call.headline?.takeIf { it.isNotBlank() }, onEditDescription)
        if (call.name != null && call.number != null) {
            Text(isolate(call.number), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CallAppLabel(call, Modifier.padding(vertical = 2.dp))
        val imported = call.imported && call.importKey != null
        val direction = if (imported) stringResource(R.string.import_label) else when (call.direction) {
            Direction.INCOMING -> stringResource(R.string.direction_incoming)
            Direction.OUTGOING -> stringResource(R.string.direction_outgoing)
            Direction.UNKNOWN -> stringResource(R.string.direction_unknown)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!imported && directionIcon(call.direction) != null) {
                DirectionArrow(call.direction, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                "$direction · ${formatDateTime(context, call.startedAt)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val splitUntil = CallSides.splitUntilMs(call)
        val capture = when {
            call.inProgress -> stringResource(R.string.row_recording)
            call.sidesSeparated -> stringResource(R.string.capture_split)
            splitUntil > 0 -> stringResource(R.string.capture_split_until, formatDuration(splitUntil))
            call.channels > 0 && call.durationMs > 0 -> stringResource(R.string.capture_mixed)
            else -> null
        }
        if (capture != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(if (call.wifiAtMs >= 0) "$capture · ${stringResource(R.string.capture_wifi)}" else capture, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun Description(text: String?, onEdit: (() -> Unit)?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (text != null) {
        ContentDirection(text) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(text, style = if (text.length > 80) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                if (onEdit != null) {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onEdit, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_description), tint = muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    } else if (onEdit != null) {
        TextButton(
            onClick = onEdit,
            contentPadding = PaddingValues(horizontal = 0.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = muted),
            modifier = Modifier.heightIn(min = 32.dp),
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.add_description), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SummaryCard(call: CallRecord, transcript: Transcript?, job: Jobs.Progress?, nano: Summarizer.Availability?, outdated: Boolean, onSummarize: () -> Unit) {
    val context = LocalContext.current
    val localModel = LocalModel.inUse(context) != null
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.summary_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            val action = summaryAction(
                hasSummary = call.summary != null,
                hasTranscript = transcript != null && SpeechGate.summarizable(transcript),
                outdated = outdated,
                nanoUnavailable = SummaryEngine.local(context, nano),
                localModel = localModel,
            )
            var requested by remember(call.id, call.summaryState, call.summaryAt) { mutableStateOf(false) }
            LaunchedEffect(requested) { if (requested) { delay(8_000); requested = false } }
            val summarize = { if (!requested) { requested = true; onSummarize() } }
            when {
                call.summaryState == JobState.RUNNING || call.summaryState == JobState.QUEUED ->
                    Working(job?.takeIf { call.transcript != JobState.RUNNING }?.fraction, stringResource(R.string.summarizing))
                call.summary != null -> {
                    SummaryBody(call.summary)
                    if (action == SummaryAction.UPDATE) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.summary_outdated),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    if (action == SummaryAction.AGAIN || action == SummaryAction.UPDATE) {
                        SummarizeButton(action, requested, Modifier.padding(top = 4.dp), summarize)
                    }
                }
                nano == Summarizer.Availability.UNAVAILABLE && !localModel ->
                    Text(stringResource(R.string.summary_needs_model), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                else -> {
                    if (call.summaryState == JobState.FAILED) {
                        Text(call.summaryError ?: stringResource(R.string.summary_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    if (action == SummaryAction.FIRST || action == SummaryAction.FIRST_LOCAL) {
                        SummarizeButton(action, requested, Modifier, summarize)
                    } else if (transcript != null && call.summaryState != JobState.FAILED) {
                        Text(stringResource(if (transcript.segments.isEmpty()) R.string.summary_no_speech else R.string.summary_too_little), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    } else if (transcript == null) {
                        Text(stringResource(R.string.summary_needs_transcript), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummarizeButton(action: SummaryAction, busy: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(
        when (action) {
            SummaryAction.FIRST -> R.string.summarize
            SummaryAction.FIRST_LOCAL -> R.string.summarize_local
            SummaryAction.UPDATE -> R.string.summarize_update
            else -> R.string.summarize_again
        },
    )
    val icon = if (action == SummaryAction.AGAIN || action == SummaryAction.UPDATE) Icons.Rounded.Refresh else Icons.Rounded.AutoAwesome
    val content: @Composable RowScope.() -> Unit = {
        if (busy) {
            LoadingIndicator(Modifier.size(22.dp), color = LocalContentColor.current)
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(if (busy) stringResource(R.string.summarizing) else label)
    }
    if (action == SummaryAction.AGAIN) {
        val on = MaterialTheme.colorScheme.onPrimaryContainer
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = onClick,
            enabled = !busy,
            modifier = modifier.heightIn(min = 44.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = on.copy(alpha = 0.10f),
                contentColor = on,
                disabledContainerColor = on.copy(alpha = 0.10f),
                disabledContentColor = on,
            ),
            content = content,
        )
    } else {
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = onClick,
            enabled = !busy,
            modifier = modifier.heightIn(min = 44.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            colors = ButtonDefaults.buttonColors(
                disabledContainerColor = MaterialTheme.colorScheme.primary,
                disabledContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Working(fraction: Float?, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        LoadingIndicator(Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            if (fraction != null) stringResource(R.string.progress_percent, label, formatPercent(fraction)) else label,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(horizontal = 4.dp))
}

internal fun speakerName(context: android.content.Context, speaker: Speaker, call: CallRecord): String? = when (speaker) {
    Speaker.ME -> context.getString(R.string.speaker_me)
    Speaker.THEM -> call.name ?: context.getString(R.string.speaker_them)
    Speaker.UNKNOWN -> null
}

private fun shareText(context: android.content.Context, text: String) =
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

@Composable
private fun Bubble(segment: Segment, call: CallRecord, editMode: Boolean, selected: Boolean, menu: LineMenu?, onLongClick: () -> Unit, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val mine = segment.speaker == Speaker.ME
    val unknown = segment.speaker == Speaker.UNKNOWN
    val textRtl = remember(segment.text) { isRtlContent(sequenceOf(segment.text)) }
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        val who = speakerName(context, segment.speaker, call)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
            Text(
                if (who != null) "\u2068$who\u2069 · ${formatDuration(segment.startMs)}" else formatDuration(segment.startMs),
                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (editMode) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
            }
        }
        val shape = when {
            unknown -> RoundedCornerShape(20.dp)
            mine -> RoundedCornerShape(20.dp, 6.dp, 20.dp, 20.dp)
            else -> RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp)
        }
        val fill = when {
            mine -> MaterialTheme.colorScheme.secondaryContainer
            unknown -> CardDefaults.outlinedCardColors().containerColor
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
        val outline = CardDefaults.outlinedCardBorder()
        Box {
            LineActionsAbove(menu)
            Text(
                segment.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDirection = if (textRtl) TextDirection.Rtl else TextDirection.Ltr,
                    textAlign = TextAlign.Start,
                ),
                color = if (mine) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .then(if (unknown) Modifier.fillMaxWidth() else Modifier.widthIn(max = 320.dp))
                    .background(fill, shape)
                    .then(
                        when {
                            editMode || selected -> Modifier.border(if (selected) 3.dp else 1.5.dp, MaterialTheme.colorScheme.primary, shape)
                            unknown -> Modifier.border(outline, shape)
                            else -> Modifier
                        },
                    )
                    .semantics { this.selected = selected }
                    .combinedClickable(
                        onClick = onClick,
                        onClickLabel = if (editMode) stringResource(R.string.edit_line) else null,
                        onLongClick = onLongClick,
                        onLongClickLabel = stringResource(R.string.selection_more),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun TogetherNote(together: CallSides.Together) {
    val text = when (together) {
        CallSides.Together.MonoSetting -> stringResource(R.string.together_mono)
        CallSides.Together.OneSound -> stringResource(R.string.together_one_sound)
        CallSides.Together.AtStart -> stringResource(R.string.together_at_start)
        is CallSides.Together.From -> stringResource(R.string.together_from, formatDuration(together.ms))
        CallSides.Together.Unknown -> stringResource(R.string.together_unknown)
    }
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Icon(
            Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranscriptHeader(
    language: String?,
    canEdit: Boolean,
    editMode: Boolean,
    canTranscribeAgain: Boolean,
    transcribeEnabled: Boolean,
    onTranscribeAgain: () -> Unit,
    canPickLanguage: Boolean,
    onPickLanguage: () -> Unit,
    onAdd: () -> Unit,
    onToggle: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.transcript_title), style = MaterialTheme.typography.titleLarge)
            if (language != null) Text(language, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(
            visible = canPickLanguage && !editMode,
            enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec()),
        ) {
            val label = stringResource(R.string.transcribe_in_language)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
            ) {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = onPickLanguage,
                    enabled = transcribeEnabled,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = label)
                }
            }
        }
        AnimatedVisibility(
            visible = canTranscribeAgain && !editMode,
            enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec()),
        ) {
            val label = stringResource(R.string.transcribe_again)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
            ) {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = onTranscribeAgain,
                    enabled = transcribeEnabled,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = label)
                }
            }
        }
        AnimatedVisibility(
            visible = canEdit && editMode,
            enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec()),
        ) {
            val label = stringResource(R.string.line_add_title)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
            ) {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = onAdd,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = label)
                }
            }
        }
        if (canEdit) {
            AnimatedContent(
                targetState = editMode,
                transitionSpec = {
                    (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f)) togetherWith
                        fadeOut(motion.fastEffectsSpec()) using SizeTransform { _, _ -> motion.defaultSpatialSpec() }
                },
                contentAlignment = Alignment.CenterEnd,
                label = "edit",
            ) { editing ->
                if (editing) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onToggle, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.transcript_edit_done))
                    }
                } else {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = onToggle, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.transcript_edit))
                    }
                }
            }
        }
    }
}

@Composable
private fun EditTip(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
    ) {
        Icon(Icons.Rounded.TipsAndUpdates, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.transcript_edit_tip),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.transcript_edit_tip_dismiss), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SummaryBody(summary: String) {
    val rtl = remember(summary) { isRtlContent(sequenceOf(summary)) }
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    val style = MaterialTheme.typography.bodyLarge
    val lines = remember(summary) { summary.lines().map { it.trim() } }
    val notes = lines.filterNot { it.startsWith("☐") }.dropLastWhile { it.isEmpty() }
    val tasks = lines.filter { it.startsWith("☐") }.map { it.removePrefix("☐").trim() }.filter { it.isNotEmpty() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ContentDirection(rtl) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                notes.forEach { line ->
                    when {
                        line.isEmpty() -> Spacer(Modifier.height(4.dp))
                        line.startsWith("•") -> BulletRow(line.removePrefix("•").trim(), style, color)
                        else -> Text(line, style = style, color = color)
                    }
                }
            }
        }
        if (tasks.isNotEmpty()) {
            ContentDirection(rtl) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.summary_todo),
                        style = MaterialTheme.typography.labelLarge,
                        color = color.copy(alpha = 0.75f),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    tasks.forEach { BulletRow(it, style, color) }
                }
            }
        }
    }
}

@Composable
private fun BulletRow(text: String, style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.Top) {
        Text("•", style = style, color = color, modifier = Modifier.width(20.dp))
        Text(text, style = style, color = color, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun writeDocument(context: Context, uri: Uri, bytes: ByteArray): Boolean {
    val resolver = context.contentResolver
    val out = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull() ?: runCatching { resolver.openOutputStream(uri, "w") }.getOrNull() ?: return false
    return runCatching { out.use { it.write(bytes) } }.isSuccess
}
