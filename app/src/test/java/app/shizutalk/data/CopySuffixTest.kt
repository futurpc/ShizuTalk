package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CopySuffixTest {
    @Test
    fun stripsProviderSuffixes() {
        assertEquals("2026-01-02 10.00 Work", Copies.withoutCopySuffix("2026-01-02 10.00 Work (1)"))
        assertEquals("2026-01-02 10.00 Work", Copies.withoutCopySuffix("2026-01-02 10.00 Work (1) (1) (2)"))
    }

    @Test
    fun keepsOtherNames() {
        assertEquals("2026-01-02 10.00 Work", Copies.withoutCopySuffix("2026-01-02 10.00 Work"))
        assertEquals("Call (Dana)", Copies.withoutCopySuffix("Call (Dana)"))
        assertEquals("2026-01-02 10.00 5550202", Copies.withoutCopySuffix("2026-01-02 10.00 5550202"))
    }
}
