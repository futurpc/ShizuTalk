package app.shizutalk.wireless

import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdbMessageTest {
    @Test fun aMessageReadsBackAsItWasWritten() {
        val bytes = AdbMessage(AdbMessage.OPEN, 1, 2, "exec:id\u0000".toByteArray()).encode()
        assertEquals("OPEN", String(bytes, 0, 4))
        assertEquals(AdbMessage.HEADER + 8, bytes.size)
        val read = AdbMessage.read(ByteArrayInputStream(bytes))
        assertEquals(AdbMessage.OPEN, read.command)
        assertEquals(1, read.arg0)
        assertEquals(2, read.arg1)
        assertArrayEquals("exec:id\u0000".toByteArray(), read.data)
    }

    @Test fun otherProtocolsAndCutMessagesAreRefused() {
        assertThrows(IOException::class.java) { AdbMessage.read(ByteArrayInputStream("HTTP/1.1 400 Bad Request\r\n".toByteArray())) }
        val bytes = AdbMessage(AdbMessage.WRTE, 1, 2, ByteArray(10)).encode()
        assertThrows(EOFException::class.java) { AdbMessage.read(ByteArrayInputStream(bytes.copyOf(bytes.size - 1))) }
    }
}
