package app.shizutalk.ui.onboarding

import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.EaseOutCubic
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.StaticLayout
import android.text.format.DateFormat
import androidx.core.graphics.ColorUtils
import app.shizutalk.R
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.ui.AppLanguage
import app.shizutalk.ui.formatBytes
import app.shizutalk.ui.packTitle
import app.shizutalk.ui.formatDuration
import java.text.Collator
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private fun clockText(context: Context, hour: Int, minute: Int): String {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, hour)
    c.set(Calendar.MINUTE, minute)
    return DateFormat.getTimeFormat(context).format(c.time)
}

class RecordDemo(context: Context, col: DemoColors) : Demo(context, col, 7_600L, 4_300f) {
    private val name = context.getString(R.string.onb_demo_name)
    private val me = context.getString(R.string.speaker_me)
    private val title = context.getString(R.string.notif_recording)
    private val app = context.getString(R.string.app_name)
    private val stop = context.getString(R.string.action_stop_recording)
    private val header = "$app · ${context.getString(R.string.onb_demo_now)}"
    private val clock = clockText(context, 10, 40)
    private val timers = Array(12) { formatDuration((it + 3) * 1_000L) }
    private var zNotif = 1f
    private var zPanel = 1f
    private var nameShown = Label("", 0f)
    private var meLane = Label("", 0f)
    private var nameLane = Label("", 0f)
    private var headerShown = Label("", 0f)
    private var titleShown = Label("", 0f)
    private var stopShown = Label("", 0f)

    override fun layoutScene() {
        nameShown = fit(name, 24f, regular, 280f)
        meLane = fit(me, 13f, medium, 250f)
        nameLane = fit(name, 13f, medium, 250f)
        headerShown = fit(header, 10.5f, regular, 250f)
        titleShown = fit(title, 15f, medium, 272f)
        stopShown = fit(stop, 12.5f, medium, 272f)
        zNotif = min(zoomFor(300 * su, 92 * su), 2.1f)
        zPanel = min(zoomFor(296 * su, 150 * su), 2.0f)
    }

    override fun drawScene(c: Canvas, t: Float) {
        val zin = EaseInOutCubic.transform(phase(t, 1_500f, 2_100f))
        val pan = EaseInOutCubic.transform(phase(t, 2_700f, 3_300f))
        val zout = EaseInOutCubic.transform(phase(t, 6_000f, 6_600f))
        val k = zin * (1 - zout)
        val fx = screen.centerX()
        val fy = lerp(sy(76f), sy(366f), pan)
        val s = lerp(zNotif, zPanel, pan)
        c.save()
        camera(c, fx, fy, 1 + (s - 1) * k, k)
        drawPhone(c)
        clipScreen(c)
        drawStatusBar(c, clock, col.onSurface, EaseOutBack.transform(phase(t, 600f, 900f)), phase(t, 700f, 1_500f))
        val cx = screen.centerX()
        fill.color = col.primaryContainer
        c.drawCircle(cx, sy(178f), 36 * su, fill)
        drawCentered(c, name.take(1), cx, sy(189f), 30f, col.onPrimaryContainer, medium)
        drawCentered(c, nameShown, cx, sy(246f), col.onSurface)
        drawCentered(c, timers[((t / 1_000f).toInt()).coerceIn(0, timers.size - 1)], cx, sy(270f), 14f, col.onSurfaceVariant)

        val panelIn = EaseOutCubic.transform(phase(t, 2_500f, 2_900f))
        if (panelIn > 0f) {
            c.save()
            c.translate(0f, (1 - panelIn) * 16 * su)
            val a = (255 * panelIn).toInt()
            box(rect, 12f, 292f, 296f, 148f)
            fill.color = ColorUtils.setAlphaComponent(col.surfaceLow, a)
            c.drawRoundRect(rect, 22 * su, 22 * su, fill)
            lane(c, meLane, 318f, col.primary, talk(t, 3_400f, 4_800f), a, t, 0)
            lane(c, nameLane, 384f, col.tertiary, talk(t, 4_800f, 6_200f), a, t, 7)
            c.restore()
        }

        for (i in 0..2) {
            fill.color = col.surfaceHigh
            c.drawCircle(sx(84f + i * 76f), sy(484f), 24 * su, fill)
            fill.color = col.onSurfaceVariant
            c.drawCircle(sx(84f + i * 76f), sy(484f), 4 * su, fill)
        }
        fill.color = 0xFFDC3B3B.toInt()
        c.drawCircle(cx, sy(556f), 30 * su, fill)
        fill.color = Color.WHITE
        c.drawRoundRect(cx - 13 * su, sy(552f), cx + 13 * su, sy(560f), 4 * su, 4 * su, fill)

        notification(c, t)
        drawLoopFade(c, t, col.background)
        c.restore()
        c.restore()
    }

    private fun talk(t: Float, a: Float, b: Float): Float = min(phase(t, a, a + 250f), 1 - phase(t, b - 250f, b))

    private fun lane(c: Canvas, label: Label, y: Float, color: Int, level: Float, alpha: Int, t: Float, seed: Int) {
        fill.color = ColorUtils.setAlphaComponent(color, alpha)
        c.drawCircle(sx(34f), sy(y - 4f), 4 * su, fill)
        drawStart(c, label, 46f, y, ColorUtils.setAlphaComponent(col.onSurface, alpha), medium)
        val bars = 24
        for (i in 0 until bars) {
            val wave = abs(sin(i * 1.7f + seed + t / 90f)) * abs(sin(i * 0.45f + seed + t / 260f))
            val h = (3f + 26f * level * (0.3f + 0.7f * wave)) * su
            val x = sx(32f + i * 11f)
            val cy = sy(y + 30f)
            fill.color = ColorUtils.setAlphaComponent(color, (alpha * (0.35f + 0.65f * level)).toInt())
            c.drawRoundRect(x - 2.5f * su, cy - h / 2, x + 2.5f * su, cy + h / 2, 2.5f * su, 2.5f * su, fill)
        }
    }

    private fun notification(c: Canvas, t: Float) {
        val drop = EaseOutBack.transform(phase(t, 900f, 1_300f))
        if (drop <= 0f) return
        val y = lerp(-100f, 30f, drop)
        box(rect, 10f, y, 300f, 92f)
        fill.color = col.surfaceHighest
        fill.setShadowLayer(10 * su, 0f, 3 * su, 0x40000000)
        c.drawRoundRect(rect, 20 * su, 20 * su, fill)
        fill.clearShadowLayer()
        fill.color = col.tertiary
        c.drawCircle(sx(30f), sy(y + 22f), 8 * su, fill)
        drawStart(c, headerShown, 46f, y + 26f, col.onSurfaceVariant)
        drawStart(c, titleShown, 24f, y + 52f, col.onSurface, medium)
        drawStart(c, stopShown, 24f, y + 78f, col.primary, medium)
    }
}

