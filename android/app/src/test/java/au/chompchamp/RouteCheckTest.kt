package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same cases as in web/test.mjs. */
class RouteCheckTest {
    private val zone = mapOf<String, Any?>("zone_class" to "notake", "name" to "Z")
    private fun chart(p: LatLon) = when {
        p.lon < 115.4 -> ChartReader.Result(true, land = true)
        p.lon < 115.5 -> ChartReader.Result(true, depth = 20 to 25)
        p.lon < 115.55 -> ChartReader.Result(true, depth = 2 to 5)
        p.lon < 115.6 -> ChartReader.Result(true, depth = 20 to 25, zones = listOf(zone))
        else -> ChartReader.Result(false)
    }
    private val rock = RouteCheck.Hazard("rock", "Bommie", LatLon(-32.0003, 115.45))
    private fun wp(lon: Double) = Waypoint(-32.0, lon, "")
    private fun check(vararg w: Waypoint, hazards: List<RouteCheck.Hazard> = listOf(rock)) =
        RouteCheck.check(w.toList(), 5.0, hazards, stepM = 50.0) { chart(it) }!!

    @Test
    fun findsEverything() {
        val all = check(wp(115.35), wp(115.65))
        val text = all.joinToString("|") { it.text }
        for (t in listOf("Leg 1 (WP1 → WP2) crosses land", "under 5 m (shallowest band starts at 2 m)", "no depth data",
            "passes 33 m from a rock (Bommie)", "no-fishing zone: Z")) assertTrue("$t in $text", t in text)
        assertEquals(5, all.size)
        assertEquals(RouteCheck.Level.STOP, all[0].level)
    }

    @Test
    fun clean() = assertEquals(emptyList<RouteCheck.Issue>(), check(wp(115.46), wp(115.49)))

    /** A bank only one step wide, on a long leg: the zoomed-out map used to hide these. */
    @Test
    fun smallShallowOnALongLeg() {
        val r = RouteCheck.check(listOf(wp(115.0), wp(116.0)), 5.0, emptyList()) {
            ChartReader.Result(true, depth = if (it.lon in 115.50000..115.50015) 1 to 2 else 30 to 40)
        }!!
        assertEquals(1, r.size)
        assertEquals(115.5, r[0].at.lon, 0.001)
    }

    @Test
    fun navigationMarksAreNotHazards() {
        val at = LatLon(-32.0, 115.47)
        val r = check(wp(115.46), wp(115.49), hazards = listOf(RouteCheck.Hazard("port", "1", at), RouteCheck.Hazard("obstruction", "", at)))
        assertEquals(listOf("Leg 1 (WP1 → WP2): passes 0 m from an obstruction"), r.map { it.text })
    }

    @Test
    fun cancelled() = assertNull(RouteCheck.check(listOf(wp(115.46), wp(115.49)), 5.0, emptyList(), cancelled = { true }) { chart(it) })
}
