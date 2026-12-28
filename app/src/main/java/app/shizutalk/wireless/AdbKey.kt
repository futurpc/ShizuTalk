package app.shizutalk.wireless

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

class AdbKey internal constructor(val private: PrivateKey, val public: RSAPublicKey, val certificate: X509Certificate) {
    companion object {
        private const val BITS = 2048
        private const val NAME = "ShizuTalk"
        private const val PEER_INFO_SIZE = 8192
        private const val PEER_IS_RSA_KEY: Byte = 0

        @Volatile private var instance: AdbKey? = null

        fun get(context: Context): AdbKey = instance ?: synchronized(this) {
            instance ?: load(File(context.noBackupFilesDir, "adb_key")).also { instance = it }
        }

        internal fun load(file: File): AdbKey {
            runCatching { file.readBytes() }.getOrNull()?.let { saved -> runCatching { of(saved) }.getOrNull() }?.let { return it }
            val fresh = generate()
            val temp = File(file.path + ".new")
            temp.writeBytes(fresh.private.encoded)
            check(temp.renameTo(file)) { "The key could not be saved" }
            return fresh
        }

        internal fun generate(): AdbKey {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(BITS) }.generateKeyPair()
            return of(pair.private.encoded)
        }

        private fun of(encoded: ByteArray): AdbKey {
            val factory = KeyFactory.getInstance("RSA")
            val private = factory.generatePrivate(PKCS8EncodedKeySpec(encoded)) as RSAPrivateCrtKey
            val public = factory.generatePublic(RSAPublicKeySpec(private.modulus, private.publicExponent)) as RSAPublicKey
            return AdbKey(private, public, SelfSigned.certificate(NAME, public, private))
        }

        internal fun wireFormat(key: RSAPublicKey): ByteArray {
            val size = BITS / 8
            val word = BigInteger.ONE.shiftLeft(32)
            val inverse = word - key.modulus.modInverse(word)
            val square = BigInteger.ONE.shiftLeft(BITS * 2).mod(key.modulus)
            return ByteBuffer.allocate(4 + 4 + size + size + 4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(size / 4)
                .putInt(inverse.toInt())
                .put(littleEndian(key.modulus, size))
                .put(littleEndian(square, size))
                .putInt(key.publicExponent.toInt())
                .array()
        }

        private fun littleEndian(value: BigInteger, size: Int): ByteArray {
            val bytes = value.toByteArray()
            return ByteArray(size) { i -> bytes.getOrElse(bytes.size - 1 - i) { 0 } }
        }
    }

    val peerInfo: ByteArray
        get() {
            val text = Base64.getEncoder().encodeToString(wireFormat(public)) + " $NAME"
            return byteArrayOf(PEER_IS_RSA_KEY).plus(text.toByteArray()).copyOf(PEER_INFO_SIZE)
        }
}

internal object SelfSigned {
    private const val INTEGER = 0x02
    private const val BIT_STRING = 0x03
    private const val NULL = 0x05
    private const val OID = 0x06
    private const val UTF8 = 0x0c
    private const val GENERALIZED_TIME = 0x18
    private const val SEQUENCE = 0x30
    private const val SET = 0x31
    private const val VERSION = 0xa0

    private val SHA256_WITH_RSA = byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b)
    private val COMMON_NAME = byteArrayOf(0x55, 0x04, 0x03)

    fun certificate(name: String, public: PublicKey, private: PrivateKey): X509Certificate {
        val algorithm = der(SEQUENCE, der(OID, SHA256_WITH_RSA), der(NULL))
        val subject = der(SEQUENCE, der(SET, der(SEQUENCE, der(OID, COMMON_NAME), der(UTF8, name.toByteArray()))))
        val validity = der(SEQUENCE, time("20200101000000Z"), time("20991231235959Z"))
        val body = der(
            SEQUENCE,
            der(VERSION, der(INTEGER, byteArrayOf(2))),
            der(INTEGER, byteArrayOf(1)),
            algorithm, subject, validity, subject, public.encoded,
        )
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(private)
            update(body)
            sign()
        }
        val encoded = der(SEQUENCE, body, algorithm, der(BIT_STRING, byteArrayOf(0), signature))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(encoded)) as X509Certificate
    }

    private fun time(value: String) = der(GENERALIZED_TIME, value.toByteArray())

    internal fun der(tag: Int, vararg parts: ByteArray): ByteArray {
        val size = parts.sumOf { it.size }
        val length = when {
            size < 0x80 -> byteArrayOf(size.toByte())
            size < 0x100 -> byteArrayOf(0x81.toByte(), size.toByte())
            else -> byteArrayOf(0x82.toByte(), (size shr 8).toByte(), size.toByte())
        }
        return parts.fold(byteArrayOf(tag.toByte()) + length) { all, part -> all + part }
    }
}
