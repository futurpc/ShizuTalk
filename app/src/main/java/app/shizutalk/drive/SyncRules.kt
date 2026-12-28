package app.shizutalk.drive

import app.shizutalk.data.CallRecord
import app.shizutalk.data.DriveCopy
import app.shizutalk.data.JobState

object SyncRules {
    const val SETTLE_MS = 10 * 60_000L
    const val MAX_FAILURES = 4
    private const val FIRST_RETRY_MS = 15 * 60_000L
    private const val LONGEST_RETRY_MS = 12 * 3600_000L

    data class Options(val pinnedOnly: Boolean = false, val keepOnPhone: Boolean = true)

    data class Restorable(val meta: RemoteFile, val audio: List<RemoteFile>, val inBin: Boolean = false)

    fun eligible(call: CallRecord, options: Options): Boolean =
        !call.inProgress && call.deletedAt == null && !(call.error != null && call.durationMs <= 0) &&
            (!options.pinnedOnly || call.pinned || call.drive?.requested == true)

    fun requested(call: CallRecord): CallRecord =
        if (call.drive?.requested == true || !eligible(call, Options())) call else call.copy(drive = (call.drive ?: DriveCopy()).copy(requested = true))

    fun backedUp(call: CallRecord, localSize: Long, sidecarMd5: String?): Boolean {
        val copy = call.drive ?: return false
        val meta = copy.metaId != null && sidecarMd5 != null && copy.metaMd5 == sidecarMd5
        return meta && (localSize <= 0 || (audioCurrent(call, copy, localSize) && copy.audioMd5 != null))
    }

    fun fulfilled(call: CallRecord, localSize: Long, sidecarMd5: String?): CallRecord =
        if (call.drive?.requested == true && backedUp(call, localSize, sidecarMd5)) call.copy(drive = call.drive.copy(requested = false)) else call

    fun metaBusy(call: CallRecord): Boolean =
        call.transcript == JobState.QUEUED || call.transcript == JobState.RUNNING || call.summaryState == JobState.RUNNING

    fun audioCurrent(call: CallRecord, copy: DriveCopy?, localSize: Long): Boolean =
        copy?.audioId != null && localSize > 0 && copy.audioBytes == localSize && copy.audioFile == call.audioFile

    fun needsAudio(call: CallRecord, copy: DriveCopy?, localSize: Long, options: Options): Boolean =
        eligible(call, options) && localSize > 0 && !audioCurrent(call, copy, localSize)

    fun needsMeta(call: CallRecord, copy: DriveCopy?, sidecarMd5: String, options: Options): Boolean =
        eligible(call, options) && !metaBusy(call) && (copy?.metaId == null || copy.metaMd5 != sidecarMd5)

    fun needsText(call: CallRecord, copy: DriveCopy?, sidecarMd5: String, wanted: Boolean, options: Options): Boolean =
        eligible(call, options) && !metaBusy(call) && (wanted || copy?.textId != null) && (copy?.textId == null || copy.textOf != sidecarMd5)

    fun settled(call: CallRecord, now: Long): Boolean = when (call.transcript) {
        JobState.DONE, JobState.FAILED -> true
        JobState.NONE -> call.endedAt in 1 until now - SETTLE_MS
        else -> false
    }

    fun mayRemove(call: CallRecord, copy: DriveCopy?, localSize: Long, sidecarMd5: String?, options: Options, now: Long): Boolean =
        !options.keepOnPhone && eligible(call, options) && copy != null && !copy.keepLocal &&
            audioCurrent(call, copy, localSize) && copy.audioMd5 != null && copy.metaId != null && sidecarMd5 != null && copy.metaMd5 == sidecarMd5 &&
            !metaBusy(call) && settled(call, now)

    fun waitsToRemove(call: CallRecord, localSize: Long, options: Options, now: Long): Boolean =
        !options.keepOnPhone && eligible(call, options) && localSize > 0 && call.drive?.keepLocal != true && !settled(call, now)

    fun pending(call: CallRecord, localSize: Long, options: Options): Boolean =
        eligible(call, options) && !stuck(call.drive) && ((localSize > 0 && !audioCurrent(call, call.drive, localSize)) || call.drive?.metaId == null)

    fun stuck(copy: DriveCopy?): Boolean = copy != null && copy.failures >= MAX_FAILURES

    fun signature(call: CallRecord, localSize: Long, sidecarMd5: String?): String = "${call.audioFile}:$localSize:${sidecarMd5.orEmpty()}"

    fun retryDelay(failures: Int): Long = (FIRST_RETRY_MS shl (failures - 1).coerceIn(0, 10)).coerceAtMost(LONGEST_RETRY_MS)

    fun retryAt(copy: DriveCopy?, signature: String, manual: Boolean): Long? = when {
        manual || copy == null || copy.failures <= 0 || copy.failedOn != signature -> null
        copy.failures >= MAX_FAILURES -> Long.MAX_VALUE
        else -> copy.failedAt + retryDelay(copy.failures)
    }

