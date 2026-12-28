package app.shizutalk.drive

import android.app.job.JobScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobRulesTest {
    private val all = listOf(false, true).flatMap { wifi -> listOf(false, true).map { charging -> JobRules.Needs(wifi, charging) } }

    @Test
    fun aChosenBackupSaysWhatItWaitsFor() {
        val wifi = JobRules.Needs(wifi = true, charging = false)
        val charging = JobRules.Needs(wifi = false, charging = true)
        val any = JobRules.Needs(wifi = false, charging = false)
        assertEquals(DriveSync.Waiting.WIFI, JobRules.blocked(wifi, online = true, unmetered = false, charging = true))
        assertEquals(DriveSync.Waiting.WIFI, JobRules.blocked(wifi, online = false, unmetered = false, charging = true))
        assertEquals(DriveSync.Waiting.NETWORK, JobRules.blocked(any, online = false, unmetered = false, charging = true))
        assertEquals(DriveSync.Waiting.CHARGING, JobRules.blocked(charging, online = true, unmetered = false, charging = false))
        assertNull(JobRules.blocked(wifi, online = true, unmetered = true, charging = false))
        assertNull(JobRules.blocked(any, online = true, unmetered = false, charging = false))
        assertNull(JobRules.blocked(charging, online = true, unmetered = false, charging = true))
    }

    @Test
    fun everyJobKeepsWifiOnlyAndChargingOnly() {
        JobRules.Kind.entries.forEach { kind ->
            all.forEach { needs -> assertEquals("$kind $needs", needs, JobRules.spec(kind, needs, 30_000L).needs) }
        }
    }

    @Test
    fun backUpNowWaitsForChargingWhenChargingOnlyIsOn() {
        val now = JobRules.spec(JobRules.Kind.NOW, JobRules.Needs(wifi = false, charging = true), 30_000L)
        assertTrue(now.needs.charging)
        assertEquals(0L, now.latencyMs)
        assertFalse(now.persisted)
    }

    @Test
    fun automaticJobsArePersistedAndWait() {
        listOf(JobRules.Kind.AUTO, JobRules.Kind.LATER).forEach { kind ->
            val spec = JobRules.spec(kind, JobRules.Needs(wifi = true, charging = false), 30_000L)
            assertTrue(spec.persisted)
            assertEquals(30_000L, spec.latencyMs)
        }
        assertEquals(0L, JobRules.spec(JobRules.Kind.AUTO, JobRules.Needs(true, false), -5L).latencyMs)
    }

    @Test
    fun turningOnChargingOnlyRestartsARunningBackup() {
        assertEquals(
            JobRules.Change.RESTART,
            JobRules.change(active = true, running = true, runningNeeds = JobRules.Needs(wifi = true, charging = false), wanted = JobRules.Needs(wifi = true, charging = true)),
        )
    }

    @Test
    fun turningOnWifiOnlyRestartsARunningBackup() {
        assertEquals(
            JobRules.Change.RESTART,
            JobRules.change(active = true, running = true, runningNeeds = JobRules.Needs(wifi = false, charging = false), wanted = JobRules.Needs(wifi = true, charging = false)),
        )
    }

    @Test
    fun anyOtherChangeOfConditionsRestartsARunningBackup() {
        all.forEach { running ->
            all.filter { it != running }.forEach { wanted ->
                assertEquals("$running to $wanted", JobRules.Change.RESTART, JobRules.change(true, true, running, wanted))
            }
            assertEquals(JobRules.Change.KEEP, JobRules.change(true, true, running, running))
        }
    }

    @Test
    fun aRunWhoseConditionsAreUnknownRestarts() {
        assertEquals(JobRules.Change.RESTART, JobRules.change(true, true, null, JobRules.Needs(true, true)))
    }

    @Test
    fun anIdleChangeReschedulesAndTurningBackupOffCancels() {
        all.forEach { wanted ->
            assertEquals(JobRules.Change.RESCHEDULE, JobRules.change(true, false, null, wanted))
            assertEquals(JobRules.Change.CANCEL, JobRules.change(false, false, null, wanted))
            assertEquals(JobRules.Change.CANCEL, JobRules.change(false, true, wanted, wanted))
        }
    }

    @Test
    fun aPendingJobSaysWhatItWaitsFor() {
        assertEquals(DriveSync.Waiting.CHARGING, JobRules.waiting(JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CHARGING, wifiOnly = true))
        assertEquals(DriveSync.Waiting.WIFI, JobRules.waiting(JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CONNECTIVITY, wifiOnly = true))
        assertEquals(DriveSync.Waiting.NETWORK, JobRules.waiting(JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CONNECTIVITY, wifiOnly = false))
        assertEquals(DriveSync.Waiting.SOON, JobRules.waiting(JobScheduler.PENDING_JOB_REASON_CONSTRAINT_MINIMUM_LATENCY, wifiOnly = false))
        assertNull(JobRules.waiting(JobScheduler.PENDING_JOB_REASON_EXECUTING, wifiOnly = false))
    }
}
