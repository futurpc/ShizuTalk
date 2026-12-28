package app.shizutalk.calls

import java.io.File
import java.io.RandomAccessFile

object OggOpus {
    private const val MAX_FIRST_PAGE = 27 + 255 + 255 * 255
    private const val GAIN_3DB_Q8 = 771

    fun toMono(file: File): Boolean = runCatching {
        RandomAccessFile(file, "rw").use { raf ->
            val head = ByteArray(minOf(raf.length(), MAX_FIRST_PAGE.toLong()).toInt())
            raf.readFully(head)
            val patched = monoHead(head) ?: return false
            raf.seek(0)
            raf.write(patched)
            true
        }
    }.getOrDefault(false)

    fun monoHead(bytes: ByteArray): ByteArray? {
        if (bytes.size < 27 || !bytes.startsWith("OggS", 0) || bytes[4].toInt() != 0 || bytes[5].toInt() and 0x02 == 0) return null
        val segments = bytes[26].toInt() and 0xff
        val headerSize = 27 + segments
        if (bytes.size < headerSize) return null
        var body = 0
        for (i in 0 until segments) body += bytes[27 + i].toInt() and 0xff
        if (segments == 0 || bytes[27 + segments - 1].toInt() and 0xff == 255) return null
        val pageSize = headerSize + body
        if (bytes.size < pageSize || body < 19) return null
        val p = headerSize
        if (!bytes.startsWith("OpusHead", p) || bytes[p + 8].toInt() and 0xf0 != 0) return null
        if (bytes[p + 9].toInt() != 2 || bytes[p + 18].toInt() != 0) return null
        val page = bytes.copyOf(pageSize)
        page[p + 9] = 1
        val gain = ((page[p + 16].toInt() and 0xff) or (page[p + 17].toInt() shl 8)).toShort().toInt()
        val raised = (gain + GAIN_3DB_Q8).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        page[p + 16] = raised.toByte()
        page[p + 17] = (raised shr 8).toByte()
        for (i in 22..25) page[i] = 0
        val crc = crc(page)
        for (i in 0..3) page[22 + i] = (crc ushr (8 * i)).toByte()
        return page
    }

    private fun ByteArray.startsWith(text: String, at: Int): Boolean =
        size >= at + text.length && text.indices.all { this[at + it] == text[it].code.toByte() }

    private val TABLE = IntArray(256) { n ->
        var r = n shl 24
        repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04c11db7 else r shl 1 }
        r
    }

    fun crc(page: ByteArray): Int {
        var crc = 0
        for (b in page) crc = (crc shl 8) xor TABLE[((crc ushr 24) xor (b.toInt() and 0xff)) and 0xff]
        return crc
    }
}