class TranscriptDemo(context: Context, col: DemoColors) : Demo(context, col, 7_800L, 4_600f) {
    private val name = context.getString(R.string.onb_demo_name)
    private val me = context.getString(R.string.speaker_me)
    private val heading = context.getString(R.string.transcript_title)
    private val sub = context.getString(R.string.direction_incoming)
    private val chip = context.getString(R.string.capture_split)
    private val clock = clockText(context, 10, 41)
    private val lines = listOf(
        context.getString(R.string.onb_demo_line1) to true,
        context.getString(R.string.onb_demo_line2) to false,
        context.getString(R.string.onb_demo_line3) to true,
        context.getString(R.string.onb_demo_line4) to false,
    )
    private val labels = listOf(me to 0L, name to 5_000L, me to 8_000L, name to 12_000L).map { (who, at) -> "$who · ${formatDuration(at)}" }
    private val labelsShown = Array(4) { Label("", 0f) }
    private var nameShown = Label("", 0f)
    private var subShown = Label("", 0f)
    private var chipShown = Label("", 0f)
    private var headingShown = Label("", 0f)
    private var layouts: List<StaticLayout> = emptyList()
    private val widths = FloatArray(4)
    private val tops = FloatArray(4)
    private val heights = FloatArray(4)
    private var zf = 1f

    override fun layoutScene() {
        for (i in labels.indices) labelsShown[i] = fit(labels[i], 11f, regular, 270f)
        nameShown = fit(name, 24f, medium, 280f)
        subShown = fit(sub, 12f, regular, 262f)
        chipShown = fit(chip, 12f, medium, 280f)
        headingShown = fit(heading, 20f, medium, 280f)
        layouts = lines.map { (s, mine) -> layoutText(s, 14f, regular, 200f, if (mine) col.onSecondaryContainer else col.onSurface) }
        var y = 204f
        layouts.forEachIndexed { i, l ->
            var w = 0f
            for (line in 0 until l.lineCount) w = max(w, l.getLineWidth(line))
            widths[i] = w / su + 28f
            heights[i] = l.height / su + 20f
            tops[i] = y + 16f
            y = tops[i] + heights[i] + 12f
        }
        zf = min(zoomFor(300 * su, 260 * su), 1.7f)
    }

    override fun drawScene(c: Canvas, t: Float) {
        val zin = EaseInOutCubic.transform(phase(t, 300f, 900f))
        val zout = EaseInOutCubic.transform(phase(t, 5_600f, 6_200f))
        val k = zin * (1 - zout)
        val follow = EaseInOutCubic.transform(phase(t, 900f, 4_000f))
        val fy = lerp(sy(tops[0] + 40f), sy(tops[3] - 10f), follow)
        c.save()
        camera(c, screen.centerX(), fy, 1 + (zf - 1) * k, k)
        drawPhone(c)
        clipScreen(c)
        drawStatusBar(c, clock, col.onSurface)
        drawArrowBack(c, sx(28f), sy(54f), col.onSurface)
        drawStart(c, nameShown, 20f, 104f, col.onSurface, medium)
        drawCallArrow(c, sx(27f), sy(121.5f), true, 9f, col.incoming)
        drawStart(c, subShown, 38f, 126f, col.onSurfaceVariant)
        drawStart(c, chipShown, 20f, 150f, col.primary, medium)
        drawStart(c, headingShown, 20f, 190f, col.onSurface, medium)
        layouts.forEachIndexed { i, l -> bubble(c, t, i, l) }
        drawLoopFade(c, t, col.background)
        c.restore()
        c.restore()
    }

    private fun bubble(c: Canvas, t: Float, i: Int, l: StaticLayout) {
        val a = 800f + i * 1_000f
        val k = EaseOutBack.transform(phase(t, a, a + 380f))
        val alpha = phase(t, a, a + 200f)
        if (alpha <= 0f) return
        val mine = lines[i].second
        val w = widths[i]
        val x = if (mine) 304f - w else 16f
        c.save()
        val pivotX = if (mine) sx(304f) else sx(16f)
        c.scale(0.85f + 0.15f * k, 0.85f + 0.15f * k, pivotX, sy(tops[i]))
        val labelX = if (mine) 304f - 8f else 24f
        if (mine) drawEnd(c, labelsShown[i], labelX, tops[i] - 5f, ColorUtils.setAlphaComponent(col.onSurfaceVariant, (255 * alpha).toInt()))
        else drawStart(c, labelsShown[i], labelX, tops[i] - 5f, ColorUtils.setAlphaComponent(col.onSurfaceVariant, (255 * alpha).toInt()))
        box(rect, x, tops[i], w, heights[i])
        val tap = if (i == 1) phase(t, 4_700f, 5_300f) else 0f
        fill.color = ColorUtils.setAlphaComponent(if (mine) col.secondaryContainer else col.surfaceHigh, (255 * alpha).toInt())
        c.drawRoundRect(rect, 18 * su, 18 * su, fill)
        if (tap > 0f && tap < 1f) {
            stroke.color = ColorUtils.setAlphaComponent(col.primary, (255 * sin(PI * tap).toFloat()).toInt())
            stroke.strokeWidth = 2 * su
            c.drawRoundRect(rect, 18 * su, 18 * su, stroke)
        }
        drawLayout(c, l, x + 14f, tops[i] + 10f, w - 28f, alpha)
        c.restore()
        if (i == 1) drawTouch(c, rect.centerX(), rect.centerY(), phase(t, 4_700f, 5_200f), 34 * su)
    }
}

class SummaryDemo(context: Context, col: DemoColors) : Demo(context, col, 8_000L, 4_700f) {
    private val name = context.getString(R.string.onb_demo_name)
    private val sub = context.getString(R.string.direction_incoming)
    private val heading = context.getString(R.string.summary_title)
    private val working = context.getString(R.string.summarizing)
    private val clock = clockText(context, 10, 42)
    private val items = listOf(
        context.getString(R.string.onb_demo_sum_1) to 0,
        context.getString(R.string.onb_demo_sum_2) to 1,
        context.getString(R.string.onb_demo_sum_3) to 1,
    )
    private var layouts: List<StaticLayout> = emptyList()
    private val tops = FloatArray(3)
    private var fullH = 0f
    private var zf = 1f
    private var nameShown = Label("", 0f)
    private var subShown = Label("", 0f)
    private var headingShown = Label("", 0f)
    private var workingShown = Label("", 0f)

