package app.shizutalk.drive

import android.app.job.JobParameters
import android.app.job.JobService
import app.shizutalk.data.CallStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class DriveJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stops = ConcurrentHashMap<Int, AtomicBoolean>()

    override fun onStartJob(params: JobParameters): Boolean {
        CallStore.init(this)
        val stop = AtomicBoolean(false)
        stops[params.jobId] = stop
        scope.launch {
            val again = runCatching { DriveSync.runJob(this@DriveJob, params.jobId) { stop.get() } }.getOrDefault(true)
            if (stops.remove(params.jobId, stop) && !stop.get()) jobFinished(params, again)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stops.remove(params.jobId)?.set(true)
        return true
    }

    override fun onDestroy() {
        stops.values.forEach { it.set(true) }
        scope.cancel()
        super.onDestroy()
    }
}
