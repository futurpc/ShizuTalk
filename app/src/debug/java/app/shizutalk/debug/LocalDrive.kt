package app.shizutalk.debug

import android.content.Context
import app.shizutalk.drive.DriveClient
import app.shizutalk.drive.DriveError
import app.shizutalk.drive.DriveNames
import app.shizutalk.drive.RemoteFile
import app.shizutalk.drive.Sidecar
import app.shizutalk.drive.Upload
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

class LocalDrive(context: Context) : DriveClient {
    @Serializable
    data class Entry(val id: String, val name: String, val size: Long, val md5: String?, val props: Map<String, String>, val parent: String?)

    private val dir = File(context.filesDir, "fakedrive").apply { mkdirs() }
    private val index = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile var delayPerChunkMs = 0L
    @Volatile var failNext: DriveError.Kind? = null

    @Synchronized
    private fun entries(): MutableList<Entry> =
        if (index.isFile) json.decodeFromString(ListSerializer(Entry.serializer()), index.readText()).toMutableList() else mutableListOf()

    @Synchronized
    private fun save(list: List<Entry>) = index.writeText(json.encodeToString(ListSerializer(Entry.serializer()), list))

    private fun remote(e: Entry) = RemoteFile(e.id, e.name, e.size, e.md5, e.props)

    private fun check() {
        failNext?.let {
            failNext = null
            throw DriveError(it, "debug $it", if (it == DriveError.Kind.AUTH) 401 else 500)
        }
    }

    override fun user(): String = "tester@example.invalid"

    override fun findFolder(): RemoteFile? = entries().firstOrNull { it.props[DriveNames.PROP_APP] == DriveNames.ROOT }?.let(::remote)

    override fun createFolder(): RemoteFile {
        val e = Entry("folder" + System.nanoTime(), DriveNames.FOLDER, 0, null, DriveNames.folderProps, null)
        save(entries() + e)
        return remote(e)
    }

    override fun file(id: String): RemoteFile? = entries().firstOrNull { it.id == id }?.let(::remote)

    override fun list(folderId: String): List<RemoteFile> {
        check()
        return entries().filter { it.parent == folderId }.map(::remote)
    }

    private fun store(target: Upload, bytes: ByteArray, progress: (Long) -> Unit): RemoteFile {
        check()
        val list = entries()
        val id = target.existingId?.also { id -> if (list.none { it.id == id }) throw DriveError(DriveError.Kind.NOT_FOUND, "gone", 404) }
            ?: ("file" + System.nanoTime())
        var sent = 0L
        while (sent < bytes.size) {
            sent = minOf(bytes.size.toLong(), sent + 16 * 1024)
            if (delayPerChunkMs > 0) Thread.sleep(delayPerChunkMs)
            progress(sent)
        }
        File(dir, id).writeBytes(bytes)
        val e = Entry(id, target.name, bytes.size.toLong(), Sidecar.md5(bytes), target.props, target.folderId)
        save(list.filterNot { it.id == id } + e)
        return remote(e)
    }

    override fun upload(target: Upload, source: File, progress: (Long) -> Unit): RemoteFile = store(target, source.readBytes(), progress)

    override fun put(target: Upload, bytes: ByteArray): RemoteFile = store(target, bytes) {}

    override fun download(id: String, to: File, progress: (Long) -> Unit) {
        check()
        val src = File(dir, id).takeIf { it.isFile } ?: throw DriveError(DriveError.Kind.NOT_FOUND, "gone", 404)
        val bytes = src.readBytes()
        to.outputStream().use { out ->
            var sent = 0
            while (sent < bytes.size) {
                val n = minOf(16 * 1024, bytes.size - sent)
                out.write(bytes, sent, n)
                sent += n
                if (delayPerChunkMs > 0) Thread.sleep(delayPerChunkMs)
                progress(sent.toLong())
            }
        }
    }

    override fun read(id: String): ByteArray {
        check()
        return File(dir, id).takeIf { it.isFile }?.readBytes() ?: throw DriveError(DriveError.Kind.NOT_FOUND, "gone", 404)
    }

    fun describe(): String = entries().joinToString("\n") { "${it.id} ${it.props[DriveNames.PROP_KIND] ?: "folder"} ${it.props[DriveNames.PROP_CALL] ?: ""} ${it.size} ${it.name}" }

    fun remove(callId: String) = save(entries().filterNot { it.props[DriveNames.PROP_CALL] == callId })

    fun texts(): String = entries().filter { it.props[DriveNames.PROP_KIND] == DriveNames.TEXT }.joinToString("\n") { e ->
        "=== ${e.id} ${e.name} of=${e.props[DriveNames.PROP_OF]}\n" + File(dir, e.id).readText()
    }
}
