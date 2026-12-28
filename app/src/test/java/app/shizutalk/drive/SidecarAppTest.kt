package app.shizutalk.drive

import app.shizutalk.data.Folder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarAppTest {
    private val folders = listOf(Folder("f1", "Work", 0))

    @Test
    fun theAppTagSurvivesABackupAndRestore() {
        val call = Samples.call("20261208-220501").copy(appPackage = "com.whatsapp", number = null, name = null)
        val bytes = Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders))
        val decoded = Sidecar.decode(bytes)!!
        assertEquals("com.whatsapp", decoded.appPackage)
        val restored = decoded.toRecord(RemoteFile("a1", size = 10), RemoteFile("m1"), Sidecar.md5(bytes), null)
        assertEquals("com.whatsapp", restored.appPackage)
    }

    @Test
    fun anUntaggedCallWritesTheSameSidecarAsBefore() {
        val text = Sidecar.encode(Sidecar.of(Samples.call("20261208-101500"), null, folders)).decodeToString()
        assertFalse(text.contains("appPackage"))
    }

    @Test
    fun anOlderSidecarRestoresWithoutATag() {
        val old = """{"format":"shizutalk-call","version":1,"id":"20261130-091500","number":"+15550100","startedAt":1,"audioFile":"20261130-091500.ogg"}"""
        val decoded = Sidecar.decode(old.encodeToByteArray())!!
        assertNull(decoded.appPackage)
        assertNull(decoded.toRecord(null, RemoteFile("m1"), "md5", null).appPackage)
    }
}