    override fun layoutScene() {
        nameShown = fit(name, 24f, medium, 280f)
        subShown = fit(sub, 12f, regular, 262f)
        headingShown = fit(heading, 14f, medium, 240f)
        workingShown = fit(working, 13f, regular, 230f)
        layouts = items.map { (s, kind) -> layoutText(s, 13.5f, regular, if (kind == 0) 252f else 226f, col.onPrimaryContainer) }
        var y = 266f
        layouts.forEachIndexed { i, l ->
            if (i == 1) y += 6f
            tops[i] = y
            y += l.height / su + 6f
        }
        fullH = y - 216f + 14f
        zf = min(zoomFor(300 * su, (fullH + 16) * su), 1.7f)
    }

    override fun drawScene(c: Canvas, t: Float) {
        val zin = EaseInOutCubic.transform(phase(t, 500f, 1_100f))
        val zout = EaseInOutCubic.transform(phase(t, 6_200f, 6_800f))
        val k = zin * (1 - zout)
        c.save()
        camera(c, screen.centerX(), sy(216f + fullH / 2), 1 + (zf - 1) * k, k)
        drawPhone(c)
        clipScreen(c)
        drawStatusBar(c, clock, col.onSurface)
        drawArrowBack(c, sx(28f), sy(54f), col.onSurface)
        drawStart(c, nameShown, 20f, 104f, col.onSurface, medium)
        drawCallArrow(c, sx(27f), sy(121.5f), true, 9f, col.incoming)
        drawStart(c, subShown, 38f, 126f, col.onSurfaceVariant)
        roundBox(c, 16f, 140f, 288f, 64f, 22f, col.surfaceHigh)
        fill.color = col.primary
        c.drawCircle(sx(50f), sy(172f), 18 * su, fill)
        box(rect, 80f, 170f, 206f, 4f)
        fill.color = ColorUtils.setAlphaComponent(col.primary, 0x40)
        c.drawRoundRect(rect, 2 * su, 2 * su, fill)

        val grow = EaseInOutCubic.transform(phase(t, 1_900f, 2_300f))
        val h = lerp(84f, fullH, grow)
        roundBox(c, 16f, 216f, 288f, h, 22f, col.primaryContainer)
        drawSparkle(c, sx(40f), sy(240f), 7 * su, col.onPrimaryContainer)
        drawStart(c, headingShown, 54f, 245f, col.onPrimaryContainer, medium)
        if (t < 2_000f) {
            val a = 1 - phase(t, 1_800f, 2_000f)
            loader(c, sx(44f), sy(276f), 11 * su, t, a)
            drawStart(c, workingShown, 64f, 281f, ColorUtils.setAlphaComponent(col.onPrimaryContainer, (255 * a).toInt()))
        }
        layouts.forEachIndexed { i, l ->
            val r = 2_050f + i * 380f
            val a = phase(t, r, r + 260f)
            if (a <= 0f) return@forEachIndexed
            c.save()
            c.translate(0f, (1 - EaseOutCubic.transform(a)) * 8 * su)
            if (items[i].second == 0) {
                drawLayout(c, l, 28f, tops[i], 252f, a)
            } else {
                fill.color = ColorUtils.setAlphaComponent(col.onPrimaryContainer, (255 * a).toInt())
                c.drawCircle(sx(34f), sy(tops[i] + 9f), 2.2f * su, fill)
                drawLayout(c, l, 50f, tops[i], 226f, a)
            }
            c.restore()
        }
        drawLoopFade(c, t, col.background)
        c.restore()
        c.restore()
    }

    private fun loader(c: Canvas, cx: Float, cy: Float, r: Float, t: Float, a: Float) {
        path.reset()
        val spin = t / 700f
        for (i in 0..64) {
            val th = i / 64f * 2 * PI.toFloat()
            val rr = r * (1 + 0.14f * cos(8 * th + spin * 3))
            val x = cx + rr * cos(th + spin)
            val y = cy + rr * sin(th + spin)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fill.color = ColorUtils.setAlphaComponent(col.primary, (255 * a).toInt())
        c.drawPath(path, fill)
    }
}

class DriveDemo(context: Context, col: DemoColors) : CallsDemo(context, col, 9_800L, 2_950f) {
    private val name = context.getString(R.string.onb_demo_name)
    private val calls = arrayOf(
        Call(name, "${formatDuration(43_000L)} · ${context.getString(R.string.row_summary)}", clockText(context, 10, 20), incoming = true, summary = true),
        Call(context.getString(R.string.onb_demo_contact), "${formatDuration(12_000L)} · ${context.getString(R.string.row_transcript)}", clockText(context, 9, 15), incoming = false, pinned = true),
        Call(context.getString(R.string.onb_demo_unknown_number), "${formatDuration(65_000L)} · ${context.getString(R.string.row_transcript)}", clockText(context, 8, 50), incoming = true),
    )
    private val radii = arrayOf(rowFirst, rowMid, rowLast)
    private val whoShown = Array(3) { Label("", 0f) }
    private val lineShown = Array(3) { Label("", 0f) }
    private val drive = context.getString(R.string.drive_section)
    private val incoming = context.getString(R.string.direction_incoming)
    private val only = context.getString(R.string.drive_only)
    private val fetching = context.getString(R.string.drive_fetching)
    private val download = context.getString(R.string.drive_download)
    private val volume = context.getString(R.string.volume_normal)
    private val heading = context.getString(R.string.summary_title)
    private val summary = context.getString(R.string.onb_demo_sum_1)
    private val clock = clockText(context, 10, 46)
    private val positions = Array(20) { formatDuration(it * 1_000L) }
    private val total = formatDuration(43_000L)
    private val folderBack = ColorUtils.blendARGB(col.primary, col.background, 0.4f)
    private var driveShown = Label("", 0f)
    private var nameShown = Label("", 0f)
    private var incomingShown = Label("", 0f)
    private var onlyShown = Label("", 0f)
    private var fetchingShown = Label("", 0f)
    private var downloadShown = Label("", 0f)
    private var volumeShown = Label("", 0f)
    private var headingShown = Label("", 0f)
    private var summaryLayout: StaticLayout? = null
    private var summaryH = 0f
    private var zUpload = 1f
    private var zRow = 1f
    private var zPlayer = 1f

    override fun layoutScene() {
        layoutCalls()
        for (i in calls.indices) {
            whoShown[i] = fitWho(calls[i].who)
            lineShown[i] = fitLine(calls[i].line)
        }
        driveShown = fit(drive, 10.5f, medium, 66f)
        nameShown = fit(name, 24f, medium, 280f)
        incomingShown = fit(incoming, 12f, regular, 262f)
        downloadShown = fit(download, 12f, medium, 120f)
        onlyShown = fit(only, 12f, regular, 292f - 48f - widthOf(downloadShown.text, downloadShown.size, medium) - 10f)
        fetchingShown = fit(fetching, 12f, regular, 244f)
        volumeShown = fit(volume, 11f, regular, 56f)
        headingShown = fit(heading, 14f, medium, 240f)
        val layout = layoutText(summary, 13.5f, regular, 252f, col.onPrimaryContainer)
        summaryLayout = layout
        summaryH = 44f + layout.height / su + 16f
        zUpload = min(zoomFor(300 * su, 290 * su), 1.5f)
        zRow = min(zoomFor(300 * su, 124 * su), 1.9f)
        zPlayer = min(zoomFor(300 * su, 172 * su), 1.8f)
    }

