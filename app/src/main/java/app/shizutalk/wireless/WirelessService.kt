package app.shizutalk.wireless

import android.app.Notification
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import app.shizutalk.R
import app.shizutalk.work.ShizukuWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WirelessService : Service() {
    companion object {
        private const val ACTION_PAIR = "pair"
        private const val ACTION_CODE = "code"
        private const val ACTION_START = "start"
        private const val ACTION_CANCEL = "cancel"
        private const val EXTRA_IN_APP = "inApp"
        const val CODE = "code"

        fun pairIntent(context: Context): Intent = intent(context, ACTION_PAIR)
        fun codeIntent(context: Context): Intent = intent(context, ACTION_CODE)
        fun startIntent(context: Context): Intent = intent(context, ACTION_START)
        fun cancelIntent(context: Context): Intent = intent(context, ACTION_CANCEL)

        fun pair(context: Context) {
            context.startForegroundService(pairIntent(context))
        }

        fun start(context: Context) {
            context.startForegroundService(startIntent(context).putExtra(EXTRA_IN_APP, true))
        }

        private fun intent(context: Context, action: String) = Intent(context, WirelessService::class.java).setAction(action)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var search: Job? = null
    private var work: Job? = null
    private var port: Int? = null
    private var lastWrong = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        WirelessNotices.cancelResult(this)
        when (intent?.action) {
            ACTION_PAIR -> {
                lastWrong = false
                foreground(looking())
                look()
            }
            ACTION_CODE -> {
                foreground(WirelessNotices.working(this))
                enter(RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE))
            }
            ACTION_START -> {
                foreground(WirelessNotices.working(this))
                ShizukuWatch.hide(this)
                begin(inApp = intent.getBooleanExtra(EXTRA_IN_APP, false))
            }
            else -> {
                foreground(WirelessNotices.working(this))
                finish(null)
            }
        }
        return START_NOT_STICKY
    }

    private fun foreground(notification: Notification) =
        startForeground(WirelessNotices.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)

    private fun show(notification: Notification) = WirelessNotices.show(this, notification)

    private fun looking(): Notification = when {
        port != null -> WirelessNotices.enterCode(this, lastWrong)
        lastWrong -> WirelessNotices.waiting(this, getString(R.string.pairing_wrong_code))
        else -> WirelessNotices.waiting(this, getString(R.string.pairing_open_text))
    }

    private fun look() {
        if (search?.isActive == true) return
        port = null
        search = scope.launch {
            AdbPorts.watch(this@WirelessService, AdbPorts.PAIRING).distinctUntilChanged().collect {
                port = it
                if (work?.isActive != true) show(looking())
            }
        }
    }

    private fun enter(typed: CharSequence?) {
        if (work?.isActive == true) return
        val target = port
        val code = AdbPairing.Code.clean(typed)
        if (target == null || code == null) {
            lastWrong = target != null
            show(looking())
            look()
            return
        }
        work = scope.launch {
            val outcome = withContext(Dispatchers.IO) { AdbPairing.pair(target, code, AdbKey.get(this@WirelessService)) }
            if (outcome == AdbPairing.Outcome.PAIRED) {
                search?.cancel()
                WirelessPrefs.get(this@WirelessService).paired = true
                finish(WirelessStart.run(this@WirelessService))
            } else {
                lastWrong = outcome == AdbPairing.Outcome.WRONG_CODE
                search?.cancel()
                work = null
                look()
                show(looking())
            }
        }
    }

    private fun begin(inApp: Boolean) {
        if (work?.isActive == true) return
        work = scope.launch {
            val outcome = WirelessStart.run(this@WirelessService)
            finish(outcome.takeUnless { inApp })
        }
    }

    private fun finish(outcome: WirelessStart.Outcome?) {
        search?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (outcome == WirelessStart.Outcome.STARTED) WirelessNotices.showResult(this, WirelessNotices.started(this))
        if (outcome != null && outcome != WirelessStart.Outcome.STARTED) WirelessNotices.showResult(this, WirelessNotices.failed(this, outcome))
        stopSelf()
    }

    override fun onTimeout(startId: Int) = expire()

    override fun onTimeout(startId: Int, fgsType: Int) = expire()

    private fun expire() {
        search?.cancel()
        work?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (!WirelessPrefs.get(this).paired) WirelessNotices.showResult(this, WirelessNotices.expired(this))
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
