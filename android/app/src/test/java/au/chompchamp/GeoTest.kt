package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.roundToLong

/** The same positions as the planner's tests (web/test.mjs), so the app and planner read them alike. */
class GeoTest {
    private fun at(text: String): Triple<Double, Double, Boolean>? = Geo.parseLatLon(text)?.let {
        Triple(round(it.pos.lat), round(it.pos.lon), it.assumedSouth)
    }

    private fun round(v: Double) = (v * 1e4).roundToLong() / 1e4

    private val here = Triple(-32.0533, 115.7491, false)

    @Test
    fun commonFormats() {
        for (t in listOf("-32.0533, 115.7491", "-32.0533 115.7491", "32.0533S 115.7491E", "32.0533° S, 115.7491° E",
            "S 32.0533 E 115.7491", "32°03.198'S 115°44.946'E", "S32°03.198' E115°44.946'", "32 03.198 S 115 44.946 E",
            "-32 03.198, 115 44.946", "-32 03.198 115 44.946", "115.7491, -32.0533", "115.7491E 32.0533S",
            "lat -32.0533 lon 115.7491", "geo:-32.0533,115.7491", "3203.198S 11544.946E", "3203.198,S,11544.946,E",
            "-32,0533 115,7491", "32º03.198’S 115º44.946’E", "−32.0533, 115.7491", "32° 03.198' S, 115° 44.946' E",
            "32°3'11.88\"S 115°44'56.76\"E", "32 3 11.88 S 115 44 56.76 E", "32°3′11.88″S 115°44′56.76″E")) {
            assertEquals(t, here, at(t))
        }
    }

    @Test
    fun signs() {
        assertEquals(Triple(-32.0533, 115.7491, true), at("32.0533 115.7491"))   // no sign near Australia: south
        assertEquals(Triple(32.0533, 115.7491, false), at("N 32.0533 E 115.7491"))
        assertEquals(Triple(51.5, -0.12, false), at("51.5, -0.12"))
        assertEquals(Triple(-32.0, 115.0, false), at("32S115E"))
    }

    @Test
    fun notPositions() {
        for (t in listOf("ramp mandurah", "32", "Rottnest", "91, 115", "-32.05, 200", "32 61.0 S 115 0 E",
            "-32.5 03.0 115 44", "32 03 S", "route 66", "")) {
            assertNull(t, Geo.parseLatLon(t))
        }
    }

    @Test
    fun ddmRoundsUp() {
        assertEquals("32°00.000'S", Geo.formatDdm(-31.99999999, true))
        assertEquals("115°30.000'E", Geo.formatDdm(115.5, false))
    }
}