    override fun drawScene(c: Canvas, t: Float) {
        val zin = EaseInOutCubic.transform(phase(t, 500f, 1_100f))
        val toRow = EaseInOutCubic.transform(phase(t, 3_000f, 3_600f))
        val toPlayer = EaseInOutCubic.transform(phase(t, 4_350f, 4_950f))
        val zout = EaseInOutCubic.transform(phase(t, 8_000f, 8_600f))
        val k = zin * (1 - zout)
        val fx = lerp(sx(UPLOAD_X), screen.centerX(), toRow)
        var fy = lerp(sy(UPLOAD_Y), sy(ROWS_TOP + 30f), toRow)
        var s = lerp(zUpload, zRow, toRow)
        fy = lerp(fy, sy(PLAYER_Y), toPlayer)
        s = lerp(s, zPlayer, toPlayer)
        c.save()
        camera(c, fx, fy, 1 + (s - 1) * k, k)
        drawPhone(c)
        clipScreen(c)
        val leave = EaseInOutCubic.transform(phase(t, 4_350f, 4_550f))
        val arrive = EaseInOutCubic.transform(phase(t, 4_500f, 4_750f))
        if (leave < 1f) listPage(c, t)
        if (leave > 0f) {
            fill.color = fade(col.background, (255 * leave).toInt())
            c.drawRect(screen, fill)
        }
        if (arrive > 0f) callPage(c, t, arrive)
        drawStatusBar(c, clock, col.onSurface)
        drawTouch(c, screen.centerX(), sy(ROWS_TOP + 30f), phase(t, 4_000f, 4_450f), 34 * su)
        drawTouch(c, sx(50f), sy(PLAY_Y), phase(t, 5_300f, 5_750f), 28 * su)
        drawLoopFade(c, t, col.background)
        c.restore()
        folder(c, t)
        c.restore()
    }

    private fun land(i: Int): Float = 1_700f + 450f * i

    private fun listPage(c: Canvas, t: Float) {
        drawCallsTop(c, 255)
        drawDay(c, DAY_Y, 255)
        val press = 1 - 0.03f * sin(PI.toFloat() * phase(t, 4_000f, 4_300f))
        val freed = phase(t, 3_600f, 3_950f)
        for (i in calls.indices) {
            val y = ROWS_TOP + i * ROW_STEP
            val d = phase(t, land(i), land(i) + 300f)
            c.save()
            if (i == 0) c.scale(press, press, screen.centerX(), sy(y + 30f))
            drawCallRow(c, y, calls[i], whoShown[i], lineShown[i], radii[i], 255, drive = d, only = if (i == 0) freed else 0f)
            pulse(c, sx(284.5f), sy(y + MARK_Y), d, col.onSurfaceVariant)
            if (i == 0) pulse(c, sx(284.5f), sy(y + MARK_Y), freed, col.primary)
            c.restore()
        }
    }

    private fun pulse(c: Canvas, cx: Float, cy: Float, k: Float, color: Int) {
        if (k <= 0f || k >= 1f) return
        stroke.color = ColorUtils.setAlphaComponent(color, (200 * (1 - k)).toInt())
        stroke.strokeWidth = 1.5f * su
        c.drawCircle(cx, cy, (8f + 12f * EaseOutCubic.transform(k)) * su, stroke)
    }

    private fun folder(c: Canvas, t: Float) {
        val pop = EaseOutBack.transform(phase(t, 300f, 700f))
        val a = 1 - phase(t, loop - 400f, loop.toFloat())
        if (pop <= 0f || a <= 0f) return
        var bump = 0f
        for (i in calls.indices) bump += sin(PI.toFloat() * phase(t, land(i), land(i) + 280f))
        val cx = sx(FOLDER_X)
        val cy = sy(FOLDER_Y) + sin(t / 520f) * 2f * su
        val sc = pop * (1 + 0.1f * bump)
        val al = (255 * a).toInt()
        c.save()
        c.translate(cx, cy)
        c.scale(sc, sc)
        fill.color = fade(folderBack, al)
        c.drawRoundRect(-30 * su, -27 * su, -5 * su, -13 * su, 5 * su, 5 * su, fill)
        c.drawRoundRect(-30 * su, -21 * su, 30 * su, 22 * su, 7 * su, 7 * su, fill)
        c.restore()
        for (i in calls.indices) token(c, t, i, cx, cy, al)
        c.save()
        c.translate(cx, cy)
        c.scale(sc, sc)
        fill.color = fade(col.primary, al)
        fill.setShadowLayer(6 * su, 0f, 2 * su, ColorUtils.setAlphaComponent(Color.BLACK, (0x40 * a).toInt()))
        c.drawRoundRect(-30 * su, -12 * su, 30 * su, 22 * su, 7 * su, 7 * su, fill)
        fill.clearShadowLayer()
        drawCloud(c, 0f, 5 * su, 22f, fade(col.onPrimary, al))
        drawCentered(c, driveShown, 0f, 40 * su, fade(col.onSurface, al), medium)
        c.restore()
    }

    private fun token(c: Canvas, t: Float, i: Int, fx: Float, fy: Float, alpha: Int) {
        val u = phase(t, land(i) - 600f, land(i))
        if (u <= 0f || u >= 1f) return
        val e = EaseInOutCubic.transform(u)
        val x0 = sx(284.5f)
        val y0 = sy(ROWS_TOP + i * ROW_STEP + MARK_Y)
        val y2 = fy - 10 * su
        val x1 = lerp(x0, fx, 0.3f)
        val y1 = min(y0, y2) - 46 * su
        val m = 1 - e
        val x = m * m * x0 + 2 * m * e * x1 + e * e * fx
        val y = m * m * y0 + 2 * m * e * y1 + e * e * y2
        val sc = EaseOutBack.transform(phase(u, 0f, 0.3f)) * (1 - 0.35f * phase(u, 0.75f, 1f))
        if (sc <= 0f) return
        c.save()
        c.translate(x, y)
        c.scale(sc, sc)
        c.rotate((if (rtl) 10f else -10f) * sin(PI.toFloat() * u))
        fill.color = fade(col.primaryContainer, alpha)
        c.drawRoundRect(-9 * su, -11 * su, 9 * su, 11 * su, 4 * su, 4 * su, fill)
        stroke.color = fade(col.primary, alpha / 2)
        stroke.strokeWidth = su
        c.drawRoundRect(-9 * su, -11 * su, 9 * su, 11 * su, 4 * su, 4 * su, stroke)
        fill.color = fade(col.onPrimaryContainer, alpha)
        for (j in BARS.indices) {
            val bx = (-5.25f + j * 3.5f) * su
            val h = BARS[j] * su / 2
            c.drawRoundRect(bx - su, -h, bx + su, h, su, su, fill)
        }
        c.restore()
    }

