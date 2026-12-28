package app.shizutalk.wireless

import java.security.MessageDigest
import java.security.SecureRandom

object Handover {
    const val METHOD = "hand"
    const val BINDER = "binder"
    const val BUILD = "build"
    const val RECORDING = "recording"
    const val ACCEPTED = "accepted"
    const val APP = "app"

    const val TOKEN_ENV = "SHIZUTALK_TOKEN"
    const val UID_ENV = "SHIZUTALK_UID"

    private const val TOKEN_BYTES = 24
    private const val KEPT_TOKENS = 2
    private val TOKEN = Regex("[0-9a-f]{${TOKEN_BYTES * 2}}")

    data class Offer(val build: Int, val recording: Boolean)

    fun authority(packageName: String) = "$packageName.access"

    fun newToken(random: SecureRandom = SecureRandom()): String =
        ByteArray(TOKEN_BYTES).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    fun isToken(value: String?): Boolean = value != null && TOKEN.matches(value)

    fun known(tokens: List<String>, offered: String?): Boolean {
        val bytes = offered?.takeIf { it.isNotEmpty() }?.toByteArray() ?: return false
        return tokens.any { MessageDigest.isEqual(it.toByteArray(), bytes) }
    }

    fun remember(tokens: List<String>, fresh: String): List<String> = (listOf(fresh) + tokens).distinct().take(KEPT_TOKENS)

    fun takes(current: Offer?, incoming: Offer, installed: Int): Boolean = when {
        current == null -> true
        current.recording -> false
        incoming.recording -> true
        else -> current.build != installed && incoming.build == installed
    }

    fun command(uid: Int, apk: String, main: String): String {
        val environment = "$TOKEN_ENV=\"\$token\" $UID_ENV=$uid CLASSPATH=${quote(apk)}"
        val process = "app_process /system/bin --nice-name=shizutalk_access $main </dev/null >/dev/null 2>&1 & echo started"
        return "read -r token; $environment setsid sh -c ${quote(process)}; echo done"
    }

    internal fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
}
