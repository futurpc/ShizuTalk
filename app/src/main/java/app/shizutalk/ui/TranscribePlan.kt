package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Transcript
import app.shizutalk.transcription.SpeechPack

data class PlannedCall(val id: String, val pack: SpeechPack, val edited: Boolean, val again: Boolean)

data class TranscribePlan(val calls: List<PlannedCall>) {
    val plain: List<PlannedCall> get() = calls.filterNot { it.edited }
    val edited: List<PlannedCall> get() = calls.filter { it.edited }
    val packs: List<SpeechPack> get() = calls.map { it.pack }.distinct()
    val again: Boolean get() = calls.any { it.again }
}

fun languageOf(call: CallRecord, transcript: Transcript?, main: SpeechPack): SpeechPack =
    listOfNotNull(call.askedLanguage, transcript?.packId).firstNotNullOfOrNull { SpeechPack.bySavedId(it, null) } ?: main

fun transcribePlan(calls: List<CallRecord>, main: SpeechPack, transcript: (String) -> Transcript?): TranscribePlan = TranscribePlan(
    calls.map { call ->
        val made = transcript(call.id)
        PlannedCall(call.id, languageOf(call, made, main), edited = made?.edited == true, again = made != null)
    },
)

fun offeredPacks(first: List<SpeechPack>, others: List<SpeechPack>, installed: (SpeechPack) -> Boolean): List<SpeechPack> =
    (first + others).distinct().filter(installed)
