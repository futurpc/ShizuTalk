package app.shizutalk.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathSegment
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.shizutalk.data.Segment
import app.shizutalk.player.Spoken
import app.shizutalk.player.SpokenLines
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal const val PLAYER_ITEM = 1
internal val BubblePaddingX = 16.dp
internal val BubblePaddingY = 10.dp
private val WordOutset = 2.dp
private val WordCorner = 6.sp
private val LineBar = 5.dp
private const val LINE_TINT = 0.24f
private const val LEAD = 0.25f

@Stable
class PlayingWords(segments: List<Segment>, private val player: PlayerState) {
    private val lines by lazy(LazyThreadSafetyMode.NONE) { SpokenLines(segments) }
    private val layouts = HashMap<Int, LineLayout>()

    val now: List<Spoken> by derivedStateOf(structuralEqualityPolicy()) {
        if (!player.ready || player.position == 0L && !player.playing) emptyList() else lines.at(player.position)
    }

    val seeks: Int get() = player.seeks

    fun playing(): Spoken? = if (player.playing) now.maxByOrNull { it.startMs } else null

    fun show(line: Int, layout: LineLayout) {
        layouts[line] = layout
    }

    fun hide(line: Int, layout: LineLayout) {
        layouts.remove(line, layout)
    }

    fun layout(line: Int): TextLayoutResult? = layouts[line]?.text

    fun startAt(line: Int, touch: Offset): Long? {
        val layout = layout(line) ?: return null
        val caret = layout.getOffsetForPosition(touch)
        val inside = caret > 0 && layout.getBoundingBox(caret - 1).contains(touch)
        return lines.startAt(line, if (inside) caret - 1 else caret)
    }
}

class LineLayout {
    var text: TextLayoutResult? = null
}

class LastTouch {
    var at: Offset? = null
}

fun Modifier.rememberTouch(touch: LastTouch): Modifier = pointerInput(touch) {
    awaitEachGesture {
        touch.at = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
        do {
            val event = awaitPointerEvent(PointerEventPass.Final)
        } while (event.changes.any { it.pressed })
        touch.at = null
    }
}

fun Modifier.spokenLine(spoken: () -> Spoken?, shape: Shape, color: Color, barOnRight: Boolean): Modifier = drawWithCache {
    val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val bar = Size(LineBar.toPx(), size.height)
    val barAt = Offset(if (barOnRight) size.width - bar.width else 0f, 0f)
    onDrawBehind {
        val line = spoken() ?: return@onDrawBehind
        if (line.word != null) return@onDrawBehind
        drawPath(outline, color, alpha = LINE_TINT)
        clipPath(outline) { drawRect(color, barAt, bar) }
    }
}

fun Modifier.spokenWord(spoken: () -> Spoken?, layout: () -> TextLayoutResult?, text: String, color: Color, onColor: Color): Modifier = drawWithCache {
    val outset = WordOutset.toPx()
    val corner = CornerRadius(WordCorner.toPx())
    onDrawWithContent {
        val word = spoken()?.word
        val shown = layout()?.takeIf { it.layoutInput.text.text == text }
        if (word == null || shown == null || word.to > text.length) {
            drawContent()
            return@onDrawWithContent
        }
        val mark = Path()
        for (r in touching(rects(shown.getPathForRange(word.from, word.to)))) {
            mark.addRoundRect(RoundRect(r.left - outset, r.top, r.right + outset, r.bottom, corner))
        }
        drawPath(mark, color)
        clipPath(mark, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
        clipPath(mark) { drawText(shown, color = onColor) }
    }
}

private fun rects(path: Path): List<Rect> {
    val out = ArrayList<Rect>()
    val points = FloatArray(8)
    val segments = path.iterator()
    while (segments.hasNext()) {
        when (segments.next(points)) {
            PathSegment.Type.Move -> out += Rect(points[0], points[1], points[0], points[1])
            PathSegment.Type.Line -> out[out.lastIndex] = out.last().run {
                Rect(minOf(left, points[2]), minOf(top, points[3]), maxOf(right, points[2]), maxOf(bottom, points[3]))
            }
            else -> Unit
        }
    }
    return out
}

internal fun touching(rects: List<Rect>): List<Rect> {
    val out = ArrayList<Rect>()
    for (r in rects.sortedWith(compareBy({ it.top }, { it.left }))) {
        val last = out.lastOrNull()
        if (last != null && last.top == r.top && r.left - last.right <= 1f) {
            out[out.lastIndex] = Rect(last.left, last.top, maxOf(last.right, r.right), maxOf(last.bottom, r.bottom))
        } else {
            out += r
        }
    }
    return out
}

@Composable
fun FollowPlayingWords(words: PlayingWords, following: Following, listState: LazyListState, firstLine: Int, held: Boolean) {
    val screenReader = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    val first by rememberUpdatedState(firstLine)
    val busy by rememberUpdatedState(held)
    val padding = with(LocalDensity.current) { BubblePaddingY.roundToPx() }
    LaunchedEffect(words, following, listState, padding) {
        fun bottom() = listState.layoutInfo.run { viewportEndOffset - afterContentPadding }
        fun row(spoken: Spoken): IntRange? {
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == first + spoken.line } ?: return null
            val layout = words.layout(spoken.line) ?: return null
            val text = item.offset + item.size - padding - layout.size.height
            val word = spoken.word?.takeIf { it.to <= layout.layoutInput.text.length }
            if (word == null) return maxOf(text, 0).let { it..it + layout.getLineBottom(0).toInt() }
            val line = layout.getLineForOffset(word.from)
            return text + layout.getLineTop(line).toInt()..text + layout.getLineBottom(line).toInt()
        }
        fun shown(row: IntRange?) = row != null && row.first >= 0 && row.last <= listState.layoutInfo.viewportEndOffset
        fun settled(row: IntRange?) = row != null && row.first >= 0 && (row.last * 2 - row.first <= bottom() || !listState.canScrollForward)
        suspend fun bring(spoken: Spoken) {
            val lead = (bottom() * LEAD).toInt()
            if (first + spoken.line >= listState.layoutInfo.totalItemsCount) return
            if (row(spoken) == null) listState.animateScrollToItem(first + spoken.line, -lead)
            row(spoken)?.takeIf { !settled(it) }?.let { listState.animateScrollBy((it.first - lead).toFloat()) }
        }

        var ours = false
        launch {
            snapshotFlow { listState.isScrollInProgress }.collect { moving ->
                if (ours) return@collect
                if (moving) following.stop() else words.playing()?.let { following.seen(shown(row(it))) }
            }
        }
        var seeks = words.seeks
        snapshotFlow { words.playing() }.collect { spoken ->
            if (spoken == null) return@collect
            val sought = words.seeks != seeks
            seeks = words.seeks
            val row = row(spoken)
            following.seen(shown(row))
            when {
                !following.on -> Unit
                busy || screenReader?.isTouchExplorationEnabled == true -> following.stop()
                settled(row) -> Unit
                sought && listState.layoutInfo.visibleItemsInfo.any { it.index == PLAYER_ITEM } -> following.lose()
                else -> {
                    ours = true
                    try {
                        bring(spoken)
                    } catch (e: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        following.stop()
                    } finally {
                        ours = false
                    }
                }
            }
        }
    }
}
