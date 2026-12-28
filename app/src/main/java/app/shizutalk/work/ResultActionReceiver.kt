package app.shizutalk.work

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.shizutalk.calls.FloatingButton
import app.shizutalk.calls.OverlayAccess
import app.shizutalk.data.CallStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ResultActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ALLOW_OVERLAY) return grantOverlay(context)
        if (intent.action != DELETE) return
        val callId = intent.getStringExtra(EXTRA_CALL) ?: return
        CallStore.init(context)
        CallStore.trash(listOf(callId))
        Notifications.cancelResults(context, callId)
    }

    private fun grantOverlay(context: Context) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (OverlayAccess.grant(context)) {
                    Notifications.cancelFloating(context)
                    FloatingButton.showIfInCall(context)
                } else {
                    Notifications.floatingBlocked(context, offerAllow = false)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val DELETE = "app.shizutalk.action.DELETE_CALL"
        private const val ALLOW_OVERLAY = "app.shizutalk.action.ALLOW_OVERLAY"
        private const val EXTRA_CALL = "call"

        fun allowOverlay(context: Context, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
            context, requestCode, Intent(context, ResultActionReceiver::class.java).setAction(ALLOW_OVERLAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun delete(context: Context, callId: String, notificationId: Int): PendingIntent {
            val i = Intent(context, ResultActionReceiver::class.java)
                .setAction(DELETE)
                .putExtra(EXTRA_CALL, callId)
            return PendingIntent.getBroadcast(
                context, notificationId, i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
