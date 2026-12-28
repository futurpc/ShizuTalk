package app.shizutalk.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Copies {
    fun folderName(context: Context, tree: Uri): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    fun fileName(record: CallRecord): String {
        val date = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date(record.startedAt))
        val who = record.title.replace(Regex("""[\\/:*?"<>|]"""), "").trim()
        val ext = record.audioFile.substringAfterLast('.', "ogg")
        return "$date $who.$ext"
    }

    fun withoutCopySuffix(base: String): String = base.replace(COPY_SUFFIX, "")

    private val COPY_SUFFIX = Regex(""" \(\d+\)( \(\d+\))*$""")
}
