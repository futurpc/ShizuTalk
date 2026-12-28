package app.shizutalk.widget

import android.content.Context
import android.text.format.DateUtils
import android.view.View
import androidx.core.text.layoutDirection
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Direction
import app.shizutalk.data.Settings
import app.shizutalk.data.ThemeMode
import app.shizutalk.security.AppLock
import app.shizutalk.ui.AppLanguage
import app.shizutalk.ui.dayLabel
import app.shizutalk.ui.formatDuration
import app.shizutalk.ui.formatTime
import app.shizutalk.ui.isolate

data class WidgetLook(val theme: ThemeMode, val dynamic: Boolean, val accent: Int, val language: String, val rtl: Boolean, val mirrored: Boolean)

data class WidgetState(val content: WidgetContent, val look: WidgetLook) {
    companion object {
        fun now(context: Context): WidgetState {
            CallStore.init(context)
            val content = WidgetCalls.content(CallStore.calls.value, AppLock.get(context).enabled) { row(context, it) }
            return WidgetState(content, look(context))
        }

        fun sample(context: Context): WidgetState {
            val now = System.currentTimeMillis()
            fun call(id: String, name: Int, direction: Direction, minutesAgo: Long, seconds: Long) = WidgetCall(
                id, isolate(context.getString(name)), direction,
                details(AppLanguage.isRtl(context), formatTime(context, now - minutesAgo * 60_000), formatDuration(seconds * 1000)), canPlay = true,
            )
            val calls = listOf(
                call("1", R.string.onb_demo_name, Direction.INCOMING, 12, 154),
                call("2", R.string.onb_demo_contact, Direction.OUTGOING, 47, 48),
                call("3", R.string.onb_demo_unknown_number, Direction.INCOMING, 95, 312),
            )
            return WidgetState(WidgetContent.Calls(calls), look(context))
        }

        private fun look(context: Context): WidgetLook {
            val settings = Settings.get(context)
            val rtl = AppLanguage.isRtl(context)
            return WidgetLook(
                theme = settings.themeMode,
                dynamic = settings.dynamicColor,
                accent = context.getColor(android.R.color.system_accent1_600),
                language = AppLanguage.ui(context).toLanguageTag(),
                rtl = rtl,
                mirrored = rtl != phoneRtl(context),
            )
        }

        private fun phoneRtl(context: Context): Boolean =
            AppLanguage.phoneLocales(context).firstOrNull()?.layoutDirection == View.LAYOUT_DIRECTION_RTL

        private fun row(context: Context, call: CallRecord): WidgetCall {
            val at = if (DateUtils.isToday(call.startedAt)) formatTime(context, call.startedAt) else dayLabel(context, call.startedAt)
            val length = if (call.error != null) context.getString(R.string.row_failed) else formatDuration(call.durationMs)
            val app = call.appName?.takeUnless { call.titledByApp }?.let(::isolate)
            return WidgetCall(
                id = call.id,
                title = isolate(call.title),
                direction = call.direction,
                details = details(AppLanguage.isRtl(context), at, length, app),
                canPlay = WidgetCalls.canPlay(call) { CallStore.audio(it).length() },
            )
        }

        private fun details(rtl: Boolean, vararg parts: String?): String =
            parts.filterNotNull().joinToString(" · ", prefix = if (rtl) "\u2067" else "\u2066", postfix = "\u2069")
    }
}
