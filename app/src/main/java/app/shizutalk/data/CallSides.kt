package app.shizutalk.data

object CallSides {
    sealed interface Together {
        data object MonoSetting : Together
        data object OneSound : Together
        data object AtStart : Together
        data class From(val ms: Long) : Together
        data object Unknown : Together
    }

    fun splitUntilMs(call: CallRecord): Long =
        if (call.channels == 2 && call.fellBackAtMs > 0) call.fellBackAtMs else -1

    fun splitAt(call: CallRecord, ms: Long): Boolean = call.sidesSeparated || ms < splitUntilMs(call)

    fun together(call: CallRecord): Together? = when {
        call.sidesSeparated -> null
        splitUntilMs(call) > 0 -> Together.From(call.fellBackAtMs)
        call.channels == 2 && call.fellBackAtMs == 0L -> Together.AtStart
        call.imported -> Together.Unknown
        call.monoSetting == true -> Together.MonoSetting
        call.monoSetting == false && call.channels == 1 -> Together.OneSound
        else -> Together.Unknown
    }

    fun hasUnnamedLines(transcript: Transcript?): Boolean =
        transcript?.segments?.any { it.speaker == Speaker.UNKNOWN } == true
}
