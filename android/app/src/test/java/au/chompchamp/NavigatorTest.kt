package au.chompchamp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same cases as in web/test.mjs. 0.01° of latitude is 0.6 nm, of longitude here 0.51 nm. */
class NavigatorTest {
    private fun nav() = Navigator { 0.05 }
    private fun route(vararg p: Pair<Double, Double>) = Route(waypoints =
        p.mapIndexed { i, (lat, lon) -> Waypoint(lat, lon, "ABCDEF"[i].toString()) }.toMutableList())
    private fun Navigator.at(lat: Double, lon: Double) = update(LatLon(lat, lon), 10.0, 180.0)!!

    @Test
    fun arrivesInTheCircleOrAbeam() {
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.1 to 115.5, -32.2 to 115.5), LatLon(-31.9, 115.5))
        assertNull(n.at(-31.95, 115.5).arrived)
        n.at(-32.0002, 115.5).let { assertEquals("A", it.arrived); assertEquals("B", it.target.name); assertFalse(it.wide) }
        n.at(-32.1005, 115.503).let { assertEquals("B", it.arrived); assertFalse(it.wide) }
        assertTrue(n.at(-32.2, 115.5).finished)
    }

    @Test
    fun passedWideMovesOn() {
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.1 to 115.5, -32.2 to 115.5), LatLon(-31.9, 115.5))
        n.at(-32.0, 115.5)
        assertNull(n.at(-32.09, 115.52).arrived)   // 1 nm off, still short of it
        n.at(-32.101, 115.52).let { assertEquals("B", it.arrived); assertEquals("C", it.target.name); assertTrue(it.wide) }
        // The last one is where you're going: passing it 1 nm off isn't getting there.
        n.at(-32.21, 115.52).let { assertNull(it.arrived); assertFalse(it.finished); assertEquals("C", it.target.name) }
    }

    @Test
    fun cutCorner() {
        // South to B, then east: the boat turns early and never gets level with B.
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.1 to 115.5, -32.1 to 115.7), LatLon(-31.9, 115.5))
        n.at(-32.0, 115.5)
        assertNull(n.at(-32.08, 115.51).arrived)
        assertEquals("C", n.at(-32.08, 115.55).target.name)
    }

    @Test
    fun hairpinNeedsToGetLevel() {
        // Down to B and back up beside the way down: being near the way back isn't having been to B.
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.1 to 115.5, -32.0 to 115.52), LatLon(-31.9, 115.5))
        n.at(-32.0, 115.5)
        assertNull(n.at(-32.05, 115.51).arrived)
        assertNull(n.at(-32.09, 115.515).arrived)
        assertEquals("C", n.at(-32.101, 115.515).target.name)
    }

    @Test
    fun backStaysOnAWaypointAlreadyPassed() {
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.1 to 115.5, -32.2 to 115.5), LatLon(-31.9, 115.5))
        n.at(-32.0, 115.5)
        n.at(-32.05, 115.52)
        assertEquals("C", n.at(-32.11, 115.52).target.name)
        assertTrue(n.previous(LatLon(-32.11, 115.52)))
        assertEquals("B", n.at(-32.11, 115.52).target.name)
        assertEquals("B", n.at(-32.105, 115.51).target.name)
        assertEquals("C", n.at(-32.1, 115.5).target.name)
    }

    @Test
    fun cutAcrossSeveral() {
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.05 to 115.5, -32.06 to 115.5, -32.2 to 115.5), LatLon(-31.9, 115.5))
        n.at(-32.0, 115.5)
        n.at(-32.02, 115.52)
        n.at(-32.07, 115.52)
        assertEquals("D", n.at(-32.071, 115.52).target.name)
    }

    @Test
    fun savedAndCarriedOn() {
        val n = nav()
        n.start(route(-32.0 to 115.5, -32.1 to 115.5, -32.2 to 115.5), LatLon(-31.9, 115.5))
        n.at(-32.0, 115.5)
        n.at(-32.05, 115.52)
        val m = nav().apply { restore(JSONObject(n.toJson().toString())) }
        assertEquals(n.route, m.route)
        assertEquals("B", m.target!!.name)
        val a = n.at(-32.06, 115.52)
        val b = m.at(-32.06, 115.52)
        assertEquals(a.xteNm, b.xteNm, 1e-9)
        assertTrue(m.at(-32.11, 115.52).wide)
        assertNull(nav().toJson())
    }

    @Test
    fun session() {
        val now = 1_000_000_000_000L
        val h = 3_600_000L
        val nav = nav().apply { start(route(-32.0 to 115.5), null) }.toJson()
        val s = Session.fromJson(JSONObject(Session(now, "nav", "fish", nav, LatLon(-32.0, 115.7)).toJson().toString()))
        assertEquals(LatLon(-32.0, 115.7), s.anchor)
        assertEquals("nav" to "fish", s.mode to s.modeAfterNav)
        assertEquals(Session.Anchor.CARRY_ON, s.anchorNow(now + 60_000))
        assertEquals(Session.Anchor.ASK, s.anchorNow(now + 3 * h))
        assertEquals(Session.Anchor.NONE, s.anchorNow(now + 25 * h))
        assertEquals(Session.Anchor.NONE, s.anchorNow(now - 60_000))   // the clock went back: no idea how long ago
        assertTrue(s.keepNav(now + 11 * h))
        assertFalse(s.keepNav(now + 13 * h))
        assertEquals(Session.Anchor.NONE, s.copy(anchor = null).anchorNow(now))
    }
}
