package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordRulesTest {
    private val same = { a: String, b: String ->
        val x = a.filter(Char::isDigit)
        val y = b.filter(Char::isDigit)
        minOf(x.length, y.length) >= 7 && (x.endsWith(y) || y.endsWith(x))
    }

    private fun decide(
        auto: AutoRecord,
        number: String?,
        inContacts: Boolean?,
        direction: Direction = Direction.INCOMING,
        always: List<String> = emptyList(),
        never: List<String> = emptyList(),
        hidden: Boolean = false,
        app: AppKey? = null,
        offApps: Set<String> = emptySet(),
    ) = RecordRules.decide(auto, direction, number, inContacts, always, never, same, hidden, app, offApps)

    private val whatsapp = AppKey("com.whatsapp")
    private val meet = AppKey("com.google.android.apps.tachyon")
    private val offWhatsapp = setOf("com.whatsapp")

    private val all = AutoRecord.from(RecordMode.ALL)
    private val none = AutoRecord()
    private val strangers = AutoRecord.from(RecordMode.UNKNOWN)
    private val hiddenOnly = AutoRecord.from(RecordMode.HIDDEN)

    @Test
    fun withoutExceptionsTheChoicesDecide() {
        assertEquals(RuleDecision.RECORD, decide(all, "+15550123", true))
        assertEquals(RuleDecision.OFFER, decide(none, "+15550123", false))
        assertEquals(RuleDecision.OFFER, decide(strangers, "+15550123", true))
        assertEquals(RuleDecision.RECORD, decide(strangers, "+15550123", false))
    }

    @Test
    fun neverWinsOverEverything() {
        for (auto in listOf(all, none, strangers, hiddenOnly)) {
            assertEquals(RuleDecision.SKIP, decide(auto, "+1 555 0123", false, never = listOf("5550123")))
            assertEquals(RuleDecision.SKIP, decide(auto, "5550123", true, always = listOf("5550123"), never = listOf("+15550123")))
        }
    }

    @Test
    fun alwaysRecordsWhenNothingIsAutomatic() {
        assertEquals(RuleDecision.RECORD, decide(none, "+15550123", null, always = listOf("555-0123")))
        assertEquals(RuleDecision.RECORD, decide(strangers, "+15550123", true, always = listOf("5550123")))
        assertEquals(RuleDecision.RECORD, decide(hiddenOnly, "+15550123", null, always = listOf("5550123")))
    }

    @Test
    fun otherNumbersFollowTheChoices() {
        assertEquals(RuleDecision.OFFER, decide(none, "+15550999", null, always = listOf("5550123")))
        assertEquals(RuleDecision.RECORD, decide(all, "+15550999", null, never = listOf("5550123")))
    }

    @Test
    fun callsWithoutANumberIgnoreTheLists() {
        assertEquals(RuleDecision.RECORD, decide(all, null, null, never = listOf("5550123")))
        assertEquals(RuleDecision.OFFER, decide(none, "", null, always = listOf("5550123")))
    }

    @Test
    fun hiddenOnlyRecordsHiddenCallersAndOffersTheRest() {
        assertEquals(RuleDecision.RECORD, decide(hiddenOnly, null, null, hidden = true))
        assertEquals(RuleDecision.OFFER, decide(hiddenOnly, "+15550123", false))
        assertEquals(RuleDecision.OFFER, decide(hiddenOnly, null, null, hidden = false))
        assertEquals(RuleDecision.OFFER, decide(hiddenOnly, "+15550123", true, direction = Direction.OUTGOING))
    }

    @Test
    fun neverListBeatsHiddenOnlyForKnownNumbers() {
        assertEquals(RuleDecision.SKIP, decide(hiddenOnly, "+15550123", null, never = listOf("5550123")))
    }

    @Test
    fun directionsAreIndependent() {
        val contactsOut = AutoRecord(contactsOut = true)
        assertEquals(RuleDecision.RECORD, decide(contactsOut, "+15550123", true, direction = Direction.OUTGOING))
        assertEquals(RuleDecision.OFFER, decide(contactsOut, "+15550123", true, direction = Direction.INCOMING))
        assertEquals(RuleDecision.OFFER, decide(contactsOut, "+15550123", false, direction = Direction.OUTGOING))
        val othersIn = AutoRecord(othersIn = true)
        assertEquals(RuleDecision.RECORD, decide(othersIn, "+15550123", false, direction = Direction.INCOMING))
        assertEquals(RuleDecision.OFFER, decide(othersIn, "+15550123", false, direction = Direction.OUTGOING))
        assertEquals(RuleDecision.OFFER, decide(othersIn, null, null, hidden = true))
    }

    @Test
    fun anAppThatIsOffIsNeverRecorded() {
        for (auto in listOf(all, none, strangers, hiddenOnly)) {
            for (direction in Direction.entries) {
                assertEquals(RuleDecision.SKIP, decide(auto, null, null, direction = direction, app = whatsapp, offApps = offWhatsapp))
                assertEquals(RuleDecision.SKIP, decide(auto, "", null, direction = direction, hidden = true, app = whatsapp, offApps = offWhatsapp))
            }
        }
    }

    @Test
    fun anAppThatIsOnFollowsTheChoices() {
        assertEquals(RuleDecision.RECORD, decide(all, null, null, app = meet, offApps = offWhatsapp))
        assertEquals(RuleDecision.OFFER, decide(none, null, null, app = meet, offApps = offWhatsapp))
        assertEquals(RuleDecision.RECORD, decide(hiddenOnly, null, null, hidden = true, app = meet, offApps = offWhatsapp))
        assertEquals(RuleDecision.RECORD, decide(strangers, null, null, direction = Direction.OUTGOING, app = meet, offApps = offWhatsapp))
        assertEquals(RuleDecision.RECORD, decide(all, null, null, app = whatsapp))
    }

    @Test
    fun anUnknownAppFollowsTheChoicesLikeAHiddenNumber() {
        assertEquals(RuleDecision.RECORD, decide(all, null, null, app = null, offApps = offWhatsapp))
        assertEquals(RuleDecision.OFFER, decide(none, null, null, app = null, offApps = offWhatsapp))
        assertEquals(RuleDecision.RECORD, decide(hiddenOnly, null, null, hidden = true, app = null, offApps = offWhatsapp))
        assertEquals(RuleDecision.OFFER, decide(hiddenOnly, null, null, hidden = false, app = null, offApps = offWhatsapp))
    }

    @Test
    fun aCallWithANumberIgnoresTheApps() {
        assertEquals(RuleDecision.RECORD, decide(all, "+15550123", true, app = whatsapp, offApps = offWhatsapp))
        assertEquals(RuleDecision.OFFER, decide(none, "+15550123", false, app = whatsapp, offApps = offWhatsapp))
        assertEquals(RuleDecision.RECORD, decide(none, "+15550123", null, always = listOf("5550123"), app = whatsapp, offApps = offWhatsapp))
        assertEquals(RuleDecision.SKIP, decide(all, "+15550123", true, never = listOf("5550123"), app = meet, offApps = offWhatsapp))
    }

    @Test
    fun appOffNeedsNoNumberAnAppAndThatAppSwitchedOff() {
        assertTrue(RecordRules.appOff(null, whatsapp, offWhatsapp))
        assertTrue(RecordRules.appOff(" ", whatsapp, offWhatsapp))
        assertFalse(RecordRules.appOff("+15550123", whatsapp, offWhatsapp))
        assertFalse(RecordRules.appOff(null, null, offWhatsapp))
        assertFalse(RecordRules.appOff(null, meet, offWhatsapp))
        assertFalse(RecordRules.appOff(null, whatsapp, emptySet()))
    }

    @Test
    fun onlyACallWithNoNumberThatIsNotManagedCanBeAnAppCall() {
        assertFalse(RecordRules.appCall(null, managed = true))
        assertTrue(RecordRules.appCall(null, managed = false))
        assertTrue(RecordRules.appCall("", managed = false))
        assertTrue(RecordRules.appCall(null, managed = null))
        assertFalse(RecordRules.appCall("+15550123", managed = false))
        assertFalse(RecordRules.appCall("+15550123", managed = null))
        assertFalse(RecordRules.appCall("+15550123", managed = true))
    }

    @Test
    fun onlyInstalledAppsCountAsOff() {
        val installed = setOf(meet)
        assertFalse(RecordRules.anyAppOff(emptySet(), installed::contains))
        assertFalse(RecordRules.anyAppOff(offWhatsapp, installed::contains))
        assertTrue(RecordRules.anyAppOff(offWhatsapp + meet.toString(), installed::contains))
    }

    @Test
    fun everyCombinationMatchesItsFlags() {
        for (bits in 0 until 32) {
            val auto = AutoRecord(bits and 1 != 0, bits and 2 != 0, bits and 4 != 0, bits and 8 != 0, bits and 16 != 0)
            val cases = listOf(
                Triple(Direction.INCOMING, true, auto.contactsIn),
                Triple(Direction.OUTGOING, true, auto.contactsOut),
                Triple(Direction.INCOMING, false, auto.othersIn),
                Triple(Direction.OUTGOING, false, auto.othersOut),
            )
            for ((direction, contact, expected) in cases) {
                val want = if (expected) RuleDecision.RECORD else RuleDecision.OFFER
                assertEquals("$auto $direction contact=$contact", want, decide(auto, "+15550123", contact, direction = direction))
            }
            val hiddenWant = if (auto.hiddenIn) RuleDecision.RECORD else RuleDecision.OFFER
            assertEquals("$auto hidden", hiddenWant, decide(auto, null, null, hidden = true))
        }
    }

    @Test
    fun theWorkCopyOfAnAppHasItsOwnSwitch() {
        val work = whatsapp.copy(work = true)
        assertFalse(RecordRules.appOff(null, work, offWhatsapp))
        assertTrue(RecordRules.appOff(null, work, setOf(work.toString())))
        assertFalse(RecordRules.appOff(null, whatsapp, setOf(work.toString())))
        assertEquals(work, AppKey.parse(work.toString()))
        assertEquals(whatsapp, AppKey.parse(whatsapp.toString()))
    }

    @Test
    fun anAppSwitchedOffBeforeTheSplitStaysOffInBoth() {
        val off = AppKey.split(offWhatsapp)
        assertTrue(RecordRules.appOff(null, whatsapp, off))
        assertTrue(RecordRules.appOff(null, whatsapp.copy(work = true), off))
        assertEquals(off, AppKey.split(off))
        assertEquals(emptySet<String>(), AppKey.split(emptySet()))
    }
}
