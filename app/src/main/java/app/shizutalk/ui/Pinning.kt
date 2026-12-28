package app.shizutalk.ui

import android.content.Context
import android.widget.Toast
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings

fun pinCalls(context: Context, ids: Collection<String>, pinned: Boolean) {
    CallStore.setPinned(ids, pinned)
    val settings = Settings.get(context)
    if (!pinned || ids.isEmpty() || settings.pinTipSeen) return
    settings.pinTipSeen = true
    Toast.makeText(context, context.getString(if (ids.size == 1) R.string.pin_tip_one else R.string.pin_tip_many), Toast.LENGTH_LONG).show()
}
