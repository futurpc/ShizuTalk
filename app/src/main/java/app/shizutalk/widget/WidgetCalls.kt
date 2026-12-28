package app.shizutalk.widget

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction

data class WidgetCall(
    val id: String,
    val title: String,
    val direction: Direction,
    val details: String,
    val canPlay: Boolean,
)

sealed interface WidgetContent {
    data object Locked : WidgetContent
    data object Empty : WidgetContent
    data class Calls(val calls: List<WidgetCall>) : WidgetContent
}

object WidgetCalls {
    const val LIMIT = 20

    fun recent(calls: List<CallRecord>, limit: Int = LIMIT): List<CallRecord> =
        calls.filter { !it.inProgress && it.deletedAt == null }.sortedByDescending { it.startedAt }.take(limit)

    fun canPlay(call: CallRecord, fileBytes: (CallRecord) -> Long): Boolean =
        !call.inProgress && !call.audioDeleted && (call.audioUri != null || fileBytes(call) > 0)

    fun content(calls: List<CallRecord>, locked: Boolean, row: (CallRecord) -> WidgetCall): WidgetContent {
        if (locked) return WidgetContent.Locked
        val recent = recent(calls)
        return if (recent.isEmpty()) WidgetContent.Empty else WidgetContent.Calls(recent.map(row))
    }
}