    private fun callPage(c: Canvas, t: Float, alpha: Float) {
        val a = (255 * alpha).toInt()
        c.save()
        c.translate(0f, (1 - alpha) * 14 * su)
        drawArrowBack(c, sx(28f), sy(54f), fade(col.onSurface, a))
        drawStart(c, nameShown, 20f, 104f, fade(col.onSurface, a), medium)
        drawCallArrow(c, sx(27f), sy(121.5f), true, 9f, fade(col.incoming, a))
        drawStart(c, incomingShown, 38f, 126f, fade(col.onSurfaceVariant, a))
        roundBox(c, 16f, CARD_Y, 288f, 150f, 26f, fade(col.surfaceHigh, a))
        player(c, t, a)
        footer(c, t, a)
        roundBox(c, 16f, 304f, 288f, summaryH, 22f, fade(col.primaryContainer, a))
        drawSparkle(c, sx(40f), sy(328f), 7 * su, fade(col.onPrimaryContainer, a))
        drawStart(c, headingShown, 54f, 333f, fade(col.onPrimaryContainer, a), medium)
        summaryLayout?.let { drawLayout(c, it, 28f, 348f, 252f, alpha) }
        c.restore()
    }

    private fun player(c: Canvas, t: Float, a: Int) {
        val playing = EaseInOutCubic.transform(phase(t, PLAY_AT, PLAY_AT + 250f))
        val bx = sx(50f)
        val by = sy(PLAY_Y)
        val r = 22 * su
        val corner = lerp(22f, 12f, playing) * su
        fill.color = fade(col.primary, a)
        c.drawRoundRect(bx - r, by - r, bx + r, by + r, corner, corner, fill)
        if (playing < 1f) {
            fill.color = fade(col.onPrimary, (a * (1 - playing)).toInt())
            path.reset()
            path.moveTo(bx - 6 * su, by - 9 * su)
            path.lineTo(bx + 9 * su, by)
            path.lineTo(bx - 6 * su, by + 9 * su)
            path.close()
            c.drawPath(path, fill)
        }
        if (playing > 0f) {
            fill.color = fade(col.onPrimary, (a * playing).toInt())
            c.drawRoundRect(bx - 7 * su, by - 8 * su, bx - 2.5f * su, by + 8 * su, 1.5f * su, 1.5f * su, fill)
            c.drawRoundRect(bx + 2.5f * su, by - 8 * su, bx + 7 * su, by + 8 * su, 1.5f * su, 1.5f * su, fill)
        }

        val left = min(sx(84f), sx(292f))
        val right = max(sx(84f), sx(292f))
        val ty = sy(PLAY_Y - 4f)
        val p = min(0.4f, max(0f, t - PLAY_AT) / 9_000f)
        val thumb = left + (right - left) * p
        val gap = 5 * su
        stroke.strokeWidth = 3.5f * su
        if (thumb - gap > left) {
            val amp = 2.4f * su * playing
            path.reset()
            var x = left
            path.moveTo(x, ty + amp * sin((x - left) / (4 * su) - t / 110f))
            while (x < thumb - gap) {
                x = min(x + 2 * su, thumb - gap)
                path.lineTo(x, ty + amp * sin((x - left) / (4 * su) - t / 110f))
            }
            stroke.color = fade(col.primary, a)
            c.drawPath(path, stroke)
        }
        stroke.color = fade(col.secondaryContainer, a)
        c.drawLine(thumb + gap, ty, right, ty, stroke)
        fill.color = fade(col.primary, a)
        c.drawRoundRect(thumb - 1.5f * su, ty - 12 * su, thumb + 1.5f * su, ty + 12 * su, 1.5f * su, 1.5f * su, fill)
        c.drawCircle(right - 2 * su, ty, 1.4f * su, fill)
        text.textSize = 11 * su
        text.typeface = regular
        text.color = fade(col.onSurfaceVariant, a)
        text.textAlign = Paint.Align.LEFT
        c.drawText(positions[(p * 43).toInt().coerceIn(0, positions.size - 1)], left, sy(PLAY_Y + 24f), text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText(total, right, sy(PLAY_Y + 24f), text)
        text.textAlign = Paint.Align.LEFT

        val vy = sy(VOLUME_Y)
        fill.color = fade(col.onSurfaceVariant, a)
        path.reset()
        path.moveTo(sx(28f), vy - 3 * su)
        path.lineTo(sx(31f), vy - 3 * su)
        path.lineTo(sx(35.5f), vy - 7 * su)
        path.lineTo(sx(35.5f), vy + 7 * su)
        path.lineTo(sx(31f), vy + 3 * su)
        path.lineTo(sx(28f), vy + 3 * su)
        path.close()
        c.drawPath(path, fill)
        stroke.color = fade(col.onSurfaceVariant, a)
        stroke.strokeWidth = 1.6f * su
        val ar = 4.5f * su
        rect2.set(sx(35.5f) - ar, vy - ar, sx(35.5f) + ar, vy + ar)
        c.drawArc(rect2, if (rtl) 135f else -45f, 90f, false, stroke)
        stroke.color = fade(col.secondaryContainer, a)
        stroke.strokeWidth = 3.5f * su
        c.drawLine(sx(58f), vy, sx(206f), vy, stroke)
        fill.color = fade(col.primary, a)
        c.drawRoundRect(sx(53f) - 1.5f * su, vy - 9 * su, sx(53f) + 1.5f * su, vy + 9 * su, 1.5f * su, 1.5f * su, fill)
        drawStart(c, volumeShown, 216f, VOLUME_Y + 4f, fade(col.onSurfaceVariant, a))
        fill.color = fade(col.onSurfaceVariant, a)
        for (j in -1..1) c.drawCircle(sx(288f), vy + j * 5 * su, 1.6f * su, fill)
    }

    private fun footer(c: Canvas, t: Float, a: Int) {
        val stay = min(1f, 1 - phase(t, 5_420f, 5_520f) + phase(t, PLAY_AT + 100f, PLAY_AT + 220f))
        val f = phase(t, 5_500f, 5_620f) * (1 - phase(t, PLAY_AT, PLAY_AT + 100f))
        drawCloud(c, sx(32f), sy(FOOT_Y - 4f), 15f, fade(col.onSurfaceVariant, a))
        if (stay > 0f) {
            val aa = (a * stay).toInt()
            drawStart(c, onlyShown, 48f, FOOT_Y, fade(col.onSurfaceVariant, aa))
            drawEnd(c, downloadShown, 292f, FOOT_Y, fade(col.primary, aa), medium)
        }
        if (f > 0f) {
            val aa = (a * f).toInt()
            drawStart(c, fetchingShown, 48f, FOOT_Y, fade(col.onSurfaceVariant, aa))
            val got = EaseInOutCubic.transform(phase(t, 5_520f, 6_050f))
            box(rect, 30f, FOOT_Y + 9f, 260f, 4f)
            fill.color = fade(col.primary, aa / 4)
            c.drawRoundRect(rect, 2 * su, 2 * su, fill)
            box(rect, 30f, FOOT_Y + 9f, 260f * got, 4f)
            fill.color = fade(col.primary, aa)
            c.drawRoundRect(rect, 2 * su, 2 * su, fill)
        }
    }

    companion object {
        private const val UPLOAD_X = 238f
        private const val UPLOAD_Y = 232f
        private const val FOLDER_X = 362f
        private const val FOLDER_Y = 140f
        private const val CARD_Y = 142f
        private const val PLAY_Y = 184f
        private const val PLAYER_Y = 218f
        private const val VOLUME_Y = 238f
        private const val FOOT_Y = 268f
        private const val PLAY_AT = 6_150f
        private val BARS = floatArrayOf(6f, 12f, 8f, 10f)
    }
}

class ModesDemo(context: Context, col: DemoColors) : CallsDemo(context, col, 8_400L, 2_950f) {
    private val page = context.getString(R.string.section_recording)
    private val autoSection = context.getString(R.string.rec_auto_section)
    private val handSection = context.getString(R.string.rec_manual_section)
    private val titlesRaw = arrayOf(
        context.getString(R.string.rec_auto_contacts),
        context.getString(R.string.rec_auto_others),
        context.getString(R.string.rec_auto_hidden),
    )
    private val titles = Array(3) { Label("", 0f) }
    private val inLabel = context.getString(R.string.rec_incoming)
    private val outLabel = context.getString(R.string.rec_outgoing)
    private var inShown = Label("", 0f)
    private var outShown = Label("", 0f)
    private val floatingTitle = context.getString(R.string.floating_title)
    private var floatingShown = Label("", 0f)
    private var pageShown = Label("", 0f)
    private var autoShown = Label("", 0f)
    private var handShown = Label("", 0f)
    private val rows = arrayOf(
        Call(context.getString(R.string.onb_demo_contact), "${formatDuration(12_000L)} · ${context.getString(R.string.row_transcript)}", clockText(context, 9, 15), incoming = false),
        Call(context.getString(R.string.onb_demo_name), "${formatDuration(43_000L)} · ${context.getString(R.string.row_summary)}", clockText(context, 8, 50), incoming = true, summary = true),
    )
    private val live = Call(context.getString(R.string.onb_demo_unknown_number), context.getString(R.string.row_recording), clockText(context, 10, 43), incoming = true)
    private val rowWho = Array(2) { Label("", 0f) }
    private val rowLine = Array(2) { Label("", 0f) }
    private var liveWho = Label("", 0f)
    private var liveLine = Label("", 0f)
    private val clock = clockText(context, 10, 44)
    private val track = RectF()
    private val rTop = FloatArray(8)
    private val rMid = FloatArray(8)
    private val rBottom = FloatArray(8)
    private val rAll = FloatArray(8)
    private val radii = arrayOf(rTop, rMid, rBottom)
    private val picks = FloatArray(6)
    private val rowY = floatArrayOf(140f, 234f, 328f)
    private val rowH = floatArrayOf(92f, 92f, 64f)
    private var zGroup = 1f
    private var zHand = 1f
    private var zList = 1f

