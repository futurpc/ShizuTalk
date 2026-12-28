package app.shizutalk.wireless

import android.os.ParcelFileDescriptor
import java.net.InetSocketAddress
import java.net.Socket

object AdbPairing {
    enum class Outcome { PAIRED, NO_CONNECTION, WRONG_CODE }

    private const val CODE_LENGTH = 6
    private const val CONNECT_MS = 3_000

    init {
        System.loadLibrary("shizutalk_pairing")
    }

    fun pair(port: Int, code: String, key: AdbKey): Outcome = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(AdbConnection.thisPhone, port), CONNECT_MS)
            ParcelFileDescriptor.fromSocket(socket).use { fd ->
                Outcome.entries.getOrElse(pair(fd.fd, code.toByteArray(), key.certificate.encoded, key.private.encoded, key.peerInfo)) { Outcome.NO_CONNECTION }
            }
        }
    } catch (e: java.io.IOException) {
        Outcome.NO_CONNECTION
    }

    private external fun pair(fd: Int, code: ByteArray, certificate: ByteArray, privateKey: ByteArray, peerInfo: ByteArray): Int

    object Code {
        fun clean(typed: CharSequence?): String? = typed?.toString().orEmpty()
            .mapNotNull { Character.digit(it, 10).takeIf { digit -> digit >= 0 } }
            .joinToString("")
            .takeIf { it.length == CODE_LENGTH }
    }
}
