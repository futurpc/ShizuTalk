package app.shizutalk.calls

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OggOpusTest {
    private fun head(channels: Int = 2, family: Int = 0, gain: Int = 0): ByteArray {
        val packet = "OpusHead".toByteArray() + byteArrayOf(1, channels.toByte(), 0x38, 0x01, 0x80.toByte(), 0xbb.toByte(), 0, 0, gain.toByte(), (gain shr 8).toByte(), family.toByte())
        val header = "OggS".toByteArray() + byteArrayOf(0, 2) + ByteArray(8) + byteArrayOf(1, 0, 0, 0) + ByteArray(4) + ByteArray(4) + byteArrayOf(1, packet.size.toByte())
        val page = header + packet
        val crc = OggOpus.crc(page)
        for (i in 0..3) page[22 + i] = (crc ushr (8 * i)).toByte()
        return page
    }

    @Test
    fun crcMatchesTheOggPolynomial() {
        assertEquals(0x89A1897F.toInt(), OggOpus.crc("123456789".toByteArray()))
    }

    @Test
    fun stereoHeadBecomesMonoWithMatchingLoudness() {
        val patched = OggOpus.monoHead(head())!!
        val p = 28
        assertEquals(1, patched[p + 9].toInt())
        assertEquals(771, (patched[p + 16].toInt() and 0xff) or (patched[p + 17].toInt() shl 8))
        val copy = patched.copyOf()
        for (i in 22..25) copy[i] = 0
        val crc = OggOpus.crc(copy)
        assertArrayEquals(ByteArray(4) { (crc ushr (8 * it)).toByte() }, patched.copyOfRange(22, 26))
    }

    @Test
    fun otherStreamsAreLeftAlone() {
        assertNull(OggOpus.monoHead(head(channels = 1)))
        assertNull(OggOpus.monoHead(head(family = 1)))
        assertNull(OggOpus.monoHead("not an ogg file at all, just text".toByteArray()))
        val vorbis = head().also { "\u0001vorbis\u0000".toByteArray().copyInto(it, 28) }
        assertNull(OggOpus.monoHead(vorbis))
    }

    @Test
    fun existingGainIsRaised() {
        val patched = OggOpus.monoHead(head(gain = -256))!!
        val gain = ((patched[28 + 16].toInt() and 0xff) or (patched[28 + 17].toInt() shl 8)).toShort().toInt()
        assertEquals(-256 + 771, gain)
    }
}
