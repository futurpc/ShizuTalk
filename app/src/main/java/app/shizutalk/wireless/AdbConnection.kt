package app.shizutalk.wireless

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager

class AdbMessage(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray = ByteArray(0)) {
    companion object {
        const val CNXN = 0x4e584e43
        const val STLS = 0x534c5453
        const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f
        const val WRTE = 0x45545257
        const val CLSE = 0x45534c43
        const val AUTH = 0x48545541
        const val HEADER = 24
        const val MAX_DATA = 1024 * 1024

        fun read(input: InputStream): AdbMessage {
            val source = DataInputStream(input)
            val header = ByteBuffer.wrap(ByteArray(HEADER).also(source::readFully)).order(ByteOrder.LITTLE_ENDIAN)
            val command = header.int
            val arg0 = header.int
            val arg1 = header.int
            val size = header.int
            header.int
            if (header.int != command.inv() || size !in 0..MAX_DATA) throw IOException("Not an adb message")
            return AdbMessage(command, arg0, arg1, ByteArray(size).also(source::readFully))
        }
    }

    fun encode(): ByteArray = ByteBuffer.allocate(HEADER + data.size).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(command).putInt(arg0).putInt(arg1).putInt(data.size)
        .putInt(data.sumOf { it.toInt() and 0xff })
        .putInt(command.inv())
        .put(data)
        .array()
}

class AdbRefused(cause: Throwable? = null) : IOException("This phone does not know the key of ShizuTalk", cause)

class AdbConnection private constructor(private val socket: Socket, private val source: InputStream, private val output: OutputStream) : Closeable {
    companion object {
        private const val VERSION = 0x01000001
        private const val TLS_VERSION = 0x01000000
        private const val BANNER = "host::features=shell_v2,cmd\u0000"
        private const val CONNECT_MS = 3_000
        private const val READ_MS = 10_000

        val thisPhone: InetAddress = InetAddress.getByAddress("localhost", byteArrayOf(127, 0, 0, 1))

        fun open(port: Int, key: AdbKey): AdbConnection {
            val plain = Socket()
            try {
                plain.connect(InetSocketAddress(thisPhone, port), CONNECT_MS)
                plain.soTimeout = READ_MS
                plain.tcpNoDelay = true
                plain.getOutputStream().write(AdbMessage(AdbMessage.CNXN, VERSION, AdbMessage.MAX_DATA, BANNER.toByteArray()).encode())
                if (AdbMessage.read(plain.getInputStream()).command != AdbMessage.STLS) throw IOException("Not a wireless debugging port")
                plain.getOutputStream().write(AdbMessage(AdbMessage.STLS, TLS_VERSION, 0).encode())
                val secure = context(key).socketFactory.createSocket(plain, thisPhone.hostAddress, port, true) as SSLSocket
                val hello = try {
                    secure.startHandshake()
                    AdbMessage.read(secure.inputStream)
                } catch (e: SSLException) {
                    throw AdbRefused(e)
                }
                if (hello.command != AdbMessage.CNXN) throw AdbRefused()
                return AdbConnection(secure, secure.inputStream, secure.outputStream)
            } catch (e: Throwable) {
                runCatching { plain.close() }
                throw e
            }
        }

        private fun context(key: AdbKey) = SSLContext.getInstance("TLSv1.3").apply {
            init(arrayOf(OwnKey(key)), arrayOf(LoopbackPeer), SecureRandom())
        }
    }

    fun run(command: String, input: String): String {
        val local = 1
        send(AdbMessage(AdbMessage.OPEN, local, 0, "exec:$command\u0000".toByteArray()))
        val answer = ByteArrayOutputStream()
        var sent = false
        while (true) {
            val message = AdbMessage.read(source)
            if (message.arg1 != local) continue
            when (message.command) {
                AdbMessage.OKAY -> if (!sent) {
                    sent = true
                    send(AdbMessage(AdbMessage.WRTE, local, message.arg0, input.toByteArray()))
                }
                AdbMessage.WRTE -> {
                    answer.write(message.data)
                    send(AdbMessage(AdbMessage.OKAY, local, message.arg0))
                }
                AdbMessage.CLSE -> {
                    if (message.arg0 != 0) send(AdbMessage(AdbMessage.CLSE, local, message.arg0))
                    return answer.toString("UTF-8")
                }
            }
        }
    }

    private fun send(message: AdbMessage) {
        output.write(message.encode())
        output.flush()
    }

    override fun close() {
        runCatching { socket.close() }
    }

    private class OwnKey(private val key: AdbKey) : X509ExtendedKeyManager() {
        private val alias = "adb"

        override fun chooseClientAlias(keyTypes: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String = alias
        override fun chooseEngineClientAlias(keyTypes: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?): String = alias
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf(alias)
        override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(key.certificate)
        override fun getPrivateKey(alias: String?): PrivateKey = key.private
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
    }

    @Suppress("CustomX509TrustManager", "TrustAllX509TrustManager")
    private object LoopbackPeer : X509ExtendedTrustManager() {
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = Unit
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = refuse()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = refuse()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = refuse()
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

        private fun refuse() {
            throw java.security.cert.CertificateException("Only connects out")
        }
    }
}
