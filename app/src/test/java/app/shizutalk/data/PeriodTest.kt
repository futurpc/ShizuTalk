package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeriodTest {
    @Test
    fun yearsAreRecognised() {
        assertEquals(Period.YEAR, Period.unitOf(365))
        assertEquals(Period.YEAR, Period.unitOf(730))
        assertEquals(2, Period.amountOf(730))
    }

    @Test
    fun existingValuesKeepTheirUnit() {
        assertEquals(Period.MONTH, Period.unitOf(90))
        assertEquals(3, Period.amountOf(90))
        assertEquals(Period.WEEK, Period.unitOf(14))
        assertEquals(Period.DAY, Period.unitOf(10))
        assertEquals(Period.MONTH, Period.unitOf(360))
        assertEquals(12, Period.amountOf(360))
    }

    @Test
    fun daysFromAmountAndUnit() {
        assertEquals(3 * 365, Period.days(3, Period.YEAR))
        assertEquals(21, Period.days(3, Period.WEEK))
        assertNull(Period.days(0, Period.YEAR))
        assertNull(Period.days(2, 5))
        assertEquals(Period.MAX_DAYS, Period.days(9999, Period.YEAR))
    }

    @Test
    fun roundTrip() {
        for (unit in Period.UNITS) for (amount in 1..24) {
            val d = Period.days(amount, unit)!!
            assertEquals(d, Period.unitOf(d) * Period.amountOf(d))
        }
    }

    @Test
    fun neverHasNoUnit() {
        assertEquals(Period.DAY, Period.unitOf(0))
        assertEquals(0, Period.amountOf(0))
    }
}
