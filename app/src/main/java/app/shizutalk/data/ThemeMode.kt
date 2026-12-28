package app.shizutalk.data

import android.app.UiModeManager
import android.content.Context

enum class ThemeMode(val key: String, val night: Int) {
    SYSTEM("system", UiModeManager.MODE_NIGHT_AUTO),
    LIGHT("light", UiModeManager.MODE_NIGHT_NO),
    DARK("dark", UiModeManager.MODE_NIGHT_YES);

    val forcesLight: Boolean get() = this == LIGHT

    fun apply(context: Context) {
        context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(night)
    }

    companion object {
        fun of(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM

        fun changesWindowTheme(from: ThemeMode, to: ThemeMode): Boolean = from.forcesLight != to.forcesLight
    }
}
