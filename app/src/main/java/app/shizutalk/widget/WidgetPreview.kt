package app.shizutalk.widget

import android.content.Context
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
import app.shizutalk.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WidgetPreview {
    fun publish(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            val prefs = app.getSharedPreferences("widget", Context.MODE_PRIVATE)
            val look = WidgetState.sample(app).look
            val stamp = "${BuildConfig.VERSION_CODE} ${look.language} ${look.theme.key} ${look.dynamic}"
            if (prefs.getString("preview", null) == stamp) return@launch
            val result = runCatching { GlanceAppWidgetManager(app).setWidgetPreviews(CallsWidgetReceiver::class) }.getOrNull()
            if (result == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) prefs.edit().putString("preview", stamp).apply()
        }
    }
}
