package app.shizutalk.update

import android.app.job.JobParameters
import android.app.job.JobService
import app.shizutalk.BuildConfig
import app.shizutalk.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val settings = Settings.get(this)
        if (!settings.autoUpdateCheck) return false
        running = scope.launch {
            val result = runCatching { Updates.latest() }
            val release = result.getOrNull()
            if (result.isSuccess) settings.lastUpdateCheck = System.currentTimeMillis()
            if (release != null) {
                if (Updates.newer(release.version, BuildConfig.VERSION_NAME)) {
                    Updates.offer(this@UpdateJob, release)
                    if (UpdateNotice.shouldNotify(settings, release.version)) UpdateNotice.show(this@UpdateJob, release)
                }
            }
            jobFinished(params, result.isFailure)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }
}
