@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui


import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Placement
import app.shizutalk.data.Recordings
import app.shizutalk.data.Settings
import app.shizutalk.drive.DriveFetch
import androidx.compose.runtime.collectAsState
import app.shizutalk.player.Earpiece
import app.shizutalk.player.Playback
import app.shizutalk.player.SideLevels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class PlayerState(private val context: Context, var call: CallRecord) {
    private val settings = Settings.get(context)
    val hasProximity = context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
    var playing by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var ready by mutableStateOf(false)
    var boostDb by mutableIntStateOf(settings.playbackBoostDb)
    var speed by mutableFloatStateOf(settings.playbackSpeed)
    var skipSilence by mutableStateOf(settings.skipSilence)
    var bothEars by mutableStateOf(settings.bothEars)
    var evenSides by mutableStateOf(settings.evenSides)
    var earpiece by mutableStateOf(settings.earpieceMode)
    var seekTarget by mutableStateOf<Long?>(null)
    var seekAt = 0L
    var seeks = 0
        private set

    fun play() = Playback.play(context, call)
    fun pause() = Playback.pause()

    fun seekTo(ms: Long) {
        hold(ms)
        Playback.play(context, call, ms)
    }

    fun seek(ms: Long) {
        seeks++
        hold(ms)
        Playback.seek(context, call, ms)
    }

    private fun hold(ms: Long) {
        seekTarget = ms
        seekAt = System.currentTimeMillis()
        position = ms
    }
    fun release() = Playback.stop(context, call.id)

    fun setBoost(db: Int) {
        boostDb = db
        Playback.setBoost(context, db)
    }

    fun useSpeed(v: Float) {
        speed = v
        Playback.setSpeed(context, v)
    }

    fun useSkipSilence(v: Boolean) {
        skipSilence = v
        Playback.setSkipSilence(context, v)
    }

    fun useBothEars(v: Boolean) {
        bothEars = v
        settings.bothEars = v
        Playback.applySides(context, call)
    }

    fun useEvenSides(v: Boolean) {
        evenSides = v
        settings.evenSides = v
        Playback.applySides(context, call)
    }

    fun useEarpiece(v: Boolean) {
        earpiece = v
        settings.earpieceMode = v
    }
}

@Composable
fun rememberPlayer(call: CallRecord): PlayerState {
    val context = LocalContext.current.applicationContext
    val state = remember(call.id) { PlayerState(context, call) }
    val fetched by DriveFetch.fetched.collectAsState()
    val canPlay by produceState(
        initialValue = call.audioUri == null && !call.inProgress &&
            (Recordings.exists(context, call) || (call.onlyInDrive && DriveFetch.cached(call) != null)),
        call.id, call.audioFile, call.audioUri, call.audioDeleted, call.inProgress, fetched,
    ) {
        value = !call.inProgress && withContext(Dispatchers.IO) {
            if (call.onlyInDrive) return@withContext DriveFetch.cached(call) != null
            val present = Recordings.size(context, call) > 0
            Placement.check(call, present)?.let { fixed -> CallStore.update(call.id) { if (it.audioUri == call.audioUri) fixed else it } }
            present && !call.audioDeleted
        }
    }
    SideEffect {
        state.call = call
        state.ready = canPlay
    }
    DisposableEffect(call.id, canPlay, call.durationMs) {
        if (canPlay && !(Playback.isPlaying() && Playback.loadedId() != call.id)) Playback.load(context, call)
        onDispose { Playback.leave(context, call.id) }
    }
    LaunchedEffect(call.id, call.sideBalanceDb, call.channels) { Playback.applySides(context, call) }
    LaunchedEffect(call.id, canPlay, state.evenSides, call.sideBalanceDb == null) {
        if (canPlay && state.evenSides && call.channels == 2 && call.sideBalanceDb == null) {
            val balance = withContext(Dispatchers.IO) {
                Recordings.local(context, call)?.let { local -> try { SideLevels.measure(local.file) } finally { local.release() } }
            }
            CallStore.update(call.id) { it.copy(sideBalanceDb = balance ?: 0f) }
        }
    }
    LaunchedEffect(call.id) {
        while (true) {
            val p = Playback.current
            val mine = p != null && p.currentMediaItem?.mediaId == call.id
            val playing = mine && p!!.playWhenReady && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING)
            state.playing = playing
            val actual = if (mine) p!!.currentPosition.coerceAtLeast(0L) else 0L
            val target = state.seekTarget
            state.position = when {
                target == null -> actual
                mine && SeekHold.settled(target, actual, System.currentTimeMillis() - state.seekAt) -> {
                    state.seekTarget = null
                    actual
                }
                else -> target
            }
            val d = if (mine) p!!.duration else 0L
            state.duration = if (d > 0) d else state.call.durationMs
            if (playing) withFrameMillis { } else delay(200)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(state.playing, state.earpiece) {
        if (!state.playing || !state.earpiece || !state.hasProximity) return@DisposableEffect onDispose { }
        val ear = Earpiece(context)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> ear.start()
                Lifecycle.Event.ON_STOP -> if (!ear.near) ear.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            ear.stop()
        }
    }
    return state
}