    override fun layoutScene() {
        layoutCalls()
        for (i in titles.indices) titles[i] = fit(titlesRaw[i], 14f, medium, 250f)
        floatingShown = fit(floatingTitle, 14f, medium, 200f)
        inShown = fit(inLabel, 12f, regular, 186f)
        outShown = fit(outLabel, 12f, regular, 186f)
        pageShown = fit(page, 22f, medium, 246f)
        autoShown = fit(autoSection, 12f, medium, 264f)
        handShown = fit(handSection, 12f, medium, 264f)
        for (i in rows.indices) {
            rowWho[i] = fitWho(rows[i].who)
            rowLine[i] = fitLine(rows[i].line)
        }
        liveWho = fitWho(live.who)
        liveLine = fitLine(live.line)
        for (i in 0 until 8) {
            rTop[i] = (if (i < 4) 22f else 4f) * su
            rMid[i] = 4f * su
            rBottom[i] = (if (i < 4) 4f else 22f) * su
            rAll[i] = 22f * su
        }
        zGroup = min(zoomFor(300 * su, 270 * su), 1.7f)
        zHand = min(zoomFor(300 * su, 110 * su), 2.0f)
        zList = min(zoomFor(300 * su, 262 * su), 1.6f)
    }

    override fun drawScene(c: Canvas, t: Float) {
        val zin = EaseInOutCubic.transform(phase(t, 400f, 1_000f))
        val toHand = EaseInOutCubic.transform(phase(t, 3_000f, 3_500f))
        val toList = EaseInOutCubic.transform(phase(t, 4_400f, 4_900f))
        val toCalls = EaseInOutCubic.transform(phase(t, 4_300f, 4_700f))
        val zout = EaseInOutCubic.transform(phase(t, 6_400f, 7_000f))
        val k = zin * (1 - zout)
        var fy = lerp(sy(262f), sy(454f), toHand)
        var s = lerp(zGroup, zHand, toHand)
        fy = lerp(fy, sy(236f), toList)
        s = lerp(s, zList, toList)
        c.save()
        camera(c, screen.centerX(), fy, 1 + (s - 1) * k, k)
        drawPhone(c)
        clipScreen(c)
        if (toCalls < 1f) settingsPage(c, t)
        if (toCalls > 0f) {
            fill.color = ColorUtils.setAlphaComponent(col.background, (255 * toCalls).toInt())
            c.drawRect(screen, fill)
            callsPage(c, t, toCalls)
        }
        drawStatusBar(c, clock, col.onSurface)
        drawTouch(c, sx(272f), sy(rowY[1] + 44f), phase(t, 1_200f, 1_650f), 26 * su)
        drawTouch(c, sx(272f), sy(rowY[1] + 72f), phase(t, 1_800f, 2_250f), 26 * su)
        drawTouch(c, sx(272f), sy(rowY[2] + 44f), phase(t, 2_400f, 2_850f), 26 * su)
        drawTouch(c, sx(272f), sy(454f), phase(t, 3_550f, 4_000f), 26 * su)
        drawLoopFade(c, t, col.background)
        c.restore()
        c.restore()
    }

