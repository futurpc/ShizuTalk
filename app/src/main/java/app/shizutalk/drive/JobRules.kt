package app.shizutalk.drive

import android.app.job.JobScheduler

object JobRules {
    data class Needs(val wifi: Boolean, val charging: Boolean)

    data class Spec(val needs: Needs, val persisted: Boolean, val latencyMs: Long)

    enum class Kind { NOW, AUTO, LATER }

    enum class Change { CANCEL, RESCHEDULE, KEEP, RESTART }

    fun spec(kind: Kind, needs: Needs, latencyMs: Long): Spec = when (kind) {
        Kind.NOW -> Spec(needs, persisted = false, latencyMs = 0L)
        Kind.AUTO, Kind.LATER -> Spec(needs, persisted = true, latencyMs = latencyMs.coerceAtLeast(0L))
    }

    fun change(active: Boolean, running: Boolean, runningNeeds: Needs?, wanted: Needs): Change = when {
        !active -> Change.CANCEL
        !running -> Change.RESCHEDULE
        runningNeeds == wanted -> Change.KEEP
        else -> Change.RESTART
    }

    fun blocked(needs: Needs, online: Boolean, unmetered: Boolean, charging: Boolean): DriveSync.Waiting? = when {
        needs.wifi && !(online && unmetered) -> DriveSync.Waiting.WIFI
        !online -> DriveSync.Waiting.NETWORK
        needs.charging && !charging -> DriveSync.Waiting.CHARGING
        else -> null
    }

    fun waiting(reason: Int, wifiOnly: Boolean): DriveSync.Waiting? = when (reason) {
        JobScheduler.PENDING_JOB_REASON_EXECUTING -> null
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CHARGING -> DriveSync.Waiting.CHARGING
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CONNECTIVITY -> if (wifiOnly) DriveSync.Waiting.WIFI else DriveSync.Waiting.NETWORK
        else -> DriveSync.Waiting.SOON
    }
}
