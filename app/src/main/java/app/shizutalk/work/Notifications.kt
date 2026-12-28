package app.shizutalk.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.shizutalk.data.CallStore
import android.graphics.drawable.Icon
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessText
import app.shizutalk.access.AccessWay
import app.shizutalk.shizuku.ShizukuLink
import app.shizutalk.wireless.WirelessNotices
import app.shizutalk.MainActivity
import app.shizutalk.security.AppLock
import app.shizutalk.R
import app.shizutalk.ui.PlayRequest
import app.shizutalk.calls.CallLogLookup
import app.shizutalk.data.Direction
import app.shizutalk.calls.CallDecision
import app.shizutalk.data.Caller
import app.shizutalk.data.Settings
import app.shizutalk.search.AiSearch

object Notifications {
    const val CHANNEL_ACTIVE = "active"
    const val CHANNEL_RESULTS = "results"
    const val CHANNEL_PROBLEMS = "problems"
    const val CHANNEL_SETUP = "setup"
    const val CHANNEL_OFFER = "offer"
    const val ID_SERVICE = 1
    private const val ID_OFFER = 3
    private const val ID_ACCESS = 4
    private const val ID_FLOATING = 5
    private const val ID_DRIVE = 6
    const val ID_PREPARE = 7
    private const val ID_RESULT_BASE = 1000

