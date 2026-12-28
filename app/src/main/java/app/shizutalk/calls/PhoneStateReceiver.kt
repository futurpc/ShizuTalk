package app.shizutalk.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import app.shizutalk.R
import app.shizutalk.data.AppKey
import app.shizutalk.data.CallRules
import app.shizutalk.data.Direction
import app.shizutalk.data.RecordRules
import app.shizutalk.data.RuleDecision
import app.shizutalk.data.Settings
import app.shizutalk.work.CallService
import app.shizutalk.work.Notifications
import app.shizutalk.work.ShizukuWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.takeIf { it.isNotBlank() }
        val settings = Settings.get(context)
        if (state == TelephonyManager.EXTRA_STATE_RINGING && number != null) settings.ringingNumber = number
        if (state == TelephonyManager.EXTRA_STATE_OFFHOOK && number != null) {
            settings.offhookNumber = number
            if (settings.claimDecision()) beginNow(context, settings.callDirection ?: Direction.OUTGOING, number, discardable = false)
        }
        val previous = settings.lastPhoneState
        settings.lastPhoneState = CallStateMachine.remember(previous, state)
        when (val action = CallStateMachine.next(previous, state)) {
            is CallStateMachine.Action.Start -> {
                if (!settings.disclaimerAccepted) return
                settings.callDirection = action.direction
                ShizukuWatch.checkSoon(context)
                val known = settings.callNumber
                val needsNumber = settings.autoRecord.needsOutgoingNumber || CallRules.get(context).hasEntries
                val waitsForNumber = needsNumber && action.direction == Direction.OUTGOING
                val managed = if (known == null) CallDecision.managed(context) else null
                val appCall = RecordRules.appCall(known, managed)
                val lookUp = appCall && CallApps.anyOff(context)
                if (known == null) Log.i(TAG, "call without a number, managed=$managed, lookup=$lookUp")
                if (known == null && (waitsForNumber || lookUp)) {
                    val pending = Pending(if (waitsForNumber) NUMBER_WAIT_MS else 0L, lookUp, appCall, settings.startDecision())
                    val viaService = runCatching { CallService.decideLater(context, action.direction, pending) }.isSuccess
                    if (!viaService) {
                        CoroutineScope(Dispatchers.Default).launch {
                            decideWithoutNumber(context, action.direction, pending)
                        }
                    }
                } else {
                    beginNow(context, action.direction, known, appCall)
                }
            }
            CallStateMachine.Action.Stop -> {
                settings.decisionPending = false
                settings.ringingNumber = null
                settings.offhookNumber = null
                settings.callDirection = null
                Notifications.cancelOffer(context)
                FloatingButton.hide(context)
                if (settings.activeCallId == null) return
                runOrFallBack(context, { CallService.stopRecording(context) }) { Recorder.stop(context) }
            }
            CallStateMachine.Action.None -> Unit
        }
    }

    private fun beginNow(context: Context, direction: Direction, number: String?, discardable: Boolean) {
        when (decide(context, direction, number)) {
            RuleDecision.RECORD -> {
                FloatingButton.show(context)
                runOrFallBack(context, { CallService.startRecording(context, direction, number, discardable) }) { startDirect(context, direction, number, discardable) }
            }
            RuleDecision.OFFER -> {
                FloatingButton.show(context)
                Notifications.offerRecording(context, direction, number)
            }
            RuleDecision.SKIP -> Unit
        }
    }

    data class Pending(val waitMs: Long, val lookUp: Boolean, val discardable: Boolean, val token: Long)

    companion object {
        const val NUMBER_WAIT_MS = 2_000L
        private const val TAG = "PhoneState"

        suspend fun decideWithoutNumber(context: Context, direction: Direction, pending: Pending) {
            val settings = Settings.get(context)
            val app = coroutineScope {
                val lookup = if (pending.lookUp) async { CallApps.identify(context) } else null
                delay(pending.waitMs)
                if (settings.decisionOpen(pending.token)) {
                    lookup?.await()
                } else {
                    lookup?.cancel()
                    null
                }
            }
            if (!settings.claimDecision(pending.token)) return
            withTimeoutOrNull(7_000) { begin(context, direction, null, app, pending.discardable) }
        }

        private fun decide(context: Context, direction: Direction, number: String?, app: AppKey? = null): RuleDecision =
            CallDecision.decide(context, direction, number, app)

        private suspend fun begin(context: Context, direction: Direction, number: String?, app: AppKey?, discardable: Boolean) {
            when (decide(context, direction, number, app)) {
                RuleDecision.RECORD -> FloatingButton.show(context)
                RuleDecision.OFFER -> {
                    FloatingButton.show(context)
                    Notifications.offerRecording(context, direction, number)
                    return
                }
                RuleDecision.SKIP -> return
            }
            try {
                CallService.startRecording(context, direction, number, discardable)
            } catch (e: Exception) {
                startDirect(context, direction, number, discardable)
            }
        }

        private suspend fun startDirect(context: Context, direction: Direction, number: String?, discardable: Boolean) {
            Recorder.start(context, direction, number, discardable)?.let { error ->
                Notifications.problem(context, context.getString(R.string.problem_not_recorded), error)
            }
        }
    }

    private fun runOrFallBack(context: Context, viaService: () -> Unit, direct: suspend () -> Unit) {
        try {
            viaService()
        } catch (e: Exception) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.Default).launch {
                try {
                    withTimeoutOrNull(9_000) { direct() }
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
