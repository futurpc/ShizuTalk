package app.shizutalk.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.shizutalk.data.Settings
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessWay
import app.shizutalk.calls.AppCalls
import app.shizutalk.wireless.QuietStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

object ShizukuWatch {
    const val ACTION_CHECK = "app.shizutalk.action.SHIZUKU_CHECK"
    private const val BOOT_DELAY_MS = 90_000L
    private const val RECHECK_MS = 60_000L
    private const val RECHECK_REQUEST = 1

    fun install(context: Context) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { refresh(app) }
            Shizuku.addBinderDeadListener { main.postDelayed({ refresh(app) }, 1_500) }
            Shizuku.addRequestPermissionResultListener { _, _ -> refresh(app) }
        }
    }

    fun refresh(context: Context) {
        val status = current(context)
        if (status != AccessStatus.NOT_RUNNING) return show(context, status)
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            Access.await(app, 2_000)
            show(app, current(app))
        }
    }

    private fun current(context: Context): AccessStatus =
        runCatching { Access.status(context) }.getOrDefault(AccessStatus.NOT_RUNNING)

    suspend fun check(context: Context) {
        Access.await(context, 3_000)
        show(context, current(context))
    }

    fun checkSoon(context: Context) {
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            withTimeoutOrNull(5_000) { check(app) }
            QuietStart.arm(app)
        }
    }

    fun show(context: Context, status: AccessStatus) {
        val settings = Settings.get(context)
        if (status == AccessStatus.READY) AppCalls.watch(context)
        if (status == AccessStatus.READY || !settings.notifyShizuku || !settings.disclaimerAccepted) {
            Notifications.cancelAccess(context)
        } else {
            Notifications.access(context, status)
            if (Access.way(context) == AccessWay.SHIZUKU) schedule(context, RECHECK_MS, RECHECK_REQUEST)
        }
    }

    fun hide(context: Context) = Notifications.cancelAccess(context)

    fun scheduleAfterBoot(context: Context) {
        QuietStart.arm(context)
        schedule(context, BOOT_DELAY_MS, 0)
    }

    private fun schedule(context: Context, delayMs: Long, request: Int) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, request, Intent(context, ShizukuCheckReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching { alarms.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delayMs, pending) }
    }
}

class ShizukuCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ShizukuWatch.scheduleAfterBoot(context)
            ShizukuWatch.ACTION_CHECK -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.Default).launch {
                    try {
                        withTimeoutOrNull(8_000) { ShizukuWatch.check(context) }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
