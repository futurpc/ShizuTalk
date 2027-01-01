package app.shizutalk.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowingTest {
    private val following = Following()

    @Test fun startsOnlyWhenTheWordIsOnScreen() {
        following.seen(false)
        assertFalse(following.on)
        following.seen(true)
        assertTrue(following.on)
    }

    @Test fun aScrollByHandStopsItWhileTheWordIsStillOnScreen() {
        following.seen(true)
        following.stop()
        following.seen(true)
        following.seen(true)
        assertFalse(following.on)
    }

    @Test fun comingBackToTheWordStartsItAgain() {
        following.seen(true)
        following.stop()
        following.seen(false)
        assertFalse(following.on)
        following.seen(true)
        assertTrue(following.on)
    }

    @Test fun aTouchedWordStartsItAgain() {
        following.seen(true)
        following.stop()
        following.start()
        assertTrue(following.on)
    }

    @Test fun aSeekFromThePlayerLetsGoUntilTheWordIsSeen() {
        following.seen(true)
        following.lose()
        following.seen(false)
        assertFalse(following.on)
        following.seen(true)
        assertTrue(following.on)
    }

    @Test fun wordsLeavingTheScreenDoNotStopIt() {
        following.seen(true)
        following.seen(false)
        assertTrue(following.on)
    }
}
