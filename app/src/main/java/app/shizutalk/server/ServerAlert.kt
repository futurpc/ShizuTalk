package app.shizutalk.server

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.shizutalk.MainActivity
import app.shizutalk.R
import app.shizutalk.data.Settings
import app.shizutalk.ui.settings.SettingsPage
import app.shizutalk.work.Notifications

object ServerAlert {
    private const val ID = 7702
    private const val DAY = 24 * 3600_000L

    internal fun due(problem: ServerProblem, since: Long, shownAt: Long, now: Long): Boolean {
        if (problem == ServerProblem.NETWORK && now - since < DAY) return false
        return shownAt < since || now - shownAt >= DAY
    }

    fun update(context: Context) {
        val prefs = ServerPrefs.get(context)
        val problem = prefs.problem ?: return cancel(context)
        val now = System.currentTimeMillis()
        if (!Settings.get(context).notifyProblems || !due(problem, prefs.problemSince, prefs.alertedAt, now)) return
        val text = context.getString(
            when (problem) {
                ServerProblem.KEY -> R.string.server_alert_key
                ServerProblem.NETWORK -> R.string.server_alert_network
                ServerProblem.REFUSED -> R.string.server_alert_refused
            },
        )
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_PAGE, SettingsPage.STORAGE.key)
        val n = Notification.Builder(context, Notifications.CHANNEL_PROBLEMS)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(context.getString(R.string.server_alert_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID, n) }
        prefs.alertedAt = now
    }

    fun cancel(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID) }
    }
}