    fun failed(copy: DriveCopy?, signature: String, now: Long): DriveCopy {
        val c = copy ?: DriveCopy()
        return c.copy(failures = if (c.failedOn == signature) c.failures + 1 else 1, failedAt = now, failedOn = signature)
    }

    fun cleared(copy: DriveCopy): DriveCopy = copy.copy(failures = 0, failedAt = 0, failedOn = null)

    fun holdsForBackup(call: CallRecord, options: Options): Boolean = eligible(call, options) && (
        (!call.audioDeleted && (call.drive?.audioId == null || call.drive.audioFile != call.audioFile)) || call.drive?.metaId == null
        )

    fun reconcile(
        call: CallRecord,
        localSize: Long,
        remoteAudio: List<RemoteFile>,
        remoteMeta: List<RemoteFile>,
        remoteText: List<RemoteFile> = emptyList(),
        localMd5: () -> String?,
    ): DriveCopy? {
        var copy = call.drive ?: DriveCopy()
        val known = copy.audioId?.let { id -> remoteAudio.firstOrNull { it.id == id } }
        if (copy.audioId != null && known == null && localSize > 0) {
            copy = copy.copy(audioId = null, audioBytes = 0, audioFile = null, audioMd5 = null)
        }
        if (known != null) {
            val changed = known.size != copy.audioBytes || (known.md5 != null && copy.audioMd5 != null && known.md5 != copy.audioMd5)
            copy = when {
                changed && localSize > 0 -> copy.copy(audioBytes = 0, audioMd5 = null)
                changed -> copy.copy(audioBytes = known.size, audioMd5 = known.md5)
                copy.audioMd5 == null && known.md5 != null -> copy.copy(audioMd5 = known.md5)
                else -> copy
            }
        }
        if (copy.audioId == null && remoteAudio.isNotEmpty()) {
            if (localSize > 0) {
                val sameSize = remoteAudio.filter { it.size == localSize && it.md5 != null }
                val mine = if (sameSize.isEmpty()) null else localMd5()
                sameSize.firstOrNull { mine != null && it.md5 == mine }?.let { match ->
                    copy = copy.copy(audioId = match.id, audioBytes = match.size, audioFile = call.audioFile, audioMd5 = match.md5)
                }
            } else {
                val pick = remoteAudio.maxBy { it.size }
                copy = copy.copy(audioId = pick.id, audioBytes = pick.size, audioFile = call.audioFile, audioMd5 = pick.md5)
            }
        }
        val metaById = remoteMeta.associateBy { it.id }
        val knownMeta = copy.metaId?.let(metaById::get)
        copy = when {
            knownMeta != null -> copy.copy(metaMd5 = knownMeta.md5 ?: copy.metaMd5)
            remoteMeta.isNotEmpty() -> copy.copy(metaId = remoteMeta.first().id, metaMd5 = remoteMeta.first().md5)
            else -> copy.copy(metaId = null, metaMd5 = null)
        }
        val text = copy.textId?.let { id -> remoteText.firstOrNull { it.id == id } } ?: remoteText.firstOrNull()
        copy = copy.copy(textId = text?.id, textOf = text?.props?.get(DriveNames.PROP_OF))
        return if (copy == DriveCopy() && call.drive == null) null else copy
    }

    fun restorable(remote: List<RemoteFile>, activeIds: Set<String>, binIds: Set<String> = emptySet()): List<Restorable> =
        remote.filter { !it.trashed && it.callId != null }
            .groupBy { it.callId!! }
            .filterKeys { it !in activeIds }
            .mapNotNull { (id, files) ->
                val meta = files.filter { it.kind == DriveNames.META }.maxByOrNull { it.size } ?: return@mapNotNull null
                Restorable(meta, files.filter { it.kind == DriveNames.AUDIO }.sortedByDescending { it.size }, inBin = id in binIds)
            }
            .sortedByDescending { it.meta.callId }

    fun outOfBin(call: CallRecord, item: Restorable, sidecarAudioMd5: String?, localSize: Long): CallRecord {
        val back = call.copy(deletedAt = null)
        if (localSize > 0) return back
        val known = call.drive?.audioId?.let { id -> item.audio.firstOrNull { it.id == id } }
        val audio = known ?: restoredAudio(item.audio, call.drive?.audioMd5 ?: sidecarAudioMd5) ?: return back
        val copy = (call.drive ?: DriveCopy()).copy(audioId = audio.id, audioBytes = audio.size, audioFile = call.audioFile, audioMd5 = audio.md5 ?: call.drive?.audioMd5.takeIf { known != null })
        return back.copy(audioDeleted = true, audioUri = null, audioMissing = false, drive = copy)
    }

    fun restoredAudio(candidates: List<RemoteFile>, sidecarAudioMd5: String?): RemoteFile? =
        if (sidecarAudioMd5 != null) candidates.firstOrNull { it.md5 == sidecarAudioMd5 } else candidates.maxByOrNull { it.size }
}