private fun speedText(speed: Float): String = formatDecimal(speed)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerCard(call: CallRecord, player: PlayerState, onUnavailable: (() -> Unit)? = null, footer: (@Composable () -> Unit)? = null) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val playLabel = stringResource(if (player.playing) R.string.pause else R.string.play)
            val scheme = MaterialTheme.colorScheme
            FilledIconToggleButton(
                checked = player.playing,
                onCheckedChange = {
                    when {
                        !player.ready -> onUnavailable?.invoke()
                        player.playing -> player.pause()
                        else -> player.play()
                    }
                },
                shapes = IconButtonDefaults.toggleableShapes(),
                enabled = player.ready || onUnavailable != null,
                modifier = Modifier.size(56.dp).semantics { contentDescription = playLabel },
                colors = IconButtonDefaults.filledIconToggleButtonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    checkedContainerColor = scheme.primary,
                    checkedContentColor = scheme.onPrimary,
                ),
            ) {
                Crossfade(player.playing, animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(), label = "play") { playing ->
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Column(Modifier.weight(1f).padding(start = 12.dp)) {
                var dragging by remember { mutableStateOf(false) }
                var dragValue by remember { mutableFloatStateOf(0f) }
                val total = player.duration.coerceAtLeast(1L)
                val fraction = if (dragging) dragValue else (player.position.toFloat() / total).coerceIn(0f, 1f)
                val interaction = remember { MutableInteractionSource() }
                val slider = remember { SliderState(fraction) }
                SideEffect { if (!dragging) slider.value = fraction }
                Slider(
                    state = slider,
                    onValueChange = {
                        dragging = true
                        dragValue = it
                        slider.value = it
                    },
                    onValueChangeFinished = {
                        player.seek((dragValue * total).toLong())
                        dragging = false
                    },
                    enabled = player.ready,
                    interactionSource = interaction,
                    thumb = {
                        SliderDefaults.Thumb(
                            interactionSource = interaction,
                            enabled = player.ready,
                            thumbSize = DpSize(4.dp, 32.dp),
                        )
                    },
                    track = { WavyTrack(fraction, wavy = player.playing && !dragging, enabled = player.ready) },
                )
                Row {
                    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(formatDuration(if (dragging) (dragValue * total).toLong() else player.position), style = MaterialTheme.typography.labelMedium, color = labelColor)
                    if (player.speed != 1f) {
                        Text(
                            "  " + stringResource(R.string.player_speed_value, speedText(player.speed)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(formatDuration(if (player.duration > 0) player.duration else call.durationMs), style = MaterialTheme.typography.labelMedium, color = labelColor)
                }
            } }
        }
        Row(Modifier.padding(start = 20.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = stringResource(R.string.player_volume), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Slider(
                value = player.boostDb.toFloat(),
                onValueChange = { v -> player.setBoost(v.roundToInt()) },
                valueRange = 0f..12f,
                steps = 11,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Text(
                if (player.boostDb == 0) stringResource(R.string.volume_normal) else stringResource(R.string.volume_boost, player.boostDb),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 52.dp),
            )
            PlaybackMenu(call, player)
        }
        footer?.invoke()
    }
}

internal val PlayButtonBottom = 72.dp

@Composable
fun PlayerInBar(player: PlayerState, visible: Boolean) {
    val motion = MaterialTheme.motionScheme
    val started by remember(player) { derivedStateOf { player.ready && (player.playing || player.position > 0) } }
    AnimatedVisibility(visible && started, enter = fadeIn(motion.defaultEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
        val time by remember(player) { derivedStateOf { formatDuration(player.position) } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { if (player.playing) player.pause() else player.play() }) {
                Icon(
                    if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (player.playing) R.string.pause else R.string.play),
                )
            }
            val style = MaterialTheme.typography.titleMedium
            Text(time, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize))
        }
    }
}

