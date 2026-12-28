package app.shizutalk.wireless

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

class AccessProvider : ContentProvider() {
    private val thisProcess = Binder()

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (Binder.getCallingUid() != Process.SHELL_UID) throw SecurityException("Not for apps")
        if (method != Handover.METHOD) return null
        val app = context?.applicationContext ?: return null
        val identity = Binder.clearCallingIdentity()
        try {
            val accepted = WirelessLink.accept(app, arg, extras)
            return Bundle().apply {
                putBoolean(Handover.ACCEPTED, accepted)
                if (accepted) putBinder(Handover.APP, thisProcess)
            }
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
