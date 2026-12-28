package app.shizutalk.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class WidgetClock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                WidgetRefresh.refreshSafely(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun nextDay(now: Long, zone: ZoneId): Long =
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        fun start(context: Context) {
            enable(context, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            alarms(context).set(AlarmManager.RTC, nextDay(System.currentTimeMillis(), ZoneId.systemDefault()), midnight(context))
        }

        fun stop(context: Context) {
            alarms(context).cancel(midnight(context))
            enable(context, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }

        private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

        private fun midnight(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, WidgetClock::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun enable(context: Context, state: Int) {
            val self = ComponentName(context, WidgetClock::class.java)
            if (context.packageManager.getComponentEnabledSetting(self) != state) {
                context.packageManager.setComponentEnabledSetting(self, state, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
