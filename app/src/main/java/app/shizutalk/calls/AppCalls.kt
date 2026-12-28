package app.shizutalk.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import app.shizutalk.R
import app.shizutalk.access.Access
import app.shizutalk.data.Direction
import app.shizutalk.data.RuleDecision
import app.shizutalk.data.Settings
import app.shizutalk.shell.CallModeWatch
import app.shizutalk.work.CallService
import app.shizutalk.work.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

object AppCalls {
    private const val TAG = "AppCalls"
    private const val GUARD_MS = 5_000L
    private const val MISSES = 4
    private val turn = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var guard: Job? = null
    @Volatile private var starting = false

    fun watch(context: Context) {
        val app = context.applicationContext
        scope.launch {
            if (Settings.get(app).appCall) guard(app)
            if (Settings.get(app).activeCallId != null || !Access.ready(app)) return@launch
            runCatching { Access.capture(app).watchCalls() }.onFailure { Log.w(TAG, "app calls are not watched", it) }
        }
    }

    fun going(context: Context): Boolean {
        if (!Settings.get(context).appCall) return false
        guard(context.applicationContext)
        return true
    }

    private fun inAppCall(context: Context): Boolean =
        context.getSystemService(AudioManager::class.java)?.mode == AudioManager.MODE_IN_COMMUNICATION

    @Synchronized
    private fun guard(context: Context) {
        if (guard?.isActive == true) return
        guard = scope.launch {
            var over = 0
            while (Settings.get(context).appCall) {
                delay(GUARD_MS)
                if (!Settings.get(context).appCall) return@launch
                over = if (inAppCall(context)) 0 else over + 1
                if (over < MISSES) continue
                Log.i(TAG, "the call is over and nothing said so")
                end(context)
            }
        }
    }

    suspend fun begin(context: Context) = turn.withLock {
        val settings = Settings.get(context)
        if (!settings.disclaimerAccepted || taken(settings)) return@withLock
        val app = CallApps.identify(context)
        if (app == null || !CallApps.makesCalls(context, app.packageName) || taken(settings) || !inAppCall(context)) return@withLock
        val decision = CallDecision.decide(context, Direction.UNKNOWN, null, app)
        Log.i(TAG, "a call in ${app.packageName}: $decision")
        if (decision == RuleDecision.SKIP) return@withLock
        settings.callDirection = Direction.UNKNOWN
        settings.appCall = true
        guard(context)
        FloatingButton.show(context)
        if (decision == RuleDecision.OFFER) return@withLock Notifications.offerRecording(context, Direction.UNKNOWN, null)
        starting = true
        try {
            CallService.startRecording(context, Direction.UNKNOWN, null, discardable = true, appCall = true)
        } catch (e: Exception) {
            Recorder.start(context, Direction.UNKNOWN, null, discardable = true, appCall = true)?.let {
                Notifications.problem(context, context.getString(R.string.problem_not_recorded), it)
            }
        }
    }

    suspend fun end(context: Context) = turn.withLock {
        val settings = Settings.get(context)
        if (!settings.appCall) return@withLock
        settings.appCall = false
        val started = starting
        starting = false
        if (settings.lastPhoneState != "IDLE") return@withLock
        settings.callDirection = null
        Notifications.cancelOffer(context)
        FloatingButton.hide(context)
        if (settings.activeCallId == null && !started) return@withLock
        try {
            CallService.stopRecording(context)
        } catch (e: Exception) {
            Recorder.stop(context)
        }
    }

    private fun taken(settings: Settings): Boolean = settings.activeCallId != null || settings.lastPhoneState != "IDLE"
}

class AppCallReceiver : BroadcastReceiver() {
    private companion object {
        const val LIMIT_MS = 9_000L
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CallModeWatch.ACTION) return
        val app = context.applicationContext
        val on = intent.getBooleanExtra(CallModeWatch.ON, false)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(LIMIT_MS) { if (on) AppCalls.begin(app) else AppCalls.end(app) }
            } finally {
                pending.finish()
            }
        }
    }
}
