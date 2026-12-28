package app.shizutalk.search

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import app.shizutalk.data.CallStore
import app.shizutalk.work.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class PrepareService : Service() {
    companion object {
        private const val TAG = "ShizuTalkSearch"
        private const val NOTIFY_EVERY_MS = 700L
        private const val AWAKE_MS = 60 * 60_000L

        fun start(context: Context): Boolean = runCatching {
            context.startForegroundService(Intent(context, PrepareService::class.java))
        }.onFailure { Log.w(TAG, "preparing in the background instead: ${it.javaClass.simpleName}") }.isSuccess
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ShizuTalk:prepare").apply { setReferenceCounted(false) }
    }
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!goForeground(AiSearch.progress.value)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        CallStore.init(this)
        if (work?.isActive != true) {
            work = scope.launch {
                val updates = launch {
                    AiSearch.progress.filterNotNull().conflate().collect {
                        goForeground(it)
                        delay(NOTIFY_EVERY_MS)
                    }
                }
                try {
                    AiSearch.runService { step ->
                        awake.acquire(AWAKE_MS)
                        try {
                            step()
                        } finally {
                            awake.release()
                        }
                    }
                } finally {
                    updates.cancel()
                }
            }
        }
        work?.invokeOnCompletion { stopSelf(startId) }
        return START_NOT_STICKY
    }

    private fun goForeground(progress: AiSearch.Progress?): Boolean = runCatching {
        startForeground(Notifications.ID_PREPARE, Notifications.preparing(this, progress), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }.onFailure { Log.w(TAG, "no notification for preparing: ${it.javaClass.simpleName}") }.isSuccess

    override fun onDestroy() {
        scope.cancel()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }
}
