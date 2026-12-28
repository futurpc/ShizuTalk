package app.shizutalk.data

import android.content.Context
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.drive.SyncRules
import app.shizutalk.player.Playback

object Retention {
    private const val DAY = 24 * 3600_000L

    fun sweep(context: Context, now: Long = System.currentTimeMillis()) {
        RecycleBin.sweep(context, now)
        FolderMoves.sweep(context)
        val settings = Settings.get(context)
        val days = settings.autoDeleteDays
        if (days <= 0) return
        CallStore.init(context)
        val drive = DrivePrefs.get(context)
        val waitForDrive = drive.active
        val options = drive.options
        CallStore.calls.value
            .filter { !it.inProgress && shouldDelete(it.endedAt, it.pinned, days, now) }
            .filterNot { waitForDrive && SyncRules.holdsForBackup(it, options) }
            .filterNot { settings.autoDeleteKeepText && it.id == Playback.loadedCall }
            .forEach { call ->
                if (settings.autoDeleteKeepText) {
                    if (!call.audioDeleted) CallStore.deleteAudio(call.id)
                } else {
                    CallStore.trash(listOf(call.id), now)
                }
            }
    }

    fun shouldDelete(endedAt: Long, pinned: Boolean, days: Int, now: Long): Boolean = !pinned && expired(endedAt, days, now)

    fun expired(endedAt: Long, days: Int, now: Long): Boolean = days > 0 && endedAt > 0 && endedAt < now - days * DAY
}
