package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Test

class FixAgeTest {
    @Test
    fun wording() {
        assertEquals("0 s", FixAge.text(-500))
        assertEquals("59 s", FixAge.text(59_999))
        assertEquals("1 min", FixAge.text(60_000))
        assertEquals("59 min", FixAge.text(3_599_999))
        assertEquals("2 h", FixAge.text(2 * 3_600_000L))
        assertEquals("2 h 5 min", FixAge.text(2 * 3_600_000L + 5 * 60_000))
        assertEquals("47 h 59 min", FixAge.text(48 * 3_600_000L - 1))
        assertEquals("2 days", FixAge.text(48 * 3_600_000L))
    }

    @Test
    fun gpsGoesOldSooner() {
        assertEquals(10_000L, FixAge.limitMs(gps = true))
        assertEquals(60_000L, FixAge.limitMs(gps = false))
    }
}
