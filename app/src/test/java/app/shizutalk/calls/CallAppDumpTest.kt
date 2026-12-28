package app.shizutalk.calls

import app.shizutalk.calls.CallAppRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallAppDumpTest {
    private val own = "app.shizutalk.debug"
    private val dialer = "com.google.android.dialer"
    private val ignored: (String) -> Boolean = { CallAppRules.isSystem(it, own) || it == dialer }
    private val meet = "com.google.android.apps.tachyon"
    private val uids = mapOf(10219 to listOf("com.example.voiptest"), 10221 to listOf(own), 10202 to listOf("com.whatsapp"), 10201 to listOf(meet))
    private val packagesFor: (Int) -> List<String> = { uids[it].orEmpty() }

    private fun decide(audio: String, telecom: String = "", packages: (Int) -> List<String> = packagesFor): Verdict =
        CallAppRules.decide(CallAppDump.audio(audio), CallAppDump.telecom(telecom), ignored, packages)

    private fun fixture(name: String): String = javaClass.getResource("/callapps/$name")!!.readText()

    private val staleMeetSession = "      CommSess{uid=10201, created=Jan 1, 2026 4:00:00 PM, attr=phac, comm, , callId=00000000-0000-0000-0000-000000000001, duration=20000}"
    private val liveWhatsApp = "    [Call id=00000000-0000-0000-0000-000000000002, state=ACTIVE, tpac=ComponentInfo{com.whatsapp/androidx.core.telecom.CallsManager}, ***, UserHandle{0}, cmgr=null, handle=tel:***, vidst=A, childs(0), has_parent(false), cap=[], prop=[ self_mng]], voip=true"

    private fun pixelAudio(mode: String, sessions: List<String>, owner: List<String> = emptyList()) = listOf(
        "  AudioModeSessions:",
    ) + sessions.ifEmpty { listOf("    None") } + listOf(
        "    01-01 10:00:00:000 [aaaa] create: actual=uid=1000 pid=1500 pkg=com.android.server.telecom onBehalfOf=uid=10202 pid=-1 pkg=null token=android.media.AudioManager\$6@100aaaa reqMode=MODE_IN_COMMUNICATION (3) isDisplayActive=true noFocusModes=[0, 4]",
        "",
        "## Audio mode: ",
        "- Requested mode = $mode",
        "- Actual mode = $mode",
        "- Mode change count = 11",
        "- Mode owner: ",
    ) + owner.ifEmpty {
        listOf("  - Mode: $mode", "  - Binder: android.os.Binder@a0a0a0a", "  - Pid: 1500", "  - Uid: 1000", "  - Package: com.android.server.telecom")
    } + listOf("- Mode owner stack: ", "   Empty", "", "## Routing events")

    private val idleAudio = """
        Audio mode:
        - Requested mode = MODE_NORMAL
        - Actual mode = MODE_NORMAL
        - Mode owner:
           None
        - Mode owner stack:
           Empty

        Audio routes:
          mAudioModeOwner: AudioModeInfo: mMode=MODE_NORMAL, mPid=0, mUid=0
    """.trimIndent()

    private fun requester(mode: String, pid: Int, uid: Int, pkg: String, binder: String) = """
          - Mode: $mode
          - Binder: android.os.$binder
          - Pid: $pid
          - Uid: $uid
          - Package: $pkg
          - Privileged: ${uid < 10000}
          - Active: true
            Playback active: ${uid >= 10000}
            Recording active: ${uid >= 10000}
          - update time: 01-01 11:00:00:000
    """.trimIndent().prependIndent("  ")

    private fun audio(mode: String, pid: Int, uid: Int, pkg: String, binder: String = "BinderProxy@b0b0b0b") = """
        |Audio mode:
        |- Requested mode = $mode
        |- Actual mode = $mode
        |- Mode owner:
        |${requester(mode, pid, uid, pkg, binder)}
        |- Mode owner stack:
        |  Requester # 1:
        |${requester(mode, pid, uid, pkg, binder)}
        |
        |Audio routes:
        |  mAudioModeOwner: AudioModeInfo: mMode=$mode, mPid=$pid, mUid=$uid
    """.trimMargin()

    private val appAudio = audio("MODE_IN_COMMUNICATION", 4295, 10219, "com.example.voiptest")
    private val appTelecom = "        CommSess{uid=10219, created=Jan 1, 2026 10:02:47 PM, attr=phac, ap, , callId=none, duration=1}"

    private val selfManagedAudio = audio("MODE_IN_COMMUNICATION", 663, 1000, "com.android.server.telecom", "Binder@a0a0a0a")
    private val selfManagedTelecom = """
        |    [Call id=TC@3, state=ACTIVE, tpac=ComponentInfo{com.example.voiptest/com.example.voiptest.Svc}, ***, UserHandle{0}, cmgr=ComponentInfo{com.example.voiptest/com.example.voiptest.Svc}, ***, UserHandle{0}, handle=tel:*******, vidst=A, childs(0), has_parent(false), cap=[], prop=[ self_mng]], voip=true
        |    [Call id=TC@3, state=ACTIVE, tpac=ComponentInfo{com.example.voiptest/com.example.voiptest.Svc}, ***, UserHandle{0}, cmgr=ComponentInfo{com.example.voiptest/com.example.voiptest.Svc}, ***, UserHandle{0}, handle=tel:*******, vidst=A, childs(0), has_parent(false), cap=[], prop=[ self_mng]], voip=true
        |          CommSess{uid=10219, created=Jan 1, 2026 10:02:50 PM, attr=phac, ap, , callId=TC@3, duration=3}
    """.trimMargin()

    private val cellularAudio = audio("MODE_IN_CALL", 663, 1000, "com.android.server.telecom", "Binder@a0a0a0a")
    private val cellularTelecom = """
        |    [Call id=TC@2, state=ACTIVE, tpac=ComponentInfo{com.android.phone/com.android.services.telephony.TelephonyConnectionService}, 1, UserHandle{0}, cmgr=ComponentInfo{com.android.phone/com.android.services.telephony.TelephonyConnectionService}, 1, UserHandle{0}, handle=tel:*******, vidst=A, childs(0), has_parent(false), cap=[ hld sup_hld mut !v2a spd_aud], prop=[]], voip=false
        |    [Call id=TC@2, state=ACTIVE, tpac=ComponentInfo{com.android.phone/com.android.services.telephony.TelephonyConnectionService}, 1, UserHandle{0}, cmgr=ComponentInfo{com.android.phone/com.android.services.telephony.TelephonyConnectionService}, 1, UserHandle{0}, handle=tel:*******, vidst=A, childs(0), has_parent(false), cap=[ hld sup_hld mut !v2a spd_aud], prop=[]], voip=false
    """.trimMargin()

    private val ownPlaybackAudio = audio("MODE_IN_COMMUNICATION", 4991, 10221, own)

    @Test fun idleReadsAsNormalWithNoOwner() {
        val parsed = CallAppDump.audio(idleAudio)
        assertEquals("MODE_NORMAL", parsed.mode)
        assertTrue(parsed.requesters.isEmpty())
        assertEquals(Verdict.Unknown, decide(idleAudio))
    }

    @Test fun anAppHoldingCommunicationModeIsTheCallApp() {
        val parsed = CallAppDump.audio(appAudio)
        assertEquals("MODE_IN_COMMUNICATION", parsed.mode)
        assertEquals(CallAppDump.Requester("MODE_IN_COMMUNICATION", 10219, "com.example.voiptest"), parsed.requesters.first())
        assertEquals(Verdict.App("com.example.voiptest"), decide(appAudio, appTelecom))
    }

    @Test fun aUidWithoutAPackageLineIsResolved() {
        val noPackage = appAudio.lines().filterNot { it.contains("- Package:") }.joinToString("\n")
        assertEquals(Verdict.App("com.example.voiptest"), decide(noPackage))
    }

    @Test fun onlyTheCompactOwnerLineIsEnough() {
        val compact = "  mAudioModeOwner: AudioModeInfo: mMode=MODE_IN_COMMUNICATION, mPid=4295, mUid=10202"
        assertEquals("MODE_IN_COMMUNICATION", CallAppDump.audio(compact).mode)
        assertEquals(Verdict.App("com.whatsapp"), decide(compact))
    }

    @Test fun anOwnerOnOneLineIsRead() {
        val inline = """
            Audio mode:
            - Actual mode = MODE_IN_COMMUNICATION
            - Mode owner: uid=10202 pid=8123 mode=MODE_IN_COMMUNICATION package=com.whatsapp
        """.trimIndent()
        assertEquals(CallAppDump.Requester("MODE_IN_COMMUNICATION", 10202, "com.whatsapp"), CallAppDump.audio(inline).requesters.first())
        assertEquals(Verdict.App("com.whatsapp"), decide(inline))
    }

    @Test fun aSelfManagedCallIsNamedByTelecomWhenTelecomOwnsTheMode() {
        val telecom = CallAppDump.telecom(selfManagedTelecom)
        assertEquals(listOf(CallAppDump.TelecomCall("TC@3", "ACTIVE", "com.example.voiptest")), telecom.calls)
        assertEquals(Verdict.App("com.example.voiptest"), decide(selfManagedAudio, selfManagedTelecom))
    }

    @Test fun aWatchdogSessionAloneNeverNamesTheApp() {
        assertEquals(Verdict.Unknown, decide(selfManagedAudio, appTelecom))
        assertEquals(Verdict.Unknown, decide(selfManagedAudio, staleMeetSession))
    }

    @Test fun aStaleMeetSessionDoesNotNameAWhatsAppCall() {
        assertEquals(Verdict.App("com.whatsapp"), decide(selfManagedAudio, staleMeetSession + "\n" + liveWhatsApp))
        assertEquals(Verdict.App("com.whatsapp"), decide(selfManagedAudio, liveWhatsApp + "\n" + staleMeetSession))
        assertEquals(listOf("com.whatsapp"), CallAppDump.telecom(staleMeetSession + "\n" + liveWhatsApp).calls.map { it.packageName })
    }

    @Test fun theIdlePixelGivesNoTag() {
        val raw = CallAppDump.audio(fixture("audio-idle.txt"))
        assertEquals("MODE_NORMAL", raw.mode)
        assertTrue(raw.requesters.isEmpty())
        val short = CallAppDump.audio(fixture("audio-idle-short.txt"))
        assertEquals("MODE_NORMAL", short.mode)
        assertTrue(short.requesters.isEmpty())
        val telecom = fixture("telecom-idle-watchdog.txt")
        assertTrue(CallAppDump.telecom(telecom).calls.isEmpty())
        assertEquals(Verdict.Unknown, decide(fixture("audio-idle.txt"), telecom))
        assertEquals(Verdict.Unknown, decide(fixture("audio-idle-short.txt"), telecom))
    }

    @Test fun thePixelHistoryNeverNamesAnApp() {
        val history = fixture("audio-idle.txt").replace("MODE_NORMAL", "MODE_IN_COMMUNICATION")
        assertEquals("MODE_IN_COMMUNICATION", CallAppDump.audio(history).mode)
        assertEquals(Verdict.Unknown, decide(history, fixture("telecom-idle-watchdog.txt")))
        assertEquals(Verdict.Unknown, decide(pixelAudio("MODE_IN_COMMUNICATION", emptyList()).joinToString("\n")))
        val unstamped = pixelAudio("MODE_IN_COMMUNICATION", listOf("    [aaaa] create: actual=uid=1000 pid=1500 pkg=com.android.server.telecom onBehalfOf=uid=10202 pid=-1 pkg=null reqMode=MODE_IN_COMMUNICATION (3)"))
        assertEquals(Verdict.Unknown, decide(unstamped.joinToString("\n")))
        val afterEvents = listOf("  AudioModeSessions:", "    None", "  AudioModeSession events:", "    [aaaa] actual=uid=1000 pkg=com.android.server.telecom onBehalfOf=uid=10202 pid=-1 pkg=null") +
            pixelAudio("MODE_IN_COMMUNICATION", emptyList()).drop(4)
        assertEquals(Verdict.Unknown, decide(afterEvents.joinToString("\n")))
    }

    @Test fun anActiveSessionNamesTheAppTelecomActsFor() {
        val active = "    [bbbb] actual=uid=1000 pid=1500 pkg=com.android.server.telecom onBehalfOf=uid=10201 pid=-1 pkg=null token=android.media.AudioManager\$6@1bbbb reqMode=MODE_IN_COMMUNICATION (3) isDisplayActive=true"
        val audio = pixelAudio("MODE_IN_COMMUNICATION", listOf(active)).joinToString("\n")
        val session = CallAppDump.audio(audio).requesters.single { it.behalfUid != null }
        assertEquals(CallAppDump.Requester("MODE_IN_COMMUNICATION", 1000, "com.android.server.telecom", 10201, null), session)
        assertEquals(Verdict.App(meet), decide(audio))
        assertEquals(Verdict.App(meet), decide(audio, staleMeetSession))
        assertEquals(Verdict.App("com.whatsapp"), decide(audio, liveWhatsApp))
        val named = active.replace("pid=-1 pkg=null", "pid=-1 pkg=$meet")
        assertEquals(Verdict.App(meet), decide(pixelAudio("MODE_IN_COMMUNICATION", listOf(named)).joinToString("\n")) { emptyList() })
        assertEquals(Verdict.Cellular, decide(pixelAudio("MODE_IN_CALL", listOf(active.replace("MODE_IN_COMMUNICATION", "MODE_IN_CALL"))).joinToString("\n")))
    }

    @Test fun aBusyCallStaysUnderTheOutputLimit() {
        val short = fixture("audio-meet-guessed.txt")
        assertTrue(short.length < 4000)
        assertEquals("MODE_IN_COMMUNICATION", CallAppDump.audio(short).mode)
        assertEquals(Verdict.App(meet), decide(short))
    }

    @Test fun aSessionsBlockInsideTheModeSectionIsReadOnce() {
        val nested = listOf(
            "## Audio mode: ",
            "- Requested mode = MODE_IN_COMMUNICATION",
            "- Actual mode = MODE_IN_COMMUNICATION",
            "- Mode owner: ",
            "  - Uid: 1000",
            "  - Package: com.android.server.telecom",
            "  AudioModeSessions:",
            "    [bbbb] actual=uid=1000 pid=1500 pkg=com.android.server.telecom onBehalfOf=uid=10201 pid=-1 pkg=null reqMode=MODE_IN_COMMUNICATION (3)",
            "  mAudioModeOwner: AudioDeviceBroker\$AudioModeInfo[mMode=3, mPid=1500, mUid=1000, mToken=null]",
            "- Mode owner stack: ",
            "   Empty",
        ).joinToString("\n")
        val parsed = CallAppDump.audio(nested)
        assertEquals(1, parsed.requesters.count { it.behalfUid == 10201 })
        assertEquals(CallAppDump.Requester("MODE_IN_COMMUNICATION", 1000, null), parsed.requesters.last())
        assertEquals(Verdict.App(meet), decide(nested))
    }

    @Test fun anOwnerBlockThatSaysOnBehalfOfIsRead() {
        val owner = listOf(
            "  - Mode: MODE_IN_COMMUNICATION", "  - Pid: 1500", "  - Uid: 1000", "  - Package: com.android.server.telecom",
            "  - On behalf of: uid=10201 pid=-1 pkg=null",
        )
        val audio = pixelAudio("MODE_IN_COMMUNICATION", emptyList(), owner).joinToString("\n")
        val first = CallAppDump.audio(audio).requesters.first()
        assertEquals(1000, first.uid)
        assertEquals(10201, first.behalfUid)
        assertEquals(Verdict.App(meet), decide(audio))
        val compact = pixelAudio("MODE_IN_COMMUNICATION", emptyList(), owner.dropLast(1) + "  - onBehalfOf=uid=10202 pid=-1 pkg=com.whatsapp").joinToString("\n")
        assertEquals(Verdict.App("com.whatsapp"), decide(compact))
    }

    @Test fun aTelecomLineInAnotherFieldOrderIsRead() {
        val line = "    [Call id=c1, tpac=ComponentInfo{com.viber.voip/com.viber.voip.Calls}, ***, state=ACTIVE, voip=true]"
        assertEquals(listOf(CallAppDump.TelecomCall("c1", "ACTIVE", "com.viber.voip")), CallAppDump.telecom(line).calls)
    }

    @Test fun aTransactionalCallWithAUuidIsRead() {
        val line = "    [Call id=00000000-0000-0000-0000-000000000002, state=ACTIVE, tpac=ComponentInfo{com.whatsapp/androidx.core.telecom.CallsManager}, ***, UserHandle{0}, cmgr=null, handle=tel:***, vidst=A, childs(0), has_parent(false), cap=[], prop=[ self_mng]], voip=true"
        assertEquals(Verdict.App("com.whatsapp"), decide(selfManagedAudio, line))
    }

    @Test fun shizuTalksOwnPlaybackIsNeverACallApp() {
        assertEquals(Verdict.Unknown, decide(ownPlaybackAudio))
        assertEquals(Verdict.Unknown, decide(ownPlaybackAudio, "          CommSess{uid=10221, created=Jan 1, 2026 10:09:12 PM, attr=, callId=none, duration=4}"))
    }

    @Test fun aCellularCallIsNeverTagged() {
        assertEquals(Verdict.Cellular, decide(cellularAudio, cellularTelecom))
        assertEquals(Verdict.Cellular, decide(cellularAudio))
        assertEquals(Verdict.Cellular, decide(idleAudio, cellularTelecom))
    }

    @Test fun aCellularCallWinsEvenIfAnAppHoldsCommunicationMode() {
        assertEquals(Verdict.Cellular, decide(appAudio, cellularTelecom))
        val stacked = listOf(
            "Audio mode:",
            "- Requested mode = MODE_IN_CALL",
            "- Actual mode = MODE_IN_CALL",
            "- Mode owner:",
            requester("MODE_IN_CALL", 663, 1000, "com.android.server.telecom", "Binder@a0a0a0a"),
            "- Mode owner stack:",
            "  Requester # 1:",
            requester("MODE_IN_COMMUNICATION", 4295, 10219, "com.example.voiptest", "BinderProxy@1"),
            "  Requester # 2:",
            requester("MODE_IN_CALL", 663, 1000, "com.android.server.telecom", "Binder@a0a0a0a"),
        ).joinToString("\n")
        val parsed = CallAppDump.audio(stacked)
        assertEquals("MODE_IN_CALL", parsed.mode)
        assertTrue(parsed.requesters.any { it.packageName == "com.example.voiptest" && it.mode == "MODE_IN_COMMUNICATION" })
        assertEquals(Verdict.Cellular, decide(stacked))
    }

    @Test fun theDefaultDialerAndSystemAreSkipped() {
        val dialerAudio = audio("MODE_IN_COMMUNICATION", 5100, 10140, dialer)
        assertEquals(Verdict.Unknown, decide(dialerAudio))
        val systemAudio = audio("MODE_IN_COMMUNICATION", 1800, 1001, "com.android.phone")
        assertEquals(Verdict.Unknown, decide(systemAudio))
    }

    @Test fun ringingAndHeldCallsDoNotCount() {
        val ringing = selfManagedTelecom.replace("state=ACTIVE", "state=RINGING")
        assertEquals(Verdict.Unknown, decide(idleAudio, ringing))
        val heldCellular = cellularTelecom.replace("state=ACTIVE", "state=ON_HOLD")
        assertEquals(Verdict.App("com.example.voiptest"), decide(appAudio, heldCellular))
    }

    @Test fun modeNamesAndNumbersAreBothRead() {
        assertEquals("MODE_IN_COMMUNICATION", CallAppDump.modeName("3"))
        assertEquals("MODE_IN_CALL", CallAppDump.modeName(" MODE_IN_CALL"))
        assertNull(CallAppDump.modeName("garbage"))
        assertEquals(Verdict.Unknown, decide(""))
    }

    @Test fun systemUidsAcrossUsers() {
        assertFalse(CallAppRules.isAppUid(1000))
        assertFalse(CallAppRules.isAppUid(1_001_000))
        assertTrue(CallAppRules.isAppUid(10219))
        assertTrue(CallAppRules.isAppUid(1_010_219))
    }

    @Test fun aWorkProfileUidNamesOnlyTheAppWithThatExactUid() {
        val work = pixelAudio("MODE_IN_COMMUNICATION", emptyList(), listOf("  - Mode: MODE_IN_COMMUNICATION", "  - Uid: 1010202")).joinToString("\n")
        assertEquals(Verdict.Unknown, decide(work))
        assertEquals(Verdict.App("com.microsoft.teams", 10), decide(work) { if (it == 1_010_202) listOf("com.microsoft.teams") else packagesFor(it) })
    }

    private val phone = "com.android.phone/com.android.services.telephony.TelephonyConnectionService"
    private val start = 1_000_000_000L

    private fun after(detected: String?, logged: CallAppRules.Logged?, startedWithNumber: Boolean = false) =
        CallAppRules.afterCall(detected, startedWithNumber, logged, start, ignored)

    @Test fun withoutACallLogMatchTheDetectedAppStays() {
        assertEquals(CallAppRules.Outcome("com.whatsapp", true), after("com.whatsapp", null))
        assertEquals(CallAppRules.Outcome(null, true), after(own, null))
        assertEquals(CallAppRules.Outcome(null, true), after("com.whatsapp", null, startedWithNumber = true))
    }

    @Test fun aLoggedPhoneCallIsNeverTagged() {
        val thisCall = CallAppRules.Logged("+15550100", phone, start - 5_000, 60)
        assertEquals(CallAppRules.Outcome(null, true), after("com.whatsapp", thisCall))
        assertEquals(CallAppRules.Outcome(null, true), after(null, thisCall))
        assertEquals(CallAppRules.Outcome(null, true), after("com.whatsapp", thisCall.copy(component = null)))
        assertEquals(CallAppRules.Outcome(null, true), after(null, thisCall.copy(number = null)))
    }

    @Test fun aLoggedNumberMeansAPhoneCallWhateverTheComponent() {
        val viber = CallAppRules.Logged("+15550100", "com.viber.voip/com.viber.voip.Calls", start - 5_000, 60)
        assertEquals(CallAppRules.Outcome(null, true), after(null, viber))
        assertEquals(CallAppRules.Outcome(null, true), after("com.viber.voip", viber))
        assertEquals(CallAppRules.Outcome("com.viber.voip", true), after(null, viber.copy(number = null)))
        assertEquals(CallAppRules.Outcome("com.viber.voip", true), after(null, viber.copy(number = " ")))
    }

    @Test fun aPhoneCallThatEndedBeforeTheRecordingKeepsTheAppTag() {
        val earlier = CallAppRules.Logged("+15550100", phone, start - 70_000, 60)
        assertTrue(earlier.endedBefore(start))
        assertEquals(CallAppRules.Outcome("com.whatsapp", false), after("com.whatsapp", earlier))
        val endedAtStart = earlier.copy(date = start - 60_000)
        assertEquals(CallAppRules.Outcome("com.whatsapp", false), after("com.whatsapp", endedAtStart))
        assertEquals(CallAppRules.Outcome(null, true), after(null, earlier))
        assertEquals(CallAppRules.Outcome(null, true), after(own, earlier))
    }

    @Test fun aPhoneCallStillGoingAtTheStartErasesTheAppTag() {
        val running = CallAppRules.Logged("+15550100", phone, start - 59_000, 60)
        assertFalse(running.endedBefore(start))
        assertEquals(CallAppRules.Outcome(null, true), after("com.whatsapp", running))
        val later = CallAppRules.Logged("+15550100", phone, start + 5_000, 0)
        assertEquals(CallAppRules.Outcome(null, true), after("com.whatsapp", later))
        assertFalse(CallAppRules.Logged("+15550100", phone, 0, 0).endedBefore(start))
    }

    @Test fun anUnknownAppWithOnlyAUidStaysUntagged() {
        val compact = "  mAudioModeOwner: AudioModeInfo: mMode=MODE_IN_COMMUNICATION, mPid=4295, mUid=10500"
        assertEquals(Verdict.Unknown, decide(compact))
        val active = "    [bbbb] actual=uid=1000 pid=1500 pkg=com.android.server.telecom onBehalfOf=uid=10500 pid=-1 pkg=null reqMode=MODE_IN_COMMUNICATION (3)"
        assertEquals(Verdict.Unknown, decide(pixelAudio("MODE_IN_COMMUNICATION", listOf(active)).joinToString("\n")))
    }

    @Test fun displayNamesFallBackWithoutTheApp() {
        assertEquals("WhatsApp", CallAppNames.fallback("com.whatsapp"))
        assertEquals("Google Meet", CallAppNames.fallback("com.google.android.apps.tachyon"))
        assertEquals("Voiptest", CallAppNames.fallback("com.example.voiptest"))
        assertEquals("Acme", CallAppNames.fallback("com.acme.android"))
        assertEquals("Talkie", CallAppNames.fallback("io.talkie.app.voip"))
        assertEquals("Solo", CallAppNames.fallback("solo"))
    }

    @Test fun aCallInTheWorkProfileIsTold() {
        assertEquals(Verdict.App("com.whatsapp", 10), decide(pixelAudio("MODE_IN_COMMUNICATION", emptyList()).joinToString("\n"), liveWhatsApp.replace("UserHandle{0}", "UserHandle{10}")))
        assertEquals(Verdict.App("com.whatsapp", 0), decide(pixelAudio("MODE_IN_COMMUNICATION", emptyList()).joinToString("\n"), liveWhatsApp))
        assertEquals(Verdict.App("com.example.voiptest", 10), decide(audio("MODE_IN_COMMUNICATION", 4295, 1010219, "com.example.voiptest")))
        assertEquals(Verdict.App("com.whatsapp", 0), decide(pixelAudio("MODE_IN_COMMUNICATION", emptyList()).joinToString("\n"), liveWhatsApp.replace(", UserHandle{0}", "")))
    }
}
