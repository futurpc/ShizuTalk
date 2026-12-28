package app.shizutalk.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NotificationsTest {
    @Test fun onePerCallSharesTheId() {
        val a = Notifications.resultId("20261201-101010", Notifications.Result.TRANSCRIPT, true)
        val b = Notifications.resultId("20261201-101010", Notifications.Result.SUMMARY, true)
        assertEquals(a, b)
    }

    @Test fun separateIdsWhenStacking() {
        val a = Notifications.resultId("20261201-101010", Notifications.Result.TRANSCRIPT, false)
        val b = Notifications.resultId("20261201-101010", Notifications.Result.SUMMARY, false)
        assertNotEquals(a, b)
    }
}
