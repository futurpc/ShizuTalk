package app.shizutalk.calls

import android.app.AppOpsManager
import android.content.pm.PackageInstaller
import app.shizutalk.calls.OverlayAccess.State
import app.shizutalk.calls.OverlayAccess.Trip
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayAccessTest {
    private val downloaded = PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE
    private val localFile = PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE

    @Test fun readableOpGivesTheExactState() {
        assertEquals(State.RESTRICTED, OverlayAccess.restriction(35, AppOpsManager.MODE_ERRORED, PackageInstaller.PACKAGE_SOURCE_OTHER, Trip.NONE))
        assertEquals(State.RESTRICTED, OverlayAccess.restriction(35, AppOpsManager.MODE_DEFAULT, downloaded, Trip.OVERLAY))
        assertEquals(State.RESTRICTED_SEEN, OverlayAccess.restriction(36, AppOpsManager.MODE_IGNORED, downloaded, Trip.NONE))
        assertEquals(State.MISSING, OverlayAccess.restriction(36, AppOpsManager.MODE_ALLOWED, downloaded, Trip.OVERLAY))
        assertEquals(State.MISSING, OverlayAccess.restriction(36, AppOpsManager.MODE_DEFAULT, PackageInstaller.PACKAGE_SOURCE_STORE, Trip.NONE))
    }

    @Test fun unreadableOpFallsBackToTheInstallSource() {
        assertEquals(State.RESTRICTED, OverlayAccess.restriction(37, null, downloaded, Trip.NONE))
        assertEquals(State.RESTRICTED, OverlayAccess.restriction(37, null, localFile, Trip.NONE))
        assertEquals(State.RESTRICTED_SEEN, OverlayAccess.restriction(37, null, downloaded, Trip.OVERLAY))
        assertEquals(State.MISSING, OverlayAccess.restriction(37, null, PackageInstaller.PACKAGE_SOURCE_OTHER, Trip.OVERLAY))
        assertEquals(State.MISSING, OverlayAccess.restriction(37, null, null, Trip.OVERLAY))
        assertEquals(State.MISSING, OverlayAccess.restriction(37, null, downloaded, Trip.APP_INFO))
    }

    @Test fun android14IsNeverRestricted() {
        assertEquals(State.MISSING, OverlayAccess.restriction(34, AppOpsManager.MODE_ERRORED, downloaded, Trip.OVERLAY))
    }
}
