package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Transcript

fun canEditTranscript(call: CallRecord, transcript: Transcript?): Boolean =
    transcript != null && !transcribing(call) && !call.inProgress

fun showEditTip(tipSeen: Boolean, lines: Int, inProgress: Boolean, editMode: Boolean): Boolean =
    !tipSeen && !editMode && lines > 0 && !inProgress

fun transcribing(call: CallRecord): Boolean = call.transcript == JobState.RUNNING || call.transcript == JobState.QUEUED

fun shownLines(call: CallRecord, transcript: Transcript?): Int = if (transcribing(call)) 0 else transcript?.segments?.size ?: 0

fun audioReachable(call: CallRecord, driveConnected: Boolean): Boolean =
    !call.audioDeleted || (call.onlyInDrive && !call.audioMissing && driveConnected)

fun canTranscribeAgain(call: CallRecord, transcript: Transcript?, packInstalled: Boolean, driveConnected: Boolean): Boolean =
    transcript != null && packInstalled && audioReachable(call, driveConnected) && !call.inProgress

fun transcribeAgainAsks(transcript: Transcript): Boolean = transcript.edited

fun canTranscribeMany(call: CallRecord, packInstalled: Boolean, driveConnected: Boolean): Boolean =
    packInstalled && audioReachable(call, driveConnected) && !call.inProgress && !transcribing(call)

data class TranscribePlan(val plain: List<String>, val edited: List<String>)

fun transcribePlan(ids: List<String>, edited: (String) -> Boolean): TranscribePlan {
    val (mine, plain) = ids.partition(edited)
    return TranscribePlan(plain, mine)
}

fun segmentKeys(segments: List<Segment>): List<String> {
    val seen = HashMap<Long, Int>()
    return segments.map { s ->
        val n = seen.getOrDefault(s.startMs, 0)
        seen[s.startMs] = n + 1
        "line:${s.startMs}:$n"
    }
}
