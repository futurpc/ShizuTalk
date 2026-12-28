package app.shizutalk.drive

import android.content.SharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPrefs : SharedPreferences {
    val values = HashMap<String, Any?>()

    override fun getAll(): MutableMap<String, *> = HashMap(values)
    override fun getString(key: String, defValue: String?): String? = values[key] as String? ?: defValue
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String, defValue: Int): Int = values[key] as Int? ?: defValue
    override fun getLong(key: String, defValue: Long): Long = values[key] as Long? ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = values[key] as Float? ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as Boolean? ?: defValue
    override fun contains(key: String): Boolean = key in values
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val puts = HashMap<String, Any?>()
        private val removes = HashSet<String>()
        override fun putString(key: String, value: String?): SharedPreferences.Editor = also { puts[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = also { puts[key] = values }
        override fun putInt(key: String, value: Int): SharedPreferences.Editor = also { puts[key] = value }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = also { puts[key] = value }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = also { puts[key] = value }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = also { puts[key] = value }
        override fun remove(key: String): SharedPreferences.Editor = also { removes += key }
        override fun clear(): SharedPreferences.Editor = also { removes += values.keys }
        override fun commit(): Boolean {
            apply()
            return true
        }
        override fun apply() {
            removes.forEach { values.remove(it) }
            puts.forEach { (k, v) -> if (v == null) values.remove(k) else values[k] = v }
        }
    }
}

class DrivePrefsTest {
    private val store = MemoryPrefs()
    private val prefs = DrivePrefs(store)

    @Test
    fun theFirstConnectTurnsBackupOn() {
        prefs.markConnected("someone@example.com")
        assertTrue(prefs.connected)
        assertTrue(prefs.enabled)
        assertTrue(prefs.active)
    }

    @Test
    fun reconnectingKeepsBackupOffWhenTheUserSwitchedItOff() {
        prefs.markConnected("someone@example.com")
        prefs.enabled = false
        prefs.disconnect()
        assertFalse(prefs.connected)
        assertFalse(prefs.active)
        prefs.markConnected("someone@example.com")
        assertTrue(prefs.connected)
        assertFalse(prefs.enabled)
    }

    @Test
    fun reconnectingKeepsBackupOnWhenItWasOn() {
        prefs.markConnected("someone@example.com")
        prefs.disconnect()
        assertFalse(prefs.active)
        prefs.markConnected("someone@example.com")
        assertTrue(prefs.enabled)
        assertTrue(prefs.active)
    }

    @Test
    fun anInstallThatConnectedBeforeThisFlagExistedIsNotSwitchedOn() {
        store.values["connected"] = false
        store.values["enabled"] = false
        prefs.markConnected("someone@example.com")
        assertFalse(prefs.enabled)
    }

    @Test
    fun aRefreshedSignInDoesNotTouchTheSwitch() {
        prefs.markConnected("someone@example.com")
        prefs.enabled = false
        prefs.needsReconnect = true
        prefs.markConnected("someone@example.com")
        assertFalse(prefs.enabled)
        assertFalse(prefs.needsReconnect)
    }
}
