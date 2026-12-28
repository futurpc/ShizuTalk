package app.shizutalk.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import app.shizutalk.data.CallRecord
import kotlinx.coroutines.flow.collectLatest

object DragSelect {
    fun order(calls: List<CallRecord>, filter: String?): List<String> {
        val (pinned, others) = CallsView.pinnedFirst(calls, filter)
        return (pinned + others).filterNot { it.inProgress }.map { it.id }
    }

    fun span(order: List<String>, from: String, to: String): List<String> {
        val a = order.indexOf(from)
        val b = order.indexOf(to)
        if (a < 0 || b < 0) return emptyList()
        return order.subList(minOf(a, b), maxOf(a, b) + 1)
    }

    fun select(base: List<String>, order: List<String>, from: String, to: String, adding: Boolean): List<String> {
        val span = span(order, from, to)
        if (!adding) return base - span.toSet()
        val had = base.toSet()
        return base + span.filterNot { it in had }
    }

    fun edgeSpeed(y: Float, start: Float, top: Float, bottom: Float, zone: Float): Float = when {
        zone <= 0f -> 0f
        y < top + zone && y < start -> -((top + zone - y) / zone).coerceAtMost(1f)
        y > bottom - zone && y > start -> ((y - (bottom - zone)) / zone).coerceAtMost(1f)
        else -> 0f
    }
}

@Stable
class DragSelectState internal constructor(private val list: LazyListState) {
    internal var order: List<String> = emptyList()
        set(value) {
            field = value
            selectable = value.toSet()
        }
    private var selectable: Set<String> = emptySet()
    internal var idOf: (Any) -> String? = { null }
    internal var selection: () -> List<String> = { emptyList() }
    internal var onChange: (List<String>) -> Unit = {}
    internal var haptics: HapticFeedback? = null
    internal var zone = 0f

    private var from: String? = null
    private var to: String? = null
    private var base: List<String> = emptyList()
    private var adding = true
    private var pointer = Offset.Zero
    private var startY = 0f

    var longPressed = false
        private set

    internal var speed by mutableFloatStateOf(0f)
        private set

    private fun idAt(y: Float, clamp: Boolean): String? {
        val info = list.layoutInfo
        val top = info.viewportStartOffset + info.beforeContentPadding
        val bottom = info.viewportEndOffset - info.afterContentPadding
        if (bottom <= top) return null
        val at = (y.toInt() + info.viewportStartOffset).let { if (clamp) it.coerceIn(top, bottom - 1) else it }
        val item = info.visibleItemsInfo.firstOrNull { at >= it.offset && at < it.offset + it.size } ?: return null
        return idOf(item.key)?.takeIf { it in selectable }
    }

    private fun edge(y: Float): Float {
        val info = list.layoutInfo
        val top = (info.viewportStartOffset + info.beforeContentPadding).toFloat()
        val bottom = (info.viewportEndOffset - info.afterContentPadding).toFloat()
        return DragSelect.edgeSpeed(y + info.viewportStartOffset, startY + info.viewportStartOffset, top, bottom, zone)
    }

    internal fun onStart(position: Offset) {
        val id = idAt(position.y, clamp = false) ?: return
        val now = selection()
        adding = id !in now
        from = id
        to = id
        base = now
        pointer = position
        startY = position.y
        longPressed = true
        haptics?.performHapticFeedback(HapticFeedbackType.LongPress)
        onChange(DragSelect.select(now, order, id, id, adding))
    }

    internal fun onDrag(position: Offset) {
        if (from == null) return
        pointer = position
        speed = edge(position.y)
        reach(position.y)
    }

    private fun reach(y: Float) {
        val start = from ?: return
        val id = idAt(y, clamp = true) ?: return
        if (id == to) return
        to = id
        val next = DragSelect.select(base, order, start, id, adding)
        if (next == selection()) return
        onChange(next)
        haptics?.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    internal suspend fun autoscroll(maxStep: Float) {
        if (from == null || speed == 0f) return
        list.scrollBy(speed * maxStep)
        reach(pointer.y)
    }

    internal fun onEnd() {
        from = null
        to = null
        base = emptyList()
        longPressed = false
        speed = 0f
    }
}

@Composable
fun rememberDragSelect(
    list: LazyListState,
    order: List<String>,
    idOf: (Any) -> String?,
    selection: () -> List<String>,
    onChange: (List<String>) -> Unit,
): DragSelectState {
    val state = remember(list) { DragSelectState(list) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val zone = with(density) { 64.dp.toPx() }
    val maxStep = with(density) { 20.dp.toPx() }
    SideEffect {
        if (state.order !== order) state.order = order
        state.idOf = idOf
        state.selection = selection
        state.onChange = onChange
        state.haptics = haptics
        state.zone = zone
    }
    LaunchedEffect(state, maxStep) {
        snapshotFlow { state.speed != 0f }.collectLatest { scrolling ->
            while (scrolling) {
                withFrameNanos { }
                state.autoscroll(maxStep)
            }
        }
    }
    return state
}

fun Modifier.dragToSelect(state: DragSelectState): Modifier = pointerInput(state) {
    detectDragGesturesAfterLongPress(
        onDragStart = { state.onStart(it) },
        onDrag = { change, _ -> state.onDrag(change.position) },
        onDragEnd = { state.onEnd() },
        onDragCancel = { state.onEnd() },
    )
}
