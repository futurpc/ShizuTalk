package app.shizutalk.widget

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.absolutePadding
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.shizutalk.R
import app.shizutalk.data.Direction
import app.shizutalk.data.ThemeMode
import app.shizutalk.ui.BrandColors
import app.shizutalk.work.Notifications

class CallsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CallsWidget()

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetClock.stop(context)
    }
}

class CallsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(LOW, TALL))
    override val previewSizeMode = SizeMode.Responsive(setOf(LOW, TALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = WidgetRefresh.load(context)
        WidgetClock.start(context)
        provideContent {
            val state by WidgetRefresh.state.collectAsState()
            CallsWidgetView(state ?: first)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sample = WidgetState.sample(context)
        provideContent { CallsWidgetView(sample) }
    }

    companion object {
        val LOW = DpSize(110.dp, 40.dp)
        val TALL = DpSize(110.dp, 150.dp)
    }
}

private val LocalLook = staticCompositionLocalOf<WidgetLook> { error("no look") }

@Composable
private fun CallsWidgetView(state: WidgetState) = key(state.look) {
    GlanceTheme(widgetColors(LocalContext.current, state.look)) {
        CompositionLocalProvider(LocalLook provides state.look) {
            Column(
                GlanceModifier.fillMaxSize().appWidgetBackground()
                    .background(GlanceTheme.colors.surface)
                    .cornerRadius(android.R.dimen.system_app_widget_background_radius),
            ) {
                if (LocalSize.current.height >= CallsWidget.TALL.height) Header()
                when (val content = state.content) {
                    WidgetContent.Locked -> Note(R.string.widget_locked, R.drawable.ic_widget_lock, GlanceModifier.defaultWeight())
                    WidgetContent.Empty -> Note(R.string.empty_title, null, GlanceModifier.defaultWeight())
                    is WidgetContent.Calls -> CallList(content.calls, GlanceModifier.defaultWeight())
                }
            }
        }
    }
}

@Composable
private fun startSide(): Alignment.Horizontal = if (LocalLook.current.mirrored) Alignment.End else Alignment.Start

@Composable
private fun SideRow(
    modifier: GlanceModifier,
    first: @Composable RowScope.() -> Unit,
    second: @Composable RowScope.() -> Unit,
    gap: Dp = 0.dp,
    align: Alignment.Horizontal = startSide(),
) {
    val mirrored = LocalLook.current.mirrored
    Row(modifier, horizontalAlignment = align, verticalAlignment = Alignment.CenterVertically) {
        if (mirrored) second() else first()
        if (gap > 0.dp) Spacer(GlanceModifier.width(gap))
        if (mirrored) first() else second()
    }
}

@Composable
private fun Header() {
    val context = LocalContext.current
    SideRow(
        GlanceModifier.fillMaxWidth().height(52.dp).padding(horizontal = 14.dp).clickable(actionStartActivity(Notifications.openIntent(context))),
        first = { Mark(R.drawable.ic_stat_shizutalk, 24.dp) },
        second = {
            Text(
                context.getString(R.string.app_name),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        },
        gap = 10.dp,
    )
}

@Composable
private fun Mark(icon: Int, size: Dp) = Image(
    ImageProvider(icon),
    contentDescription = null,
    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
    modifier = GlanceModifier.size(size),
)

@Composable
private fun Note(text: Int, icon: Int?, modifier: GlanceModifier) {
    val context = LocalContext.current
    SideRow(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(actionStartActivity(Notifications.openIntent(context))),
        first = { if (icon != null) Mark(icon, 20.dp) },
        second = {
            Text(
                context.getString(text),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                maxLines = 3,
            )
        },
        gap = if (icon != null) 10.dp else 0.dp,
        align = Alignment.CenterHorizontally,
    )
}

@Composable
private fun CallList(calls: List<WidgetCall>, modifier: GlanceModifier) {
    LazyColumn(modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        items(calls, { it.id.hashCode().toLong() }) { CallRow(it) }
    }
}

@Composable
private fun CallRow(call: WidgetCall) {
    val inset = if (LocalLook.current.rtl) GlanceModifier.absolutePadding(right = 10.dp) else GlanceModifier.absolutePadding(left = 10.dp)
    SideRow(
        inset.fillMaxWidth().height(60.dp).cornerRadius(20.dp)
            .clickable(actionStartActivity(Notifications.openIntent(LocalContext.current, call.id))),
        first = {
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = startSide()) {
                Text(
                    call.title,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                SideRow(
                    GlanceModifier,
                    first = { DirectionMark(call.direction) },
                    second = {
                        Text(
                            call.details,
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    },
                    gap = if (call.direction == Direction.UNKNOWN) 0.dp else 4.dp,
                )
            }
        },
        second = { if (call.canPlay) PlayButton(call) },
    )
}

@Composable
private fun PlayButton(call: WidgetCall) {
    val context = LocalContext.current
    val label = "${context.getString(R.string.play)}, ${call.title}"
    Box(
        GlanceModifier.size(48.dp).cornerRadius(24.dp).semantics { contentDescription = label }
            .clickable(actionStartActivity(Notifications.openIntent(context, call.id, play = true))),
        contentAlignment = Alignment.Center,
    ) {
        Box(GlanceModifier.size(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.primary), contentAlignment = Alignment.Center) {
            Image(
                ImageProvider(R.drawable.ic_widget_play),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                modifier = GlanceModifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun DirectionMark(direction: Direction) {
    val look = LocalLook.current
    val incoming = direction == Direction.INCOMING
    if (direction == Direction.UNKNOWN) return
    val light = BrandColors.lightCalls.let { if (incoming) it.incoming else it.outgoing }
    val dark = BrandColors.darkCalls.let { if (incoming) it.incoming else it.outgoing }
    Image(
        ImageProvider(if (incoming) R.drawable.ic_widget_incoming else R.drawable.ic_widget_outgoing),
        contentDescription = LocalContext.current.getString(if (incoming) R.string.direction_incoming else R.string.direction_outgoing),
        colorFilter = ColorFilter.tint(ColorProvider(day = look.pick(light, dark, night = false), night = look.pick(light, dark, night = true))),
        modifier = GlanceModifier.size(14.dp),
    )
}

private fun <T> WidgetLook.pick(light: T, dark: T, night: Boolean): T = when (theme) {
    ThemeMode.LIGHT -> light
    ThemeMode.DARK -> dark
    ThemeMode.SYSTEM -> if (night) dark else light
}

@Composable
private fun widgetColors(context: Context, look: WidgetLook): ColorProviders {
    if (look.dynamic && look.theme == ThemeMode.SYSTEM) return GlanceTheme.colors
    val light: ColorScheme = if (look.dynamic) dynamicLightColorScheme(context) else BrandColors.light
    val dark: ColorScheme = if (look.dynamic) dynamicDarkColorScheme(context) else BrandColors.dark
    return androidx.glance.material3.ColorProviders(
        light = look.pick(light, dark, night = false),
        dark = look.pick(light, dark, night = true),
    )
}
