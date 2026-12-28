@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings
import app.shizutalk.data.SwipeAction
import app.shizutalk.data.Swipes
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.drive.DriveSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Stable
class CallSwipes internal constructor(
    private val context: Context,
    val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
    right: SwipeAction,
    left: SwipeAction,
    backupOn: Boolean,
) {
    var right by mutableStateOf(right)
    var left by mutableStateOf(left)
    var backupOn by mutableStateOf(backupOn)
    var sharing by mutableStateOf<CallRecord?>(null)
        private set

    fun run(action: SwipeAction, call: CallRecord) {
        when (action) {
            SwipeAction.DELETE -> delete(call.id)
            SwipeAction.PIN -> pinCalls(context, listOf(call.id), !call.pinned)
            SwipeAction.BACKUP -> backUp(call.id)
            SwipeAction.SHARE -> {
                sharing = call
                shareRecording(context, call)
            }
            SwipeAction.OFF -> Unit
        }
    }

    private fun backUp(id: String) {
        val (text, long) = backupNote(context, DriveSync.backUpCalls(context, listOf(id))) ?: return
        say(text, long)
    }

    fun say(text: String, long: Boolean = false) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    private fun delete(id: String) {
        CallStore.trash(listOf(id))
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                context.getString(R.string.swipe_deleted),
                actionLabel = context.getString(R.string.undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) CallStore.restore(listOf(id))
        }
    }
}

@Composable
fun rememberCallSwipes(): CallSwipes {
    val context = LocalContext.current
    val settings = Settings.get(context)
    val version by settings.version.collectAsState()
    val right = remember(version) { settings.swipeRight }
    val left = remember(version) { settings.swipeLeft }
    val drive = DrivePrefs.get(context)
    val driveVersion by drive.version.collectAsState()
    val backupOn = remember(driveVersion) { drive.active }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val swipes = remember { CallSwipes(context, snackbar, scope, right, left, backupOn) }
    SideEffect {
        swipes.right = right
        swipes.left = left
        swipes.backupOn = backupOn
    }
    return swipes
}

@Composable
fun CallSwipesHost(swipes: CallSwipes, modifier: Modifier = Modifier) {
    swipes.sharing?.let { ShareRecording(it) }
    SnackbarHost(swipes.snackbar, modifier) { Snackbar(it, shape = MaterialTheme.shapes.large) }
}

private enum class SwipeAnchor { Settled, Right, Left }

private class SwipeInteractions(private val source: MutableInteractionSource = MutableInteractionSource()) : MutableInteractionSource by source {
    var cancelled = false
        private set

    override suspend fun emit(interaction: Interaction) {
        note(interaction)
        source.emit(interaction)
    }

    override fun tryEmit(interaction: Interaction): Boolean {
        note(interaction)
        return source.tryEmit(interaction)
    }

    private fun note(interaction: Interaction) {
        if (interaction is DragInteraction) cancelled = interaction is DragInteraction.Cancel
    }
}

private class SwipeFling(
    private val state: AnchoredDraggableState<SwipeAnchor>,
    private val back: AnimationSpec<Float>,
    private val fly: AnimationSpec<Float>,
    private val target: (offset: Float, velocity: Float) -> SwipeAnchor,
) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float, onRemainingDistanceUpdated: (Float) -> Unit): Float {
        val start = state.requireOffset()
        val anchor = target(start, initialVelocity)
        val end = state.anchors.positionOf(anchor)
        if (!end.isNaN() && end != start) {
            animate(start, end, initialVelocity, if (anchor == SwipeAnchor.Settled) back else fly) { value, _ ->
                scrollBy(value - state.requireOffset())
                onRemainingDistanceUpdated(end - value)
            }
        }
        onRemainingDistanceUpdated(0f)
        return 0f
    }
}