private val ThumbGap = 8.dp

@Composable
private fun WavyTrack(fraction: Float, wavy: Boolean, enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val active = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f)
    val inactive = if (enabled) scheme.secondaryContainer else scheme.onSurface.copy(alpha = 0.12f)
    val gap = with(LocalDensity.current) { ThumbGap.toPx() }
    var width by remember { mutableIntStateOf(0) }
    LinearWavyProgressIndicator(
        progress = { if (width > 0) fraction - gap / width else fraction },
        modifier = Modifier.fillMaxWidth().onSizeChanged { width = it.width },
        color = active,
        trackColor = inactive,
        gapSize = ThumbGap * 2,
        amplitude = { if (wavy) 1f else 0f },
    )
}

object SeekHold {
    private const val CLOSE_MS = 400L
    private const val GIVE_UP_MS = 1500L

    fun settled(target: Long, actual: Long, elapsedMs: Long): Boolean =
        kotlin.math.abs(actual - target) <= CLOSE_MS || elapsedMs >= GIVE_UP_MS
}

@Composable
private fun PlaybackMenu(call: CallRecord, player: PlayerState) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { open = true }) {
            Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.player_playback), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.player_playback),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            )
            Text(
                stringResource(R.string.player_speed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            SingleChoiceSegmentedButtonRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                Playback.SPEEDS.forEachIndexed { i, s ->
                    SegmentedButton(
                        selected = player.speed == s,
                        onClick = { player.useSpeed(s) },
                        shape = SegmentedButtonDefaults.itemShape(i, Playback.SPEEDS.size),
                        icon = { },
                        label = { Text(stringResource(R.string.player_speed_value, speedText(s)), maxLines = 1) },
                    )
                }
            }
            ToggleItem(R.string.player_skip_silence, player.skipSilence) { player.useSkipSilence(it) }
            if (call.channels == 2) {
                ToggleItem(R.string.player_split_sides, !player.bothEars, R.string.player_split_sides_hint) { player.useBothEars(!it) }
                ToggleItem(R.string.player_even_sides, player.evenSides) { player.useEvenSides(it) }
            }
            if (player.hasProximity) ToggleItem(R.string.player_earpiece, player.earpiece) { player.useEarpiece(it) }
        }
    }
}

@Composable
private fun ToggleItem(label: Int, checked: Boolean, hint: Int? = null, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = {
            Column(Modifier.widthIn(max = 240.dp)) {
                Text(stringResource(label))
                if (hint != null) {
                    Text(
                        stringResource(hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailingIcon = { AppSwitch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp)) },
        onClick = { onChange(!checked) },
    )
}