    private fun settingsPage(c: Canvas, t: Float) {
        drawArrowBack(c, sx(30f), sy(86f), col.onSurface)
        drawStart(c, pageShown, 54f, 92f, col.onSurface, medium)
        drawStart(c, autoShown, 28f, 128f, col.primary, medium)
        picks[2] = phase(t, 1_350f, 1_550f)
        picks[3] = phase(t, 1_950f, 2_150f)
        picks[4] = phase(t, 2_550f, 2_750f)
        for (i in 0 until 3) {
            val y = rowY[i]
            segment(c, y, rowH[i], radii[i])
            drawStart(c, titles[i], 32f, y + 24f, col.onSurface, medium)
            directionRow(c, y + 44f, true, inShown, picks[i * 2])
            if (i < 2) directionRow(c, y + 72f, false, outShown, picks[i * 2 + 1])
        }
        drawStart(c, handShown, 28f, 414f, col.primary, medium)
        segment(c, 426f, 56f, rAll)
        drawStart(c, floatingShown, 32f, 459f, col.onSurface, medium)
        drawSwitch(c, 252f, 443f, phase(t, 3_700f, 3_900f))
    }

    private fun directionRow(c: Canvas, cy: Float, incoming: Boolean, label: Label, on: Float) {
        stroke.color = ColorUtils.blendARGB(col.onSurfaceVariant, col.primary, on)
        stroke.strokeWidth = 1.6f * su
        val hx = if (incoming) 33f else 43f
        val hy = if (incoming) cy + 5f else cy - 5f
        val d = if (incoming) 1f else -1f
        c.drawLine(sx(76f - hx), sy(2 * cy - hy), sx(hx), sy(hy), stroke)
        c.drawLine(sx(hx), sy(hy), sx(hx), sy(hy - 6f * d), stroke)
        c.drawLine(sx(hx), sy(hy), sx(hx + 6f * d), sy(hy), stroke)
        drawStart(c, label, 56f, cy + 4f, col.onSurface)
        drawSwitch(c, 252f, cy - 11f, on)
    }

    private fun drawSwitch(c: Canvas, x: Float, y: Float, on: Float) {
        box(track, x, y, 40f, 22f)
        fill.color = ColorUtils.blendARGB(col.surfaceHighest, col.primary, on)
        c.drawRoundRect(track, 11 * su, 11 * su, fill)
        if (on < 1f) {
            stroke.color = ColorUtils.setAlphaComponent(col.outline, (255 * (1 - on)).toInt())
            stroke.strokeWidth = 2 * su
            c.drawRoundRect(track, 11 * su, 11 * su, stroke)
        }
        val cx = x + 11f + 18f * EaseInOutCubic.transform(on)
        val cy = y + 11f
        fill.color = ColorUtils.blendARGB(col.outline, col.onPrimary, on)
        c.drawCircle(sx(cx), sy(cy), 8f * su, fill)
        stroke.strokeWidth = 1.5f * su
        if (on < 1f) {
            stroke.color = ColorUtils.setAlphaComponent(col.surfaceHighest, (255 * (1 - on)).toInt())
            c.drawLine(sx(cx - 2.5f), sy(cy - 2.5f), sx(cx + 2.5f), sy(cy + 2.5f), stroke)
            c.drawLine(sx(cx - 2.5f), sy(cy + 2.5f), sx(cx + 2.5f), sy(cy - 2.5f), stroke)
        }
        if (on > 0f) {
            stroke.color = ColorUtils.setAlphaComponent(col.onPrimaryContainer, (255 * on).toInt())
            c.drawLine(sx(cx - 3.5f), sy(cy), sx(cx - 1f), sy(cy + 2.5f), stroke)
            c.drawLine(sx(cx - 1f), sy(cy + 2.5f), sx(cx + 3.5f), sy(cy - 2.5f), stroke)
        }
    }

    private fun segment(c: Canvas, y: Float, h: Float, radii: FloatArray) {
        box(rect, 16f, y, 288f, h)
        fill.color = col.surfaceHigh
        path.rewind()
        path.addRoundRect(rect, radii, Path.Direction.CW)
        c.drawPath(path, fill)
    }

    private fun callsPage(c: Canvas, t: Float, alpha: Float) {
        val a = (255 * alpha).toInt()
        drawCallsTop(c, a)
        drawDay(c, DAY_Y, a)
        val slide = EaseOutBack.transform(phase(t, 4_700f, 5_100f))
        val shift = EaseInOutCubic.transform(phase(t, 4_600f, 5_000f))
        rows.forEachIndexed { i, call ->
            val radii = if (i == 0) mixRadii(rowFirst, rowMid, shift) else rowLast
            drawCallRow(c, ROWS_TOP + (i + shift) * ROW_STEP, call, rowWho[i], rowLine[i], radii, a)
        }
        if (slide > 0f) {
            c.save()
            c.translate(0f, (1 - slide) * -20 * su)
            drawCallRow(c, ROWS_TOP, live, liveWho, liveLine, rowFirst, (255 * min(1f, slide) * alpha).toInt(), col.tertiary)
            c.restore()
        }
    }
}

class LanguageDemo(context: Context, col: DemoColors) : Demo(context, col, 7_800L, 2_700f) {
    private val ui = AppLanguage.ui(context)
    private val settings = context.getString(R.string.settings_title)
    private val section = context.getString(R.string.section_transcripts)
    private val language = context.getString(R.string.language_packs)
    private val download = context.getString(R.string.pack_download_short)
    private val delete = context.getString(R.string.pack_delete)
    private val packs = arrayOf(SpeechPack.ENGLISH, SpeechPack.SPANISH, SpeechPack.GERMAN, SpeechPack.HEBREW)
    private val titles = packs.map { packTitle(context, it) }.toTypedArray()
    private val sizes = packs.map { context.getString(R.string.pack_size, formatBytes(it.bytes())) }.toTypedArray()
    private val installed = packs.map { context.getString(R.string.pack_installed, formatBytes(it.bytes())) }.toTypedArray()
    private val other = context.getString(R.string.language_other)
    private val infoTitle = SpeechPack.languages().let { context.resources.getQuantityString(R.plurals.languages_title, it, it) }
    private val names = listOf(
        SpeechPack.ARABIC, SpeechPack.CHINESE, SpeechPack.DUTCH, SpeechPack.ENGLISH, SpeechPack.FRENCH, SpeechPack.GERMAN, SpeechPack.HEBREW, SpeechPack.HINDI,
        SpeechPack.INDONESIAN, SpeechPack.ITALIAN, SpeechPack.JAPANESE, SpeechPack.KOREAN, SpeechPack.PORTUGUESE, SpeechPack.RUSSIAN, SpeechPack.SPANISH, SpeechPack.TURKISH,
    ).map { packTitle(context, it) }.sortedWith(Collator.getInstance(ui)).toTypedArray()
    private val shown = Array(4) { Label("", 0f) }
    private val sizesShown = Array(4) { Label("", 0f) }
    private val installedShown = Array(4) { Label("", 0f) }
    private val namesShown = Array(names.size) { Label("", 0f) }
    private var settingsShown = Label("", 0f)
    private var sectionShown = Label("", 0f)
    private var languageShown = Label("", 0f)
    private var downloadShown = Label("", 0f)
    private var deleteShown = Label("", 0f)
    private var infoTitleShown = Label("", 0f)
    private var otherShown = Label("", 0f)
    private var countShown = Label("", 0f)
    private val clock = clockText(context, 10, 45)
    private var zf = 1f
    private var zInfo = 1f

