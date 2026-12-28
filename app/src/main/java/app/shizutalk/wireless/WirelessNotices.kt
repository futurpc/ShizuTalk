package app.shizutalk.wireless

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import app.shizutalk.MainActivity
import app.shizutalk.R

object WirelessNotices {
    const val ID = 8
    private const val RESULT_ID = 9
    private const val CHANNEL = "pairing"
    private const val CODE_REQUEST = 81
    private const val STOP_REQUEST = 82
    private const val PAIR_REQUEST = 83
    private const val START_REQUEST = 84
    private const val SETUP_REQUEST = 85
    private const val DONE_MS = 10_000L

    private fun builder(context: Context, title: String, text: String): Notification.Builder {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_pairing), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
        )
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
    }

    fun waiting(context: Context, text: String): Notification =
        builder(context, context.getString(R.string.pairing_open_title), text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(stop(context))
            .build()

    fun enterCode(context: Context, wrongBefore: Boolean): Notification {
        val input = RemoteInput.Builder(WirelessService.CODE).setLabel(context.getString(R.string.pairing_code_label)).build()
        val reply = PendingIntent.getForegroundService(
            context, CODE_REQUEST, WirelessService.codeIntent(context), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = context.getString(if (wrongBefore) R.string.pairing_enter_again else R.string.pairing_enter_text)
        return builder(context, context.getString(R.string.pairing_enter_title), text)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.pairing_enter_action), reply).addRemoteInput(input).build())
            .addAction(stop(context))
            .build()
    }

    fun working(context: Context): Notification =
        builder(context, context.getString(R.string.built_in_starting), context.getString(R.string.built_in_starting_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()

    fun started(context: Context): Notification =
        builder(context, context.getString(R.string.built_in_started), context.getString(R.string.built_in_started_text))
            .setAutoCancel(true)
            .setTimeoutAfter(DONE_MS)
            .setContentIntent(openSetup(context))
            .build()

    fun failed(context: Context, outcome: WirelessStart.Outcome): Notification {
        val again = if (outcome == WirelessStart.Outcome.NOT_PAIRED) pairAgain(context) else start(context)
        return builder(context, context.getString(R.string.built_in_failed), context.getString(reason(outcome)))
            .setAutoCancel(true)
            .setContentIntent(openSetup(context))
            .addAction(again)
            .build()
    }

    fun expired(context: Context): Notification =
        builder(context, context.getString(R.string.pairing_expired_title), context.getString(R.string.pairing_expired_text))
            .setAutoCancel(true)
            .setContentIntent(openSetup(context))
            .addAction(pairAgain(context))
            .build()

    fun reason(outcome: WirelessStart.Outcome): Int = when (outcome) {
        WirelessStart.Outcome.NOT_PAIRED -> R.string.built_in_not_paired
        WirelessStart.Outcome.NO_WIFI -> R.string.built_in_no_wifi
        WirelessStart.Outcome.SWITCHED_OFF -> R.string.built_in_switched_off
        WirelessStart.Outcome.NEARBY_DENIED -> R.string.built_in_nearby
        WirelessStart.Outcome.NOT_FOUND -> R.string.built_in_not_found
        WirelessStart.Outcome.FAILED, WirelessStart.Outcome.STARTED -> R.string.built_in_not_started
    }

    fun start(context: Context): Notification.Action = action(context, R.string.built_in_start, START_REQUEST, WirelessService.startIntent(context))

    private fun pairAgain(context: Context) = action(context, R.string.pairing_again, PAIR_REQUEST, WirelessService.pairIntent(context))

    private fun stop(context: Context) = action(context, R.string.cancel, STOP_REQUEST, WirelessService.cancelIntent(context))

    private fun action(context: Context, label: Int, request: Int, intent: Intent): Notification.Action {
        val pending = PendingIntent.getForegroundService(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(null as Icon?, context.getString(label), pending).build()
    }

    fun openSetup(context: Context): PendingIntent = PendingIntent.getActivity(
        context, SETUP_REQUEST,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_SETUP, true),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun show(context: Context, notification: Notification) = post(context, ID, notification)

    fun showResult(context: Context, notification: Notification) = post(context, RESULT_ID, notification)

    fun cancelResult(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(RESULT_ID) }
    }

    private fun post(context: Context, id: Int, notification: Notification) {
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, notification) }
    }
}
