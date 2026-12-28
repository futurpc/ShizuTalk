package app.shizutalk.calls

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class CallAppsTest {
    private val waits = longArrayOf(0, 1, 1, 1, 1)

    @Test fun aFailingLookupOrSaveNeverEscapesTheWatcher() = runBlocking {
        val tries = AtomicInteger()
        CallApps.retry(waits) {
            tries.incrementAndGet()
            throw IOException("No space left on device")
        }
        assertEquals(waits.size, tries.get())
        var errors = 0
        CallApps.retry(waits) {
            if (tries.incrementAndGet() % 2 == 0) {
                errors++
                throw OutOfMemoryError("big dump")
            }
            false
        }
        assertTrue(errors > 0)
    }

    @Test fun theWatcherStopsOnceItHasAnAnswer() = runBlocking {
        val tries = AtomicInteger()
        CallApps.retry(waits) { tries.incrementAndGet() == 2 }
        assertEquals(2, tries.get())
    }

    @Test fun cancellingTheWatcherStillCancels() = runBlocking {
        val reached = AtomicInteger()
        val job = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            CallApps.retry(waits) {
                reached.incrementAndGet()
                awaitCancellation()
            }
            reached.addAndGet(100)
        }
        while (reached.get() == 0) Thread.sleep(1)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertEquals(1, reached.get())
    }

    @Test fun foundNamesStayCachedAndMissesExpire() {
        var now = 0L
        val lookups = CallApps.Lookups<String>(30_000) { now }
        val loads = AtomicInteger()
        assertEquals("WhatsApp", lookups.get("com.whatsapp") { loads.incrementAndGet(); "WhatsApp" })
        now = 10_000_000
        assertEquals("WhatsApp", lookups.get("com.whatsapp") { loads.incrementAndGet(); "Other" })
        assertEquals(1, loads.get())

        var installed = false
        val label = { loads.incrementAndGet(); if (installed) "Talkie" else null }
        assertNull(lookups.get("io.talkie") { label() })
        assertTrue(lookups.known("io.talkie"))
        now += 10_000
        assertNull(lookups.get("io.talkie") { label() })
        assertEquals(2, loads.get())
        installed = true
        now += 30_000
        assertFalse(lookups.known("io.talkie"))
        assertEquals("Talkie", lookups.get("io.talkie") { label() })
        assertEquals("Talkie", lookups.peek("io.talkie"))
        assertEquals(3, loads.get())
    }

    @Test fun theCallLogFallsBackToTheOldColumns() {
        var plainCalls = 0
        assertEquals("plain", CallLogLookup.firstThatWorks<String>({ throw IllegalArgumentException("Invalid column subscription_component_name") }, { plainCalls++; "plain" }))
        assertEquals(1, plainCalls)
        assertEquals("full", CallLogLookup.firstThatWorks<String>({ "full" }, { plainCalls++; "plain" }))
        assertNull(CallLogLookup.firstThatWorks<String>({ null }, { plainCalls++; "plain" }))
        assertEquals(1, plainCalls)
        assertNull(CallLogLookup.firstThatWorks<String>({ throw SecurityException("no") }, { throw IllegalStateException("closed") }))
    }

    private val labels = mapOf(
        "com.whatsapp" to "WhatsApp",
        "com.google.android.gm" to "Gmail",
        "com.google.android.apps.messaging" to "Messages",
        "com.discord" to "discord",
        "com.microsoft.teams" to "Teams",
    )
    private val dialers = setOf("com.google.android.dialer", "com.truecaller")
    private val ignored = { pkg: String -> CallAppRules.isSystem(pkg, "app.shizutalk") || pkg in dialers }

    private fun choices(known: List<String>, installed: Set<String>, services: List<String>) =
        CallAppRules.choices(known, services, { it in installed }, ignored) { labels[it] ?: CallAppNames.fallback(it) }

    @Test fun theListHasInstalledCallingAppsAndCallServicesOnceEach() {
        val known = listOf("com.whatsapp", "org.telegram.messenger", "com.google.android.gm", "com.viber.voip")
        val services = listOf(
            "com.google.android.gm", "android", "com.android.phone", "com.google.android.bluetooth",
            "com.google.android.apps.messaging", "com.whatsapp", "com.google.android.apps.messaging",
        )
        assertEquals(
            listOf("com.google.android.gm", "com.google.android.apps.messaging", "com.whatsapp"),
            choices(known, setOf("com.whatsapp", "com.google.android.gm"), services),
        )
    }

    @Test fun theListLeavesOutShizuTalkTheDialersAndSystemPackages() {
        val services = listOf(
            "app.shizutalk", "app.shizutalk.debug", "com.google.android.dialer", "com.truecaller", "com.android.server.telecom",
            "com.samsung.android.incallui", "com.android.ims.rcsservice", "com.qualcomm.qti.telephonyservice", " ", "",
            "com.microsoft.teams",
        )
        assertEquals(listOf("com.microsoft.teams"), choices(emptyList(), emptySet(), services))
        assertEquals(listOf("com.microsoft.teams"), choices(listOf("com.truecaller"), setOf("com.truecaller"), services))
    }

    @Test fun theListIsSortedByNameWhateverTheCase() {
        val known = listOf("com.whatsapp", "com.discord", "com.microsoft.teams")
        assertEquals(
            listOf("com.discord", "com.microsoft.teams", "com.whatsapp"),
            choices(known, known.toSet(), emptyList()),
        )
    }

    @Test fun noCallingAppsGivesAnEmptyList() {
        assertEquals(emptyList<String>(), choices(CallAppNames.knownPackages().toList(), emptySet(), listOf("android", "com.android.phone")))
    }

    @Test fun theManifestCanSeeEveryKnownCallingAppAndNothingBroader() {
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }.readText()
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        val listed = Regex("<package android:name=\"([^\"]+)\"").findAll(queries).map { it.groupValues[1] }.toSet()
        assertTrue(CallAppNames.knownPackages().isNotEmpty())
        assertEquals(emptySet<String>(), CallAppNames.knownPackages() - listed)
        assertTrue(queries.contains("android.telecom.ConnectionService"))
        assertFalse(queries.contains("android.intent.category.LAUNCHER"))
        assertFalse(queries.contains("android.intent.action.MAIN"))
    }
}
