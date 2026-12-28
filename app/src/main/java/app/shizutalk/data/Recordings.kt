package app.shizutalk.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.shizutalk.drive.DriveFetch
import app.shizutalk.shell.AudioQuality
import java.io.File

object Recordings {
    data class Local(val file: File, val temp: Boolean) {
        fun release() {
            if (temp) file.delete()
        }
    }

    fun extension(record: CallRecord): String = record.audioFile.substringAfterLast('.', "ogg")

    fun mime(record: CallRecord): String = AudioQuality.mime(extension(record))

    fun playUri(record: CallRecord): Uri {
        if (record.onlyInDrive) DriveFetch.cached(record)?.let { return Uri.fromFile(it) }
        return record.audioUri?.let(Uri::parse) ?: Uri.fromFile(CallStore.audio(record))
    }

    fun size(context: Context, record: CallRecord): Long =
        record.audioUri?.let { docSize(context, Uri.parse(it)) } ?: CallStore.audio(record).let { if (it.isFile) it.length() else 0L }

    fun exists(context: Context, record: CallRecord): Boolean = !record.audioDeleted && size(context, record) > 0

    fun docSize(context: Context, doc: Uri): Long = runCatching {
        context.contentResolver.openFileDescriptor(doc, "r")?.use { it.statSize } ?: 0L
    }.getOrDefault(0L).takeIf { it > 0 } ?: runCatching {
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L } ?: 0L
    }.getOrDefault(0L)

    fun local(context: Context, record: CallRecord): Local? {
        if (record.onlyInDrive) return DriveFetch.cached(record)?.let { Local(it, false) }
        val uri = record.audioUri ?: return CallStore.audio(record).takeIf { it.isFile && it.length() > 0 }?.let { Local(it, false) }
        val out = tempFile(context, record)
        return runCatching {
            val input = context.contentResolver.openInputStream(Uri.parse(uri)) ?: error("unreadable")
            input.use { i -> out.outputStream().use { i.copyTo(it) } }
            if (out.length() == 0L) error("empty")
            Local(out, true)
        }.getOrElse {
            out.delete()
            null
        }
    }

    fun tempCopy(context: Context, record: CallRecord, source: File): Local? {
        val out = tempFile(context, record)
        return runCatching {
            source.copyTo(out, overwrite = true)
            if (out.length() == 0L) error("empty")
            Local(out, true)
        }.getOrElse {
            out.delete()
            null
        }
    }

    private fun tempFile(context: Context, record: CallRecord): File =
        File(File(context.cacheDir, "audio").apply { mkdirs() }, "${record.id}-${System.nanoTime()}.${extension(record)}")

    fun copyTo(context: Context, record: CallRecord, out: File): Boolean = runCatching {
        val uri = record.audioUri
        val input = if (uri != null) context.contentResolver.openInputStream(Uri.parse(uri)) else CallStore.audio(record).takeIf { it.isFile }?.inputStream()
        input?.use { i -> out.outputStream().use { i.copyTo(it, 256 * 1024) } } != null && out.length() > 0
    }.getOrDefault(false)

    fun treeRoot(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    fun write(context: Context, parent: Uri, name: String, mime: String, source: File): Uri? {
        val resolver = context.contentResolver
        val doc = runCatching { DocumentsContract.createDocument(resolver, parent, mime, name) }.getOrNull() ?: return null
        val ok = runCatching {
            val out = resolver.openOutputStream(doc, "w") ?: error("unwritable")
            out.use { o -> source.inputStream().use { it.copyTo(o) } }
            docSize(context, doc) == source.length()
        }.getOrDefault(false)
        if (!ok) {
            delete(context, doc.toString())
            return null
        }
        return doc
    }

    fun delete(context: Context, uri: String) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uri)) }
    }

    fun toFolder(context: Context, record: CallRecord, tree: Uri): CallRecord? {
        val file = CallStore.audio(record)
        if (!file.isFile || file.length() == 0L) return null
        val size = file.length()
        val legacy = record.copyUri?.takeIf { docSize(context, Uri.parse(it)) == size }
        val doc = legacy ?: write(context, treeRoot(tree), Copies.fileName(record), mime(record), file)?.toString() ?: return null
        val moved = CallStore.update(record.id) { current ->
            if (current.audioUri != null || current.audioFile != record.audioFile || file.length() != size) current
            else current.copy(audioUri = doc, copyUri = if (legacy != null) null else current.copyUri)
        }
        if (moved?.audioUri != doc) {
            if (legacy == null) delete(context, doc)
            return null
        }
        file.delete()
        return moved
    }

    fun toApp(context: Context, record: CallRecord): CallRecord? {
        val uri = record.audioUri ?: return null
        val expected = docSize(context, Uri.parse(uri)).takeIf { it > 0 } ?: return null
        val target = CallStore.audio(record)
        val tmp = File(target.parentFile, target.name + ".in")
        val ok = runCatching {
            val input = context.contentResolver.openInputStream(Uri.parse(uri)) ?: error("unreadable")
            input.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.length() == expected && tmp.renameTo(target)
        }.getOrDefault(false)
        if (!ok) {
            tmp.delete()
            return null
        }
        val back = CallStore.update(record.id) { if (it.audioUri == uri) it.copy(audioUri = null) else it }
        if (back?.audioUri != null) {
            target.delete()
            return null
        }
        delete(context, uri)
        return back
    }

    data class Replacement(val uri: String, val old: String, val name: String)

    fun replace(context: Context, record: CallRecord, edited: File): Replacement? {
        val old = record.audioUri?.let(Uri::parse) ?: return null
        val name = displayName(context, old) ?: Copies.fileName(record)
        return replaceAs(context, record, edited, name, mime(record))
    }

    fun replaceAs(context: Context, record: CallRecord, edited: File, name: String, mime: String): Replacement? {
        val oldUri = record.audioUri ?: return null
        val old = Uri.parse(oldUri)
        val tree = runCatching { DocumentsContract.getTreeDocumentId(old) }.getOrNull() ?: return null
        val parent = DocumentsContract.buildDocumentUriUsingTree(old, tree)
        val doc = write(context, parent, name, mime, edited) ?: return null
        return Replacement(doc.toString(), oldUri, name)
    }

    fun retire(context: Context, replacement: Replacement): String {
        delete(context, replacement.old)
        if (displayName(context, Uri.parse(replacement.uri)) == replacement.name) return replacement.uri
        val renamed = runCatching {
            DocumentsContract.renameDocument(context.contentResolver, Uri.parse(replacement.uri), replacement.name)
        }.getOrNull()
        return renamed?.toString() ?: replacement.uri
    }

    fun displayName(context: Context, doc: Uri): String? = runCatching {
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
}
