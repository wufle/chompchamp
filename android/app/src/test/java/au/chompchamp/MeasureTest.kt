package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the planner's tests (web/test.mjs). */
class MeasureTest {
    private val a = LatLon(-32.0, 115.5)
    private val b = LatLon(-32.0, 115.6)

    private fun near(want: Double, got: Double, e: Double) = assertTrue("$got is not near $want", kotlin.math.abs(want - got) < e)

    @Test
    fun bearings() {
        assertEquals("000°", Geo.fmtBearing(359.7))
        assertEquals("270°", Geo.fmtBearing(-90.0))
        assertEquals("045°", Geo.fmtBearing(405.0))
    }

    @Test
    fun betweenTwoPoints() {
        val m = Measure.create(null, a, b)
        assertFalse(m.fromBoat)
        assertEquals("090° 5.09 nm", m.label())
        assertEquals("090°T · 5.09 nm\nBack 270°T · drag the ends", m.summary(10.0))
        // Moving the start leaves the end where it was.
        val end = m.end(null)
        m.moveStart(LatLon(-32.05, 115.55), null)
        near(end.lat, m.end(null).lat, 1e-9)
        near(end.lon, m.end(null).lon, 1e-9)
    }

    @Test
    fun fromTheBoat() {
        val m = Measure.create(a, LatLon(0.0, 0.0), b)
        assertTrue(m.fromBoat)
        assertEquals("090°T · 5.09 nm · 31m at 10.0 kn\nFrom the boat · drag the ends", m.summary(10.0))
        // The boat moves: bearing and range stay, so the end moves with it.
        val boat = LatLon(-32.1, 115.5)
        near(Geo.distanceNm(a, b), Geo.distanceNm(boat, m.end(boat)), 1e-9)
        near(m.bearing, Geo.bearing(boat, m.end(boat)), 1e-6)
        // Dragging the start off the boat makes it a fixed point.
        m.moveStart(LatLon(-32.2, 115.5), boat)
        assertFalse(m.fromBoat)
        m.attachToBoat(boat)
        assertTrue(m.fromBoat)
    }
}
