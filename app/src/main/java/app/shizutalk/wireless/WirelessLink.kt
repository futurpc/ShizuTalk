package app.shizutalk.wireless

import android.content.Context
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessWay
import app.shizutalk.access.installedBuild
import app.shizutalk.data.Settings
import app.shizutalk.shell.CaptureHost
import app.shizutalk.shell.ICaptureService
import app.shizutalk.work.ShizukuWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

object WirelessLink {
    private const val ANSWER_MS = 3_000L
    private const val LAUNCH_MS = 10_000L

    private class Running(val service: ICaptureService, val build: Int) {
        val alive: Boolean get() = service.asBinder().pingBinder()
    }

    private val running = MutableStateFlow<Running?>(null)
    private val renewing = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun live(): Running? = running.value?.takeIf { it.alive }

    fun status(context: Context): AccessStatus = when {
        live() != null -> AccessStatus.READY
        !WirelessPrefs.get(context).paired -> AccessStatus.NOT_PAIRED
        else -> AccessStatus.NOT_RUNNING
    }

    fun runningAs(): String? = if (live() != null) "adb" else null

    suspend fun await(timeoutMs: Long = ANSWER_MS): Boolean {
        if (live() != null) return true
        return withTimeoutOrNull(timeoutMs) { running.first { it?.alive == true } } != null
    }

    suspend fun capture(timeoutMs: Long): ICaptureService {
        live()?.let { return it.service }
        await(timeoutMs.coerceAtMost(ANSWER_MS))
        return live()?.service ?: throw IllegalStateException("The recording service is not running")
    }

    @Synchronized
    internal fun accept(context: Context, token: String?, extras: Bundle?): Boolean {
        val prefs = WirelessPrefs.get(context)
        val binder = extras?.getBinder(Handover.BINDER) ?: return false
        if (Access.way(context) != AccessWay.BUILT_IN || !Handover.known(prefs.tokens, token)) return false
        val current = live()
        if (current?.service?.asBinder() == binder) return true
        val incoming = Handover.Offer(extras.getInt(Handover.BUILD), extras.getBoolean(Handover.RECORDING))
        val offer = current?.let { now -> Handover.Offer(now.build, runCatching { now.service.isRecording }.getOrDefault(false)) }
        if (!Handover.takes(offer, incoming, installedBuild(context))) return false
        if (current != null && !runCatching { current.service.retire() }.getOrDefault(true)) return false
        val next = Running(ICaptureService.Stub.asInterface(binder), incoming.build)
        val linked = runCatching { binder.linkToDeath(IBinder.DeathRecipient { lost(context, next) }, 0) }.isSuccess
        if (!linked) return false
        running.value = next
        prefs.paired = true
        Access.changed()
        ShizukuWatch.refresh(context)
        if (incoming.recording && Settings.get(context).activeCallId == null) {
            scope.launch { runCatching { next.service.stop() } }
        } else {
            renewSoon(context)
        }
        return true
    }

    private fun lost(context: Context, gone: Running) {
        if (!running.compareAndSet(gone, null)) return
        Access.changed()
        QuietStart.lost(context)
        ShizukuWatch.refresh(context)
    }

    fun refresh(context: Context) {
        scope.launch {
            val up = await()
            runCatching { WirelessStart.tidy(context) }
            if (up) runCatching { renew(context) } else QuietStart.arm(context)
        }
    }

    fun tidy(context: Context) {
        if (!WirelessPrefs.get(context).turnedWirelessOn) return
        scope.launch {
            await()
            runCatching { WirelessStart.tidy(context) }
        }
    }

    private fun renewSoon(context: Context) {
        scope.launch { runCatching { renew(context) } }
    }

    private suspend fun renew(context: Context) = renewing.withLock {
        val old = live() ?: return@withLock
        val wanted = installedBuild(context)
        val settings = Settings.get(context)
        if (old.build == wanted || settings.activeCallId != null || settings.inCall || old.service.isRecording) return@withLock
        old.service.relaunch(newToken(context))
        withTimeoutOrNull(LAUNCH_MS) { running.first { it?.build == wanted } }
    }

    private fun newToken(context: Context): String {
        val prefs = WirelessPrefs.get(context)
        return Handover.newToken().also { prefs.tokens = Handover.remember(prefs.tokens, it) }
    }

    internal suspend fun launchThrough(context: Context, shell: (command: String, input: String) -> String): Boolean {
        shell(Handover.command(Process.myUid(), context.applicationInfo.sourceDir, CaptureHost::class.java.name), newToken(context) + "\n")
        return withTimeoutOrNull(LAUNCH_MS) { running.first { it?.alive == true } } != null
    }

    fun shutdown(context: Context) {
        QuietStart.disarm(context)
        val service = live()?.service
        running.value = null
        WirelessPrefs.get(context).tokens = emptyList()
        AdbSwitches(context).giveBack()
        runCatching { service?.retire() }
    }
}