@Composable
fun SwipeableCall(
    swipes: CallSwipes,
    call: CallRecord,
    shape: Shape,
    enabled: Boolean,
    content: @Composable (Modifier) -> Unit,
) {
    val view = LocalView.current
    val motion = MaterialTheme.motionScheme
    val current by rememberUpdatedState(call)
    val right = swipes.right.takeIf { enabled && Swipes.usable(it, call.inProgress, !call.audioDeleted, swipes.backupOn) } ?: SwipeAction.OFF
    val left = swipes.left.takeIf { enabled && Swipes.usable(it, call.inProgress, !call.audioDeleted, swipes.backupOn) } ?: SwipeAction.OFF
    val rightNow by rememberUpdatedState(right)
    val leftNow by rememberUpdatedState(left)
    val active = right != SwipeAction.OFF || left != SwipeAction.OFF
    var width by remember { mutableIntStateOf(0) }
    val state = remember(call.id) { AnchoredDraggableState(SwipeAnchor.Settled) }
    val anchors = remember(width, right != SwipeAction.OFF, left != SwipeAction.OFF) {
        DraggableAnchors {
            SwipeAnchor.Settled at 0f
            if (width > 0 && right != SwipeAction.OFF) SwipeAnchor.Right at width.toFloat()
            if (width > 0 && left != SwipeAction.OFF) SwipeAnchor.Left at -width.toFloat()
        }
    }
    SideEffect { state.updateAnchors(anchors) }
    val offset = { state.offset.takeUnless { it.isNaN() } ?: 0f }
    val interactions = remember(call.id) { SwipeInteractions() }
    val dragged by interactions.collectIsDraggedAsState()
    LaunchedEffect(state, view) {
        var felt = 0
        snapshotFlow { Swipes.step(offset(), width.toFloat()) to dragged }.collect { (step, held) ->
            val before = felt
            felt = step
            if (!held) return@collect
            when {
                step == Swipes.STEPS && before < step -> view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
                before == Swipes.STEPS && step < before -> view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
                step > before -> view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
            }
        }
    }
    val back = motion.fastSpatialSpec<Float>()
    val fly = motion.fastEffectsSpec<Float>()
    val flick = with(LocalDensity.current) { Swipes.FLICK_DP_PER_S.dp.toPx() }
    val fling = remember(state, interactions, back, fly, flick) {
        SwipeFling(state, back, fly) { from, velocity ->
            val action = Swipes.released(from, width.toFloat(), velocity, flick, rightNow, leftNow, interactions.cancelled)
            when {
                action == null -> SwipeAnchor.Settled
                Swipes.flies(action) -> if (from > 0f) SwipeAnchor.Right else SwipeAnchor.Left
                else -> {
                    swipes.run(action, current)
                    SwipeAnchor.Settled
                }
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.settledValue }.collect { anchor ->
            val action = when (anchor) {
                SwipeAnchor.Right -> rightNow
                SwipeAnchor.Left -> leftNow
                SwipeAnchor.Settled -> return@collect
            }
            if (Swipes.flies(action)) swipes.run(action, current) else state.animateTo(SwipeAnchor.Settled, back)
        }
    }
    val behind by remember(right, left) { derivedStateOf { Swipes.side(offset(), right, left) } }
    val toRight by remember { derivedStateOf { offset() > 0f } }
    val armed by remember { derivedStateOf { Swipes.armed(offset(), width.toFloat()) } }
    val labels = listOf(right, left).distinct().filter { it != SwipeAction.OFF }.map { it to swipeLabel(it, call.pinned) }
    val a11y = Modifier.semantics {
        if (labels.isNotEmpty()) customActions = labels.map { (action, label) -> CustomAccessibilityAction(label) { swipes.run(action, current); true } }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width }
            .clipToBounds()
            .anchoredDraggable(
                state = state,
                reverseDirection = false,
                orientation = Orientation.Horizontal,
                enabled = active,
                interactionSource = interactions,
                flingBehavior = fling,
            ),
    ) {
        behind?.let { SwipeBehind(it, call.pinned, toRight, armed, shape, Modifier.matchParentSize()) }
        Box(Modifier.absoluteOffset { IntOffset(offset().roundToInt(), 0) }) { content(a11y) }
    }
}

@Composable
private fun swipeLabel(action: SwipeAction, pinned: Boolean): String = when (action) {
    SwipeAction.DELETE -> stringResource(R.string.delete)
    SwipeAction.PIN -> stringResource(if (pinned) R.string.unpin else R.string.pin)
    SwipeAction.BACKUP -> stringResource(R.string.selection_backup)
    SwipeAction.SHARE -> stringResource(R.string.share)
    SwipeAction.OFF -> ""
}

private fun swipeIcon(action: SwipeAction, pinned: Boolean): ImageVector = when (action) {
    SwipeAction.DELETE, SwipeAction.OFF -> Symbols.Delete
    SwipeAction.PIN -> if (pinned) Symbols.Star else Symbols.StarFilled
    SwipeAction.BACKUP -> Icons.Rounded.CloudUpload
    SwipeAction.SHARE -> Icons.Rounded.Share
}

@Composable
private fun SwipeBehind(action: SwipeAction, pinned: Boolean, toRight: Boolean, armed: Boolean, shape: Shape, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val tones: List<Color> = when (action) {
        SwipeAction.DELETE, SwipeAction.OFF -> listOf(colors.errorContainer, colors.onErrorContainer, colors.error, colors.onError)
        SwipeAction.PIN -> listOf(colors.primaryContainer, colors.onPrimaryContainer, colors.primary, colors.onPrimary)
        SwipeAction.BACKUP -> listOf(colors.primaryContainer, colors.onPrimaryContainer, colors.primary, colors.onPrimary)
        SwipeAction.SHARE -> listOf(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary, colors.onSecondary)
    }
    val fill by animateColorAsState(if (armed) tones[2] else tones[0], motion.fastEffectsSpec(), label = "swipeFill")
    val ink by animateColorAsState(if (armed) tones[3] else tones[1], motion.fastEffectsSpec(), label = "swipeInk")
    val grow by animateFloatAsState(if (armed) 1.2f else 1f, motion.fastSpatialSpec(), label = "swipeIcon")
    val icon = @Composable {
        Icon(
            swipeIcon(action, pinned),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(24.dp).graphicsLayer {
                scaleX = grow
                scaleY = grow
            },
        )
    }
    val label = @Composable {
        Text(swipeLabel(action, pinned), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
    }
    Row(
        modifier.clip(shape).background(fill).padding(horizontal = 24.dp),
        horizontalArrangement = if (toRight) Arrangement.Absolute.Left else Arrangement.Absolute.Right,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (toRight) {
            icon()
            Spacer(Modifier.width(10.dp))
            label()
        } else {
            label()
            Spacer(Modifier.width(10.dp))
            icon()
        }
    }
}
