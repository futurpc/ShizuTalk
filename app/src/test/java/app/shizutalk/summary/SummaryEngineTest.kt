package app.shizutalk.summary

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryEngineTest {
    @Test fun nanoIsTheDefaultWhereThePhoneHasIt() {
        assertFalse(SummaryEngine.local(nanoMissing = false, useNano = true, installed = false))
        assertFalse(SummaryEngine.local(nanoMissing = false, useNano = true, installed = true))
    }

    @Test fun aChosenModelIsUsedOnceItIsInstalled() {
        assertTrue(SummaryEngine.local(nanoMissing = false, useNano = false, installed = true))
    }

    @Test fun nanoStaysUntilTheChosenModelIsThere() {
        assertFalse(SummaryEngine.local(nanoMissing = false, useNano = false, installed = false))
    }

    @Test fun phonesWithoutNanoAlwaysUseADownloadedModel() {
        assertTrue(SummaryEngine.local(nanoMissing = true, useNano = true, installed = true))
        assertTrue(SummaryEngine.local(nanoMissing = true, useNano = true, installed = false))
    }
}
