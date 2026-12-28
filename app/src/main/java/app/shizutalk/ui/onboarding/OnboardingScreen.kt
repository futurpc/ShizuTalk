package app.shizutalk.ui.onboarding

import androidx.compose.ui.text.style.LineBreak
import androidx.compose.material3.LocalTextStyle
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.shizutalk.R
import app.shizutalk.ui.LocalCallColors
import kotlinx.coroutines.launch
import kotlin.math.abs

private class Page(@StringRes val title: Int, @StringRes val body: Int, val make: (Context, DemoColors) -> Demo)

private val PAGES = listOf(
    Page(R.string.onb_record_title, R.string.onb_record_body, ::RecordDemo),
    Page(R.string.onb_transcript_title, R.string.onb_transcript_body, ::TranscriptDemo),
    Page(R.string.onb_summary_title, R.string.onb_summary_body, ::SummaryDemo),
    Page(R.string.onb_drive_title, R.string.onb_drive_body, ::DriveDemo),
    Page(R.string.onb_modes_title, R.string.onb_modes_body, ::ModesDemo),
    Page(R.string.onb_language_title, R.string.onb_language_body, ::LanguageDemo),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(replay: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val calls = LocalCallColors.current
    val demos = remember(scheme, dark, calls) { val colors = DemoColors(scheme, dark, calls); PAGES.map { it.make(context, colors) } }
    val pager = rememberPagerState { PAGES.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == PAGES.lastIndex

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDone, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.onb_skip), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
            HorizontalPager(pager, modifier = Modifier.weight(1f), beyondViewportPageCount = 1) { i ->
                Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DemoCanvas(demos[i], active = pager.settledPage == i, modifier = Modifier.fillMaxHeight().widthIn(max = 480.dp).fillMaxWidth())
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(PAGES[i].title), fontSize = 26.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, lineHeight = 1.2.em, style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(PAGES[i].body), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 1.4.em)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                PageDots(pager, PAGES.size, Modifier.weight(1f))
                Button(
                    onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 28.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(stringResource(if (last) R.string.onb_get_started else R.string.onb_next), fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun DemoCanvas(demo: Demo, active: Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val moving = remember { scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f }
    val rest = if (moving) Demo.OPENING.toFloat() else demo.hold
    var time by remember(demo, moving) { mutableFloatStateOf(rest) }
    LaunchedEffect(demo, active, moving) {
        time = rest
        if (!active || !moving) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (true) withFrameMillis { time = ((Demo.OPENING + it - start) % demo.loop).toFloat() }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.clip(RoundedCornerShape(20.dp)).clearAndSetSemantics { }) {
        demo.resize(size.width, size.height, rtl)
        val t = time
        drawIntoCanvas { demo.draw(it.nativeCanvas, t) }
    }
}

@Composable
private fun PageDots(pager: PagerState, count: Int, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.outlineVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val label = stringResource(R.string.onb_progress, pager.currentPage + 1, count)
    Box(modifier) {
        Canvas(Modifier.size(width = (count * 16 + 16).dp, height = 8.dp).semantics { contentDescription = label }) {
            val d = 8.dp.toPx()
            val wide = 24.dp.toPx()
            val gap = 8.dp.toPx()
            val position = pager.currentPage + pager.currentPageOffsetFraction
            var x = 0f
            for (i in 0 until count) {
                val k = (1 - abs(position - i)).coerceAtLeast(0f)
                val w = d + (wide - d) * k
                val left = if (rtl) size.width - x - w else x
                drawRoundRect(lerp(idle, primary, k), Offset(left, 0f), Size(w, d), CornerRadius(d / 2))
                x += w + gap
            }
        }
    }
}
