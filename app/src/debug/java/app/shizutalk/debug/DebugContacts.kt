package app.shizutalk.debug

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.core.graphics.ColorUtils
import java.io.ByteArrayOutputStream

object DebugContacts {
    private const val SOURCE = "shizutalk-debug"

    fun handle(context: Context, intent: Intent): String = when (intent.getStringExtra("do")) {
        "add" -> add(
            context,
            intent.getStringExtra("name") ?: error("name"),
            intent.getStringExtra("number") ?: error("number"),
            intent.getStringExtra("color")?.let { Color.parseColor(it) },
        )
        "photo" -> setPhoto(context, intent.getStringExtra("name") ?: error("name"), intent.getStringExtra("color")?.let { Color.parseColor(it) })
        "clear" -> "removed ${clear(context)}"
        else -> "do=add|photo|clear"
    }

    private fun add(context: Context, name: String, number: String, color: Int?): String {
        val ops = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null)
                .withValue(RawContacts.ACCOUNT_NAME, null)
                .withValue(RawContacts.SOURCE_ID, SOURCE)
                .build(),
            ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.DISPLAY_NAME, name)
                .build(),
            ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                .withValue(Phone.NUMBER, number)
                .withValue(Phone.TYPE, Phone.TYPE_MOBILE)
                .build(),
        )
        if (color != null) {
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE)
                .withValue(Photo.PHOTO, portrait(color))
                .build()
        }
        val result = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return "added $name $number raw=${result[0].uri}"
    }

    private fun setPhoto(context: Context, name: String, color: Int?): String {
        val raw = context.contentResolver.query(
            Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID),
            "${Data.MIMETYPE} = ? AND ${StructuredName.DISPLAY_NAME} = ?", arrayOf(StructuredName.CONTENT_ITEM_TYPE, name), null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return "no contact $name"
        context.contentResolver.delete(Data.CONTENT_URI, "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?", arrayOf(raw.toString(), Photo.CONTENT_ITEM_TYPE))
        if (color == null) return "photo removed for $name"
        context.contentResolver.insert(
            Data.CONTENT_URI,
            ContentValues().apply {
                put(Data.RAW_CONTACT_ID, raw)
                put(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE)
                put(Photo.PHOTO, portrait(color))
            },
        )
        return "photo set for $name"
    }

    private fun clear(context: Context): Int {
        val uri = RawContacts.CONTENT_URI.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true").build()
        return context.contentResolver.delete(uri, "${RawContacts.SOURCE_ID} = ?", arrayOf(SOURCE))
    }

    private fun portrait(color: Int): ByteArray {
        val size = 480
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val light = ColorUtils.blendARGB(color, Color.WHITE, 0.45f)
        val dark = ColorUtils.blendARGB(color, Color.BLACK, 0.35f)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), light, color, Shader.TileMode.CLAMP) })
        val figure = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = dark }
        canvas.drawCircle(size / 2f, size * 0.40f, size * 0.17f, figure)
        canvas.drawOval(size * 0.18f, size * 0.62f, size * 0.82f, size * 1.25f, figure)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
}
