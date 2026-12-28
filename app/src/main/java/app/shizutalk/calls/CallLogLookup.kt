package app.shizutalk.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import app.shizutalk.data.Direction
import kotlinx.coroutines.delay

object CallLogLookup {
    data class Entry(
        val number: String?,
        val name: String?,
        val direction: Direction,
        val durationSec: Long,
        val component: String? = null,
        val date: Long = 0,
    )

    suspend fun find(context: Context, since: Long): Entry? {
        if (!granted(context, Manifest.permission.READ_CALL_LOG)) return null
        repeat(4) { attempt ->
            query(context, since)?.let { return it }
            delay(800L * (attempt + 1))
        }
        return null
    }

    private val BASE = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE)

    private fun query(context: Context, since: Long): Entry? =
        firstThatWorks({ read(context, since, BASE + CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME) }, { read(context, since, BASE) })

    internal fun <T> firstThatWorks(full: () -> T?, plain: () -> T?): T? =
        runCatching(full).getOrElse { runCatching(plain).getOrNull() }

    private fun read(context: Context, since: Long, projection: Array<String>): Entry? =
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI, projection,
            "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} <= ?",
            arrayOf((since - 180_000).toString(), (since + 15_000).toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            var found = false
            while (c.moveToNext()) {
                if (matches(c.getLong(4), c.getLong(3), since)) { found = true; break }
            }
            if (!found) return@use null
            val number = c.getString(0)
            val direction = when (c.getInt(2)) {
                CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> Direction.INCOMING
                CallLog.Calls.OUTGOING_TYPE -> Direction.OUTGOING
                else -> Direction.UNKNOWN
            }
            val componentAt = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME)
            Entry(
                number, c.getString(1)?.takeIf { it.isNotBlank() } ?: contactName(context, number), direction, c.getLong(3),
                if (componentAt >= 0) c.getString(componentAt) else null, c.getLong(4),
            )
        }

    fun matches(date: Long, durationSec: Long, recordingStart: Long): Boolean =
        date <= recordingStart + 15_000 && date + durationSec * 1000 + 15_000 >= recordingStart

    fun contactName(context: Context, number: String?): String? =
        phoneLookup(context, number, ContactsContract.PhoneLookup.DISPLAY_NAME) { if (it.moveToFirst()) it.getString(0) else null }

    fun isContact(context: Context, number: String?): Boolean? =
        phoneLookup(context, number, ContactsContract.PhoneLookup._ID) { it.count > 0 }

    fun isContactName(context: Context, name: String): Boolean {
        if (name.isBlank() || !granted(context, Manifest.permission.READ_CONTACTS)) return false
        return runCatching {
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts._ID),
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} = ?", arrayOf(name), null,
            )?.use { it.count > 0 }
        }.getOrNull() == true
    }

    fun photoUris(context: Context, number: String?): List<Uri> =
        phoneLookup(context, number, ContactsContract.PhoneLookup.PHOTO_URI, ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI) { c ->
            var uris = emptyList<Uri>()
            while (uris.isEmpty() && c.moveToNext()) uris = listOfNotNull(c.getString(0), c.getString(1)).distinct().map(Uri::parse)
            uris
        } ?: emptyList()

    private fun <T> phoneLookup(context: Context, number: String?, vararg columns: String, read: (Cursor) -> T?): T? {
        if (number.isNullOrBlank() || !granted(context, Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return runCatching {
            context.contentResolver.query(uri, arrayOf(*columns), null, null, null)?.use(read)
        }.getOrNull()
    }

    private fun granted(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
