@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)

package app.shizutalk.ui

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class ChipDragState internal constructor(
    private val scope: CoroutineScope,
    private val hasMenu: (String) -> Boolean,
    private val onMove: (String, String) -> Unit,
    private val onDrop: () -> Unit,
) {
    var draggingKey by mutableStateOf<String?>(null)
        private set
    var moving by mutableStateOf(false)
        private set
    var menuKey by mutableStateOf<String?>(null)
        private set
    var droppedKey by mutableStateOf<String?>(null)
        private set
    internal val droppedOffset = Animatable(Offset.Zero, Offset.VectorConverter)

    internal var haptics: HapticFeedback? = null
    internal var settleSpec: AnimationSpec<Offset> = spring()

    private val places = mutableStateMapOf<String, Rect>()
    private var delta by mutableStateOf(Offset.Zero)
    private var start by mutableStateOf(Offset.Zero)
    private var slop = 0f
    private var passed: String? = null

    internal val offset: Offset
        get() = if (!moving) Offset.Zero else draggingKey?.let { places[it] }?.let { start + delta - it.topLeft } ?: Offset.Zero

    internal fun place(key: String, bounds: Rect) {
        if (places[key] == bounds) return
        places[key] = bounds
    }

    internal fun forget(key: String) {
        places.remove(key)
    }

    fun openMenu(key: String) {
        menuKey = key
    }

    fun closeMenu() {
        menuKey = null
    }

    internal fun onDragStart(key: String, touchSlop: Float) {
        val place = places[key] ?: return
        draggingKey = key
        start = place.topLeft
        delta = Offset.Zero
        moving = false
        slop = touchSlop
        passed = null
        haptics?.performHapticFeedback(HapticFeedbackType.LongPress)
        menuKey = if (hasMenu(key)) key else null
    }

    internal fun onDrag(amount: Offset) {
        val key = draggingKey ?: return
        delta += amount
        if (!moving) {
            if (delta.getDistance() <= slop) return
            moving = true
            menuKey = null
        }
        val size = places[key]?.size ?: return
        val step = ChipSwap.next(places, key, Rect(start + delta, size).center, passed)
        passed = step.passed
        step.target?.let {
            onMove(key, it)
            haptics?.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    internal fun onDragEnd() {
        val key = draggingKey ?: return
        val dropped = moving
        if (dropped) {
            val from = offset
            droppedKey = key
            scope.launch {
                droppedOffset.snapTo(from)
                droppedOffset.animateTo(Offset.Zero, settleSpec)
                if (droppedKey == key) droppedKey = null
            }
        }
        draggingKey = null
        moving = false
        delta = Offset.Zero
        passed = null
        if (dropped) onDrop()
    }
}

object ChipSwap {
    data class Step(val target: String?, val passed: String?)

    fun next(places: Map<String, Rect>, dragged: String, center: Offset, passed: String?): Step {
        val under = places.entries.firstOrNull { it.key != dragged && it.value.contains(center) }?.key
        return if (under == null || under == passed) Step(null, under) else Step(under, under)
    }
}

@Composable
fun rememberChipDragState(
    hasMenu: (String) -> Boolean,
    onMove: (String, String) -> Unit,
    onDrop: () -> Unit,
): ChipDragState {
    val scope = rememberCoroutineScope()
    val menu by rememberUpdatedState(hasMenu)
    val move by rememberUpdatedState(onMove)
    val done by rememberUpdatedState(onDrop)
    val state = remember { ChipDragState(scope, { menu(it) }, { a, b -> move(a, b) }, { done() }) }
    val haptics = LocalHapticFeedback.current
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Offset>()
    SideEffect {
        state.haptics = haptics
        state.settleSpec = spec
    }
    return state
}

fun Modifier.dragToReorder(state: ChipDragState, key: String): Modifier = pointerInput(state, key) {
    detectDragGesturesAfterLongPress(
        onDragStart = { state.onDragStart(key, viewConfiguration.touchSlop) },
        onDrag = { change, amount ->
            change.consume()
            state.onDrag(amount)
        },
        onDragEnd = { state.onDragEnd() },
        onDragCancel = { state.onDragEnd() },
    )
}

@Composable
fun LookaheadScope.ReorderableChip(state: ChipDragState, key: String, content: @Composable (lifted: Boolean) -> Unit) {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
    val lifted = key == state.draggingKey
    DisposableEffect(state, key) { onDispose { state.forget(key) } }
    val placement = when {
        lifted -> Modifier.zIndex(1f).graphicsLayer { state.offset.let { translationX = it.x; translationY = it.y } }
        key == state.droppedKey -> Modifier.zIndex(1f).graphicsLayer { state.droppedOffset.value.let { translationX = it.x; translationY = it.y } }
        else -> Modifier.animateBounds(this, boundsTransform = { _, _ -> spec })
    }
    Box(Modifier.onPlaced { state.place(key, Rect(it.positionInParent(), it.size.toSize())) }.then(placement)) { content(lifted) }
}
