package app.shizutalk.data

import android.content.Context

object RecycleBin {
    private const val DAY = 24 * 3600_000L

    fun sweep(context: Context, now: Long = System.currentTimeMillis()) {
        val days = Settings.get(context).binDays
        if (days <= 0) return
        CallStore.init(context)
        CallStore.bin.value
            .filter { call -> call.deletedAt?.let { expired(it, days, now) } == true }
            .forEach { CallStore.delete(it.id) }
    }

    fun expired(deletedAt: Long, days: Int, now: Long): Boolean = days > 0 && now >= deletedAt + days * DAY

    fun daysLeft(deletedAt: Long, days: Int, now: Long): Int? {
        if (days <= 0) return null
        val left = deletedAt + days * DAY - now
        return if (left <= 0) 0 else ((left + DAY - 1) / DAY).toInt()
    }
}
