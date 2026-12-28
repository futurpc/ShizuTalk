package app.shizutalk.wireless

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AdbKeyTest {
    private val key = AdbKey.generate()

    private fun number(littleEndian: ByteArray) = BigInteger(1, littleEndian.reversedArray())

    @Test fun certificateIsSignedByItsOwnKey() {
        key.certificate.checkValidity()
        key.certificate.verify(key.public)
        assertEquals(key.public, key.certificate.publicKey)
    }

    @Test fun publicKeyHasTheLayoutAdbReads() {
        val wire = ByteBuffer.wrap(AdbKey.wireFormat(key.public)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(524, wire.capacity())
        assertEquals(64, wire.int)
        val inverse = Integer.toUnsignedLong(wire.int).toBigInteger()
        val modulus = number(ByteArray(256).also(wire::get))
        val square = number(ByteArray(256).also(wire::get))
        assertEquals(65537, wire.int)
        val word = BigInteger.ONE.shiftLeft(32)
        assertEquals(key.public.modulus, modulus)
        assertEquals(word - BigInteger.ONE, (inverse * modulus).mod(word))
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(modulus), square)
    }

    @Test fun peerInfoIsAFixedBlockWithTheKeyAndAName() {
        val info = key.peerInfo
        assertEquals(8192, info.size)
        assertEquals(0, info[0].toInt())
        val text = String(info, 1, info.size - 1).substringBefore('\u0000')
        assertEquals("ShizuTalk", text.substringAfter(' '))
        assertArrayEquals(AdbKey.wireFormat(key.public), Base64.getDecoder().decode(text.substringBefore(' ')))
    }

    @Test fun theSavedKeyIsUsedAgainAndADamagedOneIsReplaced() {
        val file = Files.createTempDirectory("key").resolve("adb_key").toFile()
        val first = AdbKey.load(file)
        assertEquals(first.public, AdbKey.load(file).public)
        file.writeBytes(byteArrayOf(1, 2, 3))
        val second = AdbKey.load(file)
        assertNotEquals(first.public, second.public)
        assertEquals(second.public, AdbKey.load(file).public)
        file.parentFile?.deleteRecursively()
    }

    @Test fun longDerValuesGetALongLength() {
        assertArrayEquals(byteArrayOf(4, 2, 1, 1), SelfSigned.der(4, byteArrayOf(1, 1)))
        assertArrayEquals(byteArrayOf(4, 0x81.toByte(), 200.toByte()), SelfSigned.der(4, ByteArray(200)).copyOf(3))
        assertArrayEquals(byteArrayOf(4, 0x82.toByte(), 1, 44), SelfSigned.der(4, ByteArray(300)).copyOf(4))
    }
}
