package app.shizutalk.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import app.shizutalk.MainActivity
import app.shizutalk.R
import app.shizutalk.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow

object UpdateNotice {
    const val CHANNEL = "updates"
    const val EXTRA_UPDATE = "showUpdate"
    private const val NOTIFICATION_ID = 7301
    private const val JOB_ID = 7302
    private const val DAY = 24 * 3600_000L
    private const val FLEX = 6 * 3600_000L

    val requested = MutableStateFlow(false)

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun schedule(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (!Settings.get(context).autoUpdateCheck) {
            js.cancel(JOB_ID)
            return
        }
        if (js.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(DAY, FLEX)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(job) }
    }

    fun shouldNotify(settings: Settings, version: String): Boolean =
        settings.autoUpdateCheck && settings.notifyUpdate && version != settings.skippedVersion && version != settings.notifiedUpdate

    fun show(context: Context, release: Updates.Release) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_UPDATE, true)
        val pi = PendingIntent.getActivity(context, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val lines = release.notes.joinToString("\n") { "• $it" }
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(context.getString(R.string.update_available, release.version))
            .setContentText(release.notes.firstOrNull() ?: context.getString(R.string.update_notice_tap))
            .setStyle(Notification.BigTextStyle().bigText(lines.ifEmpty { context.getString(R.string.update_notice_tap) }))
            .setContentIntent(pi)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.update_notice_see), pi).build())
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        nm.notify(NOTIFICATION_ID, n)
        Settings.get(context).notifiedUpdate = release.version
    }

    fun clear(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }
}
