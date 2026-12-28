package app.shizutalk.access

import android.content.Context
import app.shizutalk.data.Settings
import app.shizutalk.shell.ICaptureService
import app.shizutalk.shizuku.ShizukuLink
import app.shizutalk.wireless.QuietStart
import app.shizutalk.wireless.WirelessLink
import java.util.concurrent.CopyOnWriteArraySet

enum class AccessWay { SHIZUKU, BUILT_IN }

enum class AccessStatus {
    NOT_INSTALLED,

    NOT_PAIRED,

    NOT_RUNNING,

    TOO_OLD,

    NO_PERMISSION,

    READY,
}

object Access {
    private const val WAY = "way"
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("access", Context.MODE_PRIVATE)

    fun picked(context: Context): AccessWay? {
        val stored = prefs(context).getString(WAY, null)?.let { name -> AccessWay.entries.find { it.name == name } }
        return stored ?: AccessWay.SHIZUKU.takeIf { ShizukuLink.isInstalled(context) }
    }

    fun way(context: Context): AccessWay = picked(context) ?: AccessWay.SHIZUKU

    fun pick(context: Context, way: AccessWay): Boolean {
        val before = way(context)
        if (before != way && Settings.get(context).activeCallId != null) return false
        prefs(context).edit().putString(WAY, way.name).apply()
        if (before != way) {
            when (before) {
                AccessWay.SHIZUKU -> ShizukuLink.shutdown(context)
                AccessWay.BUILT_IN -> WirelessLink.shutdown(context)
            }
            nudge(context)
            if (way == AccessWay.BUILT_IN) QuietStart.arm(context)
        }
        changed()
        return true
    }

    fun install(context: Context) {
        ShizukuLink.listen(::changed)
        WirelessLink.tidy(context.applicationContext)
    }

    fun status(context: Context): AccessStatus = when (way(context)) {
        AccessWay.SHIZUKU -> ShizukuLink.status(context)
        AccessWay.BUILT_IN -> WirelessLink.status(context)
    }

    fun ready(context: Context): Boolean = runCatching { status(context) }.getOrNull() == AccessStatus.READY

    fun runningAs(context: Context): String? = when (way(context)) {
        AccessWay.SHIZUKU -> ShizukuLink.runningAs()
        AccessWay.BUILT_IN -> WirelessLink.runningAs()
    }

    fun nudge(context: Context) {
        if (way(context) == AccessWay.SHIZUKU) ShizukuLink.nudge(context)
    }

    suspend fun await(context: Context, timeoutMs: Long): Boolean = when (way(context)) {
        AccessWay.SHIZUKU -> ShizukuLink.awaitBinder(timeoutMs, context)
        AccessWay.BUILT_IN -> WirelessLink.await(timeoutMs)
    }

    suspend fun capture(context: Context, timeoutMs: Long = 8_000): ICaptureService = when (way(context)) {
        AccessWay.SHIZUKU -> ShizukuLink.capture(context, timeoutMs)
        AccessWay.BUILT_IN -> WirelessLink.capture(timeoutMs)
    }

    fun refresh(context: Context) {
        if (way(context) == AccessWay.BUILT_IN) WirelessLink.refresh(context)
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    internal fun changed() = listeners.forEach { it() }
}
