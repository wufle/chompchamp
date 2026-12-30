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

    @Test
    fun rough() {
        assertEquals(false, FixAge.rough(gps = true, accuracyM = 8f))
        assertEquals(false, FixAge.rough(gps = true, accuracyM = null))
        assertEquals(true, FixAge.rough(gps = true, accuracyM = 2000f))   // "Approximate" location
        assertEquals(true, FixAge.rough(gps = false, accuracyM = 15f))    // Wi-Fi: may be a router that has moved
    }

    @Test
    fun aRoughFixDoesntTakeOverFromGps() {
        fun network(lastRough: Boolean, lastAcc: Float, ageMs: Long) = FixAge.replaces(true, 900f, lastRough, lastAcc, ageMs)
        assertEquals(false, network(false, 5f, 1_000))
        assertEquals(false, network(false, 5f, 15_000))   // used to: the boat jumped
        assertEquals(true, network(false, 5f, FixAge.KEEP_GPS_MS + 1))
        assertEquals(true, network(true, 1500f, 1_000))
        assertEquals(false, network(true, 300f, 1_000))
        assertEquals(true, network(true, 300f, 11_000))
        assertEquals(true, FixAge.replaces(false, 90f, false, 5f, 1_000))
        assertEquals(true, FixAge.replaces(false, 90f, true, 20f, 1_000))
    }
}
