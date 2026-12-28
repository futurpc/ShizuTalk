package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRecordTest {
    @Test fun allMigratesToEverythingOn() {
        val a = AutoRecord.from(RecordMode.ALL)
        assertTrue(a.everything)
        assertEquals(RecordMode.ALL, a.mode)
    }

    @Test fun notInContactsMigratesToStrangersAndHiddenBothWays() {
        assertEquals(AutoRecord(othersIn = true, othersOut = true, hiddenIn = true), AutoRecord.from(RecordMode.UNKNOWN))
        assertEquals(RecordMode.UNKNOWN, AutoRecord.from(RecordMode.UNKNOWN).mode)
    }

    @Test fun hiddenMigratesToHiddenIncoming() {
        assertEquals(AutoRecord(hiddenIn = true), AutoRecord.from(RecordMode.HIDDEN))
        assertEquals(RecordMode.HIDDEN, AutoRecord.from(RecordMode.HIDDEN).mode)
    }

    @Test fun manualMigratesToNothingAutomatic() {
        assertFalse(AutoRecord.from(RecordMode.MANUAL).any)
        assertEquals(RecordMode.MANUAL, AutoRecord().mode)
    }

    @Test fun anyOtherMixIsSome() {
        assertEquals(RecordMode.SOME, AutoRecord(contactsOut = true).mode)
        assertEquals(RecordMode.SOME, AutoRecord(othersIn = true, hiddenIn = true).mode)
    }

    @Test fun classify() {
        assertEquals(Caller.HIDDEN, AutoRecord.classify(null, null, hidden = true))
        assertEquals(Caller.CONTACT, AutoRecord.classify("+15550123", true, hidden = false))
        assertEquals(Caller.OTHER, AutoRecord.classify("+15550123", false, hidden = false))
        assertEquals(Caller.OTHER, AutoRecord.classify("+15550123", null, hidden = false))
        assertEquals(Caller.OTHER, AutoRecord.classify(null, null, hidden = false))
        assertEquals(Caller.OTHER, AutoRecord.classify("", true, hidden = false))
    }

    @Test fun contactLookupOnlyWhenItChangesTheAnswer() {
        assertFalse(AutoRecord.from(RecordMode.ALL).needsContactLookup(Direction.INCOMING))
        assertFalse(AutoRecord().needsContactLookup(Direction.OUTGOING))
        assertTrue(AutoRecord.from(RecordMode.UNKNOWN).needsContactLookup(Direction.INCOMING))
        assertTrue(AutoRecord(contactsOut = true).needsContactLookup(Direction.OUTGOING))
        assertFalse(AutoRecord(contactsOut = true).needsContactLookup(Direction.INCOMING))
    }

    @Test fun outgoingNumberWaitOnlyWhenContactsMatterForOutgoing() {
        assertTrue(AutoRecord.from(RecordMode.UNKNOWN).needsOutgoingNumber)
        assertFalse(AutoRecord.from(RecordMode.ALL).needsOutgoingNumber)
        assertFalse(AutoRecord.from(RecordMode.HIDDEN).needsOutgoingNumber)
        assertFalse(AutoRecord(othersIn = true).needsOutgoingNumber)
    }

    @Test fun hiddenIsOnlyIncoming() {
        val a = AutoRecord(hiddenIn = true)
        assertTrue(a.records(Caller.HIDDEN, Direction.INCOMING))
    }
}