    @OptIn(UnstableApi::class)
    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ACTIVE, context.getString(R.string.channel_active), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_RESULTS, context.getString(R.string.channel_results), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_SETUP, context.getString(R.string.channel_setup), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_OFFER, context.getString(R.string.notify_offer), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            ),
        )
        nm.getNotificationChannel(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID)?.let {
            it.name = context.getString(R.string.playback_channel)
            nm.createNotificationChannel(it)
        }
    }

    fun openIntent(context: Context, callId: String? = null, play: Boolean = false): Intent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (callId != null) intent.putExtra(MainActivity.EXTRA_CALL_ID, callId)
        if (play) intent.putExtra(MainActivity.EXTRA_PLAY, PlayRequest.key(context))
        return intent
    }

    fun openApp(context: Context, callId: String? = null): PendingIntent {
        return PendingIntent.getActivity(
            context, callId?.hashCode() ?: 0, openIntent(context, callId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun active(context: Context, text: String, progress: Float? = null, stopAction: PendingIntent? = null): Notification {
        val b = Notification.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(context))
        if (progress != null) b.setProgress(100, (progress * 100).toInt(), false)
        if (stopAction != null) {
            b.addAction(Notification.Action.Builder(null, context.getString(R.string.action_stop_recording), stopAction).build())
        }
        return b.build()
    }

    fun preparing(context: Context, progress: AiSearch.Progress?): Notification {
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_AI_SEARCH)
        val title = progress?.let { context.resources.getQuantityString(R.plurals.ai_search_preparing, it.total, it.done, it.total) }
        return Notification.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(title ?: context.getString(R.string.notif_working))
            .setContentText(context.getString(R.string.ai_search_title))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, ((progress?.fraction ?: 0f) * 100).toInt(), progress == null)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(PendingIntent.getActivity(context, ID_PREPARE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
    }

    enum class Result { SAVED, TRANSCRIPT, SUMMARY }

    fun resultId(callId: String, kind: Result, onePerCall: Boolean): Int {
        val base = ID_RESULT_BASE + (callId.hashCode() and 0xffff) * 4
        return if (onePerCall) base else base + kind.ordinal + 1
    }

    fun result(context: Context, callId: String, title: String, text: String, kind: Result) {
        val settings = Settings.get(context)
        val allowed = when (kind) {
            Result.SAVED -> settings.notifySaved
            Result.TRANSCRIPT -> settings.notifyTranscript
            Result.SUMMARY -> settings.notifySummary
        }
        if (!allowed) return
        CallStore.init(context)
        if (CallStore.get(callId)?.deletedAt != null) return
        val one = settings.notifyOnePerCall
        val id = resultId(callId, kind, one)
        notify(context, id, resultNotification(context, callId, id, title, text, one))
    }

    private fun resultNotification(context: Context, callId: String, id: Int, title: String, text: String, quiet: Boolean): Notification {
        val b = Notification.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setOnlyAlertOnce(quiet)
            .setContentIntent(openApp(context, callId))
        b.addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.delete), ResultActionReceiver.delete(context, callId, id)).build())
        return b.build()
    }

    fun cancelResults(context: Context, callId: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        Result.entries.forEach { nm.cancel(resultId(callId, it, false)) }
        nm.cancel(resultId(callId, Result.SAVED, true))
    }

    fun offerRecording(context: Context, direction: Direction, number: String?) {
        if (!Settings.get(context).notifyOffer) return
        val name = CallLogLookup.contactName(context, number)
        val who = name ?: number
        val record = PendingIntent.getForegroundService(
            context, ID_OFFER, CallService.startIntent(context, direction, number),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = offerText(context, direction, number)
        val action = Notification.Action.Builder(null, context.getString(R.string.action_record), record).build()
        val public = Notification.Builder(context, CHANNEL_OFFER)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(context.getString(R.string.offer_title))
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .addAction(action)
            .build()
        val n = Notification.Builder(context, CHANNEL_OFFER)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(if (who != null) context.getString(R.string.offer_title_who, who) else context.getString(R.string.offer_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(openApp(context))
            .addAction(action)
            .build()
        notify(context, ID_OFFER, if (AppLock.get(context).enabled) public else n)
    }

    private fun offerText(context: Context, direction: Direction, number: String?): String {
        if (!Settings.get(context).autoRecord.any) return context.getString(R.string.offer_manual)
        val outgoing = direction == Direction.OUTGOING
        val reason = when (CallDecision.caller(context, direction, number)) {
            Caller.CONTACT -> if (outgoing) R.string.offer_reason_contact_out else R.string.offer_reason_contact_in
            Caller.OTHER -> if (outgoing) R.string.offer_reason_other_out else R.string.offer_reason_other_in
            Caller.HIDDEN -> R.string.offer_reason_hidden
        }
        return context.getString(R.string.offer_with_reason, context.getString(reason))
    }

    fun cancelOffer(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID_OFFER) }
    }

    fun problem(context: Context, title: String, text: String) {
        if (!Settings.get(context).notifyProblems) return
        val n = Notification.Builder(context, CHANNEL_PROBLEMS)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        notify(context, 2, n)
    }

    fun access(context: Context, status: AccessStatus) {
        val way = Access.way(context)
        val text = context.getString(AccessText.note(way, status))
        val setup = if (way == AccessWay.BUILT_IN) WirelessNotices.openSetup(context) else openApp(context)
        val b = Notification.Builder(context, CHANNEL_SETUP)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(context.getString(R.string.shizuku_note_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(setup)
        val shizukuApp = context.packageManager.getLaunchIntentForPackage(ShizukuLink.SHIZUKU_PACKAGE)
        when {
            way == AccessWay.BUILT_IN -> if (status == AccessStatus.NOT_RUNNING) b.addAction(WirelessNotices.start(context))
            status == AccessStatus.NOT_INSTALLED -> {
                val get = Intent(Intent.ACTION_VIEW, Uri.parse(ShizukuLink.DOWNLOAD_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                b.addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.shizuku_get), PendingIntent.getActivity(context, ID_ACCESS, get, PendingIntent.FLAG_IMMUTABLE)).build())
            }
            status != AccessStatus.NO_PERMISSION && shizukuApp != null -> {
                shizukuApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                b.addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.shizuku_open), PendingIntent.getActivity(context, ID_ACCESS, shizukuApp, PendingIntent.FLAG_IMMUTABLE)).build())
            }
        }
        b.addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.shizuku_setup), setup).build())
        notify(context, ID_ACCESS, b.build())
    }

    fun cancelAccess(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID_ACCESS) }
    }

    fun floatingBlocked(context: Context, offerAllow: Boolean = true) {
        val text = context.getString(R.string.floating_blocked_text)
        val setup = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_SETUP, true)
        val b = Notification.Builder(context, CHANNEL_SETUP)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(context.getString(R.string.floating_blocked_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ID_FLOATING, setup, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        if (offerAllow && Access.ready(context)) {
            b.addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.allow), ResultActionReceiver.allowOverlay(context, ID_FLOATING)).build())
        }
        notify(context, ID_FLOATING, b.build())
    }

    fun cancelFloating(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID_FLOATING) }
    }

    fun driveReconnect(context: Context) =
        drive(context, context.getString(R.string.drive_reconnect_title), context.getString(R.string.drive_reconnect_text))

    fun driveFull(context: Context) =
        drive(context, context.getString(R.string.drive_full_title), context.getString(R.string.drive_full_text))

    private fun drive(context: Context, title: String, text: String) {
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_STORAGE)
        val n = Notification.Builder(context, CHANNEL_SETUP)
            .setSmallIcon(R.drawable.ic_stat_shizutalk)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ID_DRIVE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        notify(context, ID_DRIVE, n)
    }

    fun cancelDrive(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID_DRIVE) }
    }

    private fun notify(context: Context, id: Int, n: Notification) {
        val shown = if (n.channelId == CHANNEL_RESULTS) AppLock.get(context).redact(context, n) else n
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, shown) }
    }
}
