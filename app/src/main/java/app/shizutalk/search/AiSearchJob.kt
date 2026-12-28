package app.shizutalk.search

import android.app.job.JobParameters
import android.app.job.JobService
import app.shizutalk.data.CallStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class AiSearchJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var stop = AtomicBoolean(false)

    override fun onStartJob(params: JobParameters): Boolean {
        CallStore.init(this)
        val mine = AtomicBoolean(false)
        stop = mine
        scope.launch {
            val done = AiSearch.runJob { mine.get() }
            if (!mine.get()) jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stop.set(true)
        return true
    }

    override fun onDestroy() {
        stop.set(true)
        scope.cancel()
        super.onDestroy()
    }
}
