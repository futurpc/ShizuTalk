package app.shizutalk.server

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ServerProblem { KEY, NETWORK, REFUSED }

class ServerPrefs private constructor(private val prefs: SharedPreferences, private val sent: SharedPreferences) {
    companion object {
        private const val ALIAS = "my-server"
        private const val STORE = "AndroidKeyStore"
        private const val CIPHER = "AES/GCM/NoPadding"
        @Volatile private var instance: ServerPrefs? = null

        fun get(context: Context): ServerPrefs = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                ServerPrefs(app.getSharedPreferences("my_server", Context.MODE_PRIVATE), app.getSharedPreferences("my_server_sent", Context.MODE_PRIVATE))
            }.also { instance = it }
        }
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun changed() { _version.value++ }

    val address: String? get() = prefs.getString("address", null)
    val connected: Boolean get() = address != null && prefs.contains("key")
    val active: Boolean get() = connected && enabled

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) { prefs.edit().putBoolean("enabled", v).apply(); changed() }

    val lastSent: Long get() = prefs.getLong("lastSent", 0L)

    var problem: ServerProblem?
        get() = prefs.getString("problem", null)?.let { name -> ServerProblem.entries.firstOrNull { it.name == name } }
        set(v) { if (v != problem) { prefs.edit().putString("problem", v?.name).putLong("problemSince", System.currentTimeMillis()).apply(); changed() } }

    val problemSince: Long get() = prefs.getLong("problemSince", 0L)

    var alertedAt: Long
        get() = prefs.getLong("alertedAt", 0L)
        set(v) { prefs.edit().putLong("alertedAt", v).apply() }

    val key: String?
        get() = prefs.getString("key", null)?.let { saved ->
            runCatching {
                val bytes = Base64.getDecoder().decode(saved)
                val cipher = Cipher.getInstance(CIPHER)
                cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12))
                cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
            }.getOrNull()
        }

    fun connect(address: String, key: String) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val saved = Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(key.encodeToByteArray()))
        if (address != this.address) sent.edit().clear().apply()
        prefs.edit().putString("address", address).putString("key", saved).putBoolean("enabled", true).remove("problem").apply()
        changed()
    }

    fun disconnect() {
        prefs.edit().clear().apply()
        sent.edit().clear().apply()
        changed()
    }

    fun sentText(id: String): String? = sent.getString(id, null)

    val sentCount: Int get() = sent.all.size

    fun markSent(texts: Map<String, String>) {
        sent.edit().apply { texts.forEach { (id, hash) -> putString(id, hash) } }.apply()
        prefs.edit().putLong("lastSent", System.currentTimeMillis()).remove("problem").apply()
        changed()
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }
}
