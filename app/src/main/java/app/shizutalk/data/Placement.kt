package app.shizutalk.data

object Placement {
    const val SETTLE_AFTER_MS = 2 * 60 * 1000L

    fun isPrivate(record: CallRecord): Boolean = record.audioUri == null && !record.audioDeleted && record.endedAt > 0

    fun busy(record: CallRecord): Boolean = record.transcript == JobState.QUEUED || record.transcript == JobState.RUNNING

    fun settleNow(record: CallRecord, since: Long): Boolean =
        isPrivate(record) && record.deletedAt == null && record.startedAt >= since && !busy(record)

    fun settleLater(record: CallRecord, since: Long, now: Long): Boolean =
        settleNow(record, since) && (record.transcript != JobState.NONE || record.endedAt < now - SETTLE_AFTER_MS)

    fun movable(record: CallRecord): Boolean = isPrivate(record) && record.deletedAt == null && !busy(record)

    fun returnable(record: CallRecord): Boolean = record.audioUri != null && !record.audioDeleted && !busy(record)

    fun check(record: CallRecord, exists: Boolean): CallRecord? = when {
        record.audioUri == null -> null
        !record.audioDeleted && !exists -> record.copy(audioDeleted = true, audioMissing = true)
        record.audioMissing && exists -> record.copy(audioDeleted = false, audioMissing = false)
        else -> null
    }
}
