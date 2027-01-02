package app.shizutalk.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.ContactLanguages
import app.shizutalk.data.Transcript
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechPack

fun contactLanguages(plan: TranscribePlan, asked: (String) -> Boolean, contact: (String) -> SpeechPack?): TranscribePlan =
    TranscribePlan(plan.calls.map { call -> if (call.again || asked(call.id)) call else call.copy(pack = contact(call.id) ?: call.pack) })

fun TranscribePlan.withContactLanguages(context: Context): TranscribePlan =
    contactLanguages(this, asked = { CallStore.get(it)?.askedLanguage != null }, contact = { id -> CallStore.get(id)?.let { Speech.contactPack(context, it) } })

fun startsDetected(context: Context, plan: TranscribePlan): Boolean = plan.calls.none { it.again } &&
    plan.calls.mapNotNull { CallStore.get(it.id) }.none { it.askedLanguage != null || Speech.contactPack(context, it) != null }

class CallContact(val number: String, val name: String?)

fun contactOf(call: CallRecord?): CallContact? =
    call?.number?.takeIf { it.isNotBlank() }?.let { CallContact(it, call.name?.takeIf(String::isNotBlank)) }

fun rememberLanguage(context: Context, contact: CallContact, pack: SpeechPack, keep: Boolean) {
    val contacts = ContactLanguages.get(context)
    if (keep) contacts.set(contact.number, contact.name, pack.id) else if (contacts.of(contact.number) != null) contacts.remove(contact.number)
}

@Composable
fun transcriptLanguage(transcript: Transcript): String? {
    val title = packTitle(SpeechPack.byId(transcript.packId) ?: return null)
    val sure = transcript.detected ?: return title
    return stringResource(R.string.language_detected, title, formatPercent(sure))
}
