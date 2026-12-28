package app.shizutalk.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import app.shizutalk.data.AppKey
import app.shizutalk.data.AutoRecord
import app.shizutalk.data.CallRules
import app.shizutalk.data.Caller
import app.shizutalk.data.Direction
import app.shizutalk.data.RecordMode
import app.shizutalk.data.RuleDecision
import app.shizutalk.data.Settings

object CallDecision {
    fun decide(context: Context, direction: Direction, number: String?, app: AppKey? = null): RuleDecision {
        val auto = Settings.get(context).autoRecord
        val inContacts = if (auto.needsContactLookup(direction)) CallLogLookup.isContact(context, number) else null
        return CallRules.get(context).decide(auto, direction, number, inContacts, hidden(context, direction, number), app)
    }

    fun caller(context: Context, direction: Direction, number: String?): Caller =
        AutoRecord.classify(number, CallLogLookup.isContact(context, number), hidden(context, direction, number))

    fun managed(context: Context): Boolean? {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        return runCatching { context.getSystemService(TelecomManager::class.java)?.isInManagedCall }.getOrNull()
    }

    private fun hidden(context: Context, direction: Direction, number: String?): Boolean {
        val canSeeNumbers = context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        return RecordMode.isHidden(direction, number, canSeeNumbers)
    }
}
