package app.shizutalk.summary

import android.content.Context
import app.shizutalk.data.Settings

object SummaryEngine {
    fun local(nanoMissing: Boolean, useNano: Boolean, installed: Boolean): Boolean = nanoMissing || (!useNano && installed)

    fun local(context: Context, nano: Summarizer.Availability?): Boolean =
        local(nano == Summarizer.Availability.UNAVAILABLE, Settings.get(context).useNano, LocalModel.inUse(context) != null)

    suspend fun local(context: Context): Boolean = local(context, Summarizer.availability())
}
