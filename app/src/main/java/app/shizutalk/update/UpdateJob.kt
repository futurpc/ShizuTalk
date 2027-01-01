package app.shizutalk.update

import android.app.ActivityManager
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Context
import android.util.Log
import app.shizutalk.BuildConfig
import app.shizutalk.data.Settings
import app.shizutalk.work.Jobs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UpdateJob : JobService() {
    companion object {
        fun idle(context: Context): Boolean {
            val settings = Settings.get(context)
            val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
            val open = process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            return !open && !settings.inCall && settings.activeCallId == null && Jobs.running.value.isEmpty()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val settings = Settings.get(this)
        if (!settings.autoUpdateCheck) return false
        running = scope.launch {
            val result = runCatching { Updates.latest() }
            val release = result.getOrNull()
            if (result.isSuccess) settings.lastUpdateCheck = System.currentTimeMillis()
            var later = false
            if (release != null && Updates.newer(release.version, BuildConfig.VERSION_NAME) && release.version != settings.skippedVersion) {
                val canInstall = packageManager.canRequestPackageInstalls()
                val installing = canInstall && idle(this@UpdateJob) &&
                    runCatching { Updates.installQuietly(this@UpdateJob, release) }
                        .onFailure { Log.w("ShizuTalkUpdate", "could not install ${release.version}", it) }.getOrDefault(false)
                later = canInstall && !installing && !idle(this@UpdateJob)
                if (!installing && !later) {
                    Updates.offer(this@UpdateJob, release)
                    if (UpdateNotice.shouldNotify(settings, release.version)) UpdateNotice.show(this@UpdateJob, release)
                }
            }
            jobFinished(params, result.isFailure || later)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }
}
