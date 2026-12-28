package app.shizutalk.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordModeTest {
    @Test fun allRecordsEverything() {
        assertTrue(RecordMode.ALL.records("+15550123", true))
        assertTrue(RecordMode.ALL.records(null, null))
    }

    @Test fun manualRecordsNothing() {
        assertFalse(RecordMode.MANUAL.records("+15550123", false))
        assertFalse(RecordMode.MANUAL.records(null, null))
    }

    @Test fun unknownSkipsSavedContacts() {
        assertFalse(RecordMode.UNKNOWN.records("+15550123", true))
        assertTrue(RecordMode.UNKNOWN.records("+15550123", false))
    }

    @Test fun hiddenOrUncheckableNumbersCountAsUnknown() {
        assertTrue(RecordMode.UNKNOWN.records(null, null))
        assertTrue(RecordMode.UNKNOWN.records("", null))
        assertTrue(RecordMode.UNKNOWN.records("+15550123", null))
    }

    @Test fun hiddenModeRecordsOnlyHiddenCallers() {
        assertTrue(RecordMode.HIDDEN.records(null, null, hidden = true))
        assertFalse(RecordMode.HIDDEN.records("+15550123", false))
        assertFalse(RecordMode.HIDDEN.records("+15550123", null))
        assertFalse(RecordMode.HIDDEN.records(null, null, hidden = false))
    }

    @Test fun notInContactsAlsoRecordsHiddenCallers() {
        assertTrue(RecordMode.UNKNOWN.records(null, null, hidden = true))
    }

    @Test fun allAndManualIgnoreHidden() {
        assertTrue(RecordMode.ALL.records(null, null, hidden = true))
        assertFalse(RecordMode.MANUAL.records(null, null, hidden = true))
    }

    @Test fun onlyIncomingCallsWithoutANumberAreHidden() {
        assertTrue(RecordMode.isHidden(Direction.INCOMING, null, canSeeNumbers = true))
        assertTrue(RecordMode.isHidden(Direction.INCOMING, "", canSeeNumbers = true))
        assertFalse(RecordMode.isHidden(Direction.INCOMING, "+15550123", canSeeNumbers = true))
        assertFalse(RecordMode.isHidden(Direction.OUTGOING, null, canSeeNumbers = true))
        assertFalse(RecordMode.isHidden(Direction.UNKNOWN, null, canSeeNumbers = true))
    }

    @Test fun withoutCallLogAccessNothingCountsAsHidden() {
        assertFalse(RecordMode.isHidden(Direction.INCOMING, null, canSeeNumbers = false))
    }

    @Test fun storedModeNamesStayStable() {
        assertTrue(RecordMode.valueOf("UNKNOWN") == RecordMode.UNKNOWN)
        assertTrue(RecordMode.valueOf("ALL") == RecordMode.ALL)
        assertTrue(RecordMode.valueOf("MANUAL") == RecordMode.MANUAL)
    }
}
