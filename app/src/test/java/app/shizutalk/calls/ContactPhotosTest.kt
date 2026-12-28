package app.shizutalk.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ContactPhotosTest {
    @Test fun formattingDoesNotChangeTheKey() {
        assertEquals("+972501234567", ContactPhotos.key("+972 50-123-4567"))
        assertEquals("+15551234567", ContactPhotos.key(" +1 (555) 123-4567"))
        assertEquals("0501234567", ContactPhotos.key("050-123 4567"))
        assertEquals(ContactPhotos.key("050 123 4567"), ContactPhotos.key("050-123-4567"))
    }

    @Test fun hiddenAndEmptyNumbersHaveNoKey() {
        assertNull(ContactPhotos.key(null))
        assertNull(ContactPhotos.key(""))
        assertNull(ContactPhotos.key("   "))
        assertNull(ContactPhotos.key("-1"))
        assertNull(ContactPhotos.key("-2"))
        assertNull(ContactPhotos.key("Private"))
    }

    @Test fun senderNamesWithDigitsHaveNoKey() {
        assertNull(ContactPhotos.key("Bank 1234"))
        assertNull(ContactPhotos.key("PayBox2024"))
    }

    @Test fun aMissIsRememberedUntilInvalidated() {
        val cache = PhotoCache<String>(capacity = 10)
        assertNull(cache.fresh("a"))
        cache.put("a", null, cache.version)
        val hit = cache.fresh("a")
        assertNotNull(hit)
        assertNull(hit!!.value)
        cache.invalidate()
        assertNull(cache.fresh("a"))
    }

    @Test fun staleEntriesStayVisibleWhileReloading() {
        val cache = PhotoCache<String>(capacity = 10)
        cache.put("a", "photo", cache.version)
        cache.invalidate()
        assertNull(cache.fresh("a"))
        assertEquals("photo", cache.peek("a"))
        cache.put("a", "new photo", cache.version)
        assertEquals("new photo", cache.fresh("a")?.value)
    }

    @Test fun aLookupFinishingAfterARefreshIsStoredAsStale() {
        val cache = PhotoCache<String>(capacity = 10)
        val started = cache.version
        cache.invalidate()
        cache.put("a", "old", started)
        assertEquals("old", cache.peek("a"))
        assertNull(cache.fresh("a"))
    }

    @Test fun anOlderResultNeverReplacesANewerOne() {
        val cache = PhotoCache<String>(capacity = 10)
        val old = cache.version
        cache.invalidate()
        cache.put("a", "new", cache.version)
        cache.put("a", "old", old)
        assertEquals("new", cache.fresh("a")?.value)
    }

    @Test fun leastRecentlyUsedIsEvictedFirst() {
        val cache = PhotoCache<String>(capacity = 2)
        cache.put("a", "A", cache.version)
        cache.put("b", "B", cache.version)
        cache.peek("a")
        cache.put("c", "C", cache.version)
        assertEquals("A", cache.peek("a"))
        assertNull(cache.peek("b"))
        assertEquals("C", cache.peek("c"))
    }
}