    override fun layoutScene() {
        settingsShown = fit(settings, 28f, medium, 280f)
        sectionShown = fit(section, 12f, medium, 270f)
        languageShown = fit(language, 14f, medium, 256f)
        downloadShown = fit(download, 12.5f, medium, 110f)
        deleteShown = fit(delete, 12.5f, medium, 110f)
        val button = max(widthOf(downloadShown.text, downloadShown.size, medium), widthOf(deleteShown.text, deleteShown.size, medium))
        for (i in titles.indices) {
            shown[i] = fit(titles[i], 14f, regular, 292f - 64f - button - 12f)
            sizesShown[i] = fit(sizes[i], 11f, regular, 292f - 64f - button - 8f)
            installedShown[i] = fit(installed[i], 11f, regular, 292f - 64f - button - 8f)
        }
        infoTitleShown = fit(infoTitle, 17f, medium, 228f)
        otherShown = fit(other, 14f, medium, 256f)
        countShown = fit(infoTitle, 11f, regular, 256f)
        for (i in names.indices) namesShown[i] = fit(names[i], 12.5f, regular, 118f)
        zf = min(zoomFor(300 * su, 300 * su), 1.6f)
        zInfo = min(zoomFor(272 * su, 260 * su), 1.7f)
    }

    override fun drawScene(c: Canvas, t: Float) {
        val zin = EaseInOutCubic.transform(phase(t, 400f, 1_000f))
        val info = EaseInOutCubic.transform(phase(t, 4_200f, 4_600f)) * (1 - EaseInOutCubic.transform(phase(t, 5_800f, 6_200f)))
        val zout = EaseInOutCubic.transform(phase(t, 6_400f, 7_000f))
        val k = zin * (1 - zout)
        val s = lerp(zf, zInfo, info)
        c.save()
        camera(c, screen.centerX(), lerp(sy(312f), sy(300f), info), 1 + (s - 1) * k, k)
        drawPhone(c)
        clipScreen(c)
        drawStatusBar(c, clock, col.onSurface)
        drawStart(c, settingsShown, 20f, 92f, col.onSurface, medium)
        drawStart(c, sectionShown, 24f, 128f, col.primary, medium)
        roundBox(c, 16f, 140f, 288f, 330f, 22f, col.surfaceLow)
        drawStart(c, languageShown, 32f, 168f, col.onSurface, medium)

        val move = phase(t, 1_500f, 1_750f)
        val progress = EaseInOutCubic.transform(phase(t, 1_700f, 3_400f))
        val doneHebrew = t >= 3_450f
        for (i in packs.indices) {
            val yc = 196f + i * 54f
            val on = when (i) { 0 -> 1 - move; 3 -> move; else -> 0f }
            drawRadio(c, sx(42f), sy(yc), on)
            drawStart(c, shown[i], 64f, yc - 3f, col.onSurface)
            when {
                i == 0 -> {
                    drawStart(c, installedShown[0], 64f, yc + 14f, col.onSurfaceVariant)
                    drawEnd(c, deleteShown, 292f, yc + 4f, col.primary, medium)
                }
                i == 3 && t >= 1_650f && !doneHebrew -> {
                    box(rect, 64f, yc + 9f, 160f, 4f)
                    fill.color = ColorUtils.setAlphaComponent(col.primary, 0x40)
                    c.drawRoundRect(rect, 2 * su, 2 * su, fill)
                    box(rect, 64f, yc + 9f, 160f * progress, 4f)
                    fill.color = col.primary
                    c.drawRoundRect(rect, 2 * su, 2 * su, fill)
                }
                i == 3 && doneHebrew -> {
                    drawStart(c, installedShown[3], 64f, yc + 14f, col.onSurfaceVariant)
                    drawEnd(c, deleteShown, 292f, yc + 4f, col.primary, medium)
                }
                else -> {
                    drawStart(c, sizesShown[i], 64f, yc + 14f, col.onSurfaceVariant)
                    drawEnd(c, downloadShown, 292f, yc + 4f, col.primary, medium)
                }
            }
        }
        drawStart(c, otherShown, 32f, 196f + 4 * 54f - 3f, col.onSurface, medium)
        drawStart(c, countShown, 32f, 196f + 4 * 54f + 14f, col.onSurfaceVariant)
        drawTouch(c, sx(268f), sy(196f + 3 * 54f + 4f), phase(t, 1_350f, 1_850f), 30 * su)
        drawTouch(c, sx(120f), sy(196f + 4 * 54f + 2f), phase(t, 3_950f, 4_450f), 26 * su)
        infoDialog(c, t)
        drawLoopFade(c, t, col.background)
        c.restore()
        c.restore()
    }

    private fun infoDialog(c: Canvas, t: Float) {
        val a = EaseOutCubic.transform(phase(t, 4_200f, 4_500f)) * (1 - EaseInCubic.transform(phase(t, 5_800f, 6_100f)))
        if (a <= 0f) return
        fill.color = ColorUtils.setAlphaComponent(Color.BLACK, (100 * a).toInt())
        c.drawRect(screen, fill)
        val al = (255 * a).toInt()
        c.save()
        val sc = 0.9f + 0.1f * EaseOutBack.transform(phase(t, 4_200f, 4_550f))
        c.scale(sc, sc, screen.centerX(), sy(300f))
        box(rect, 24f, 170f, 272f, 260f)
        fill.color = ColorUtils.setAlphaComponent(col.surfaceHighest, al)
        c.drawRoundRect(rect, 26 * su, 26 * su, fill)
        drawStart(c, infoTitleShown, 46f, 206f, ColorUtils.setAlphaComponent(col.onSurface, al), medium)
        for (i in names.indices) {
            val colX = if (i % 2 == 0) 46f else 172f
            val y = 236f + (i / 2) * 22f
            drawStart(c, namesShown[i], colX, y, ColorUtils.setAlphaComponent(col.onSurface, al))
        }
        c.restore()
    }
}
