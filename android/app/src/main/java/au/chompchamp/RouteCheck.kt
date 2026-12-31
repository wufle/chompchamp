package au.chompchamp

import kotlin.math.ceil

/**
 * Walks every leg of a route through the chart itself, at full detail: land, shallow water, water with no depth, no-fishing
 * zones, and charted wrecks and rocks close by. No Android classes. Mirrors `checkRoute` in the planner's core.js.
 */
object RouteCheck {
    enum class Level(val sign: String) { STOP("⛔"), WARN("⚠"), INFO("ℹ") }

    data class Issue(val level: Level, val text: String, val at: LatLon)

    /** A charted danger; [kind] as in hazards.geojson. */
    data class Hazard(val kind: String, val name: String, val pos: LatLon)

    const val STEP_M = 10.0
    const val HAZARD_NEAR_M = 100.0
    /** The hazards to keep clear of, and what to call them. The rest are navigation marks. */
    val HAZARD_KINDS = mapOf("rock" to "rock", "wreck" to "wreck", "obstruction" to "obstruction", "danger" to "isolated danger mark")

    /**
     * What to look out for, leg by leg; null if [cancelled]. Slow on a long route, so not on the main thread.
     * [at] reads the chart. [progress] gets 0 to 1.
     */
    fun check(
        waypoints: List<Waypoint>, safetyM: Double, hazards: List<Hazard>, stepM: Double = STEP_M,
        progress: (Double) -> Unit = {}, cancelled: () -> Boolean = { false }, at: (LatLon) -> ChartReader.Result,
    ): List<Issue>? {
        val issues = mutableListOf<Issue>()
        waypoints.zipWithNext().forEachIndexed { leg, (a, b) ->
            val label = "Leg ${leg + 1} (${a.name.ifBlank { "WP${leg + 1}" }} → ${b.name.ifBlank { "WP${leg + 2}" }})"
            val steps = ceil(Geo.distanceNm(a.pos, b.pos) * Geo.M_PER_NM / stepM).toInt().coerceAtLeast(1)
            var land: LatLon? = null
            var unknown: LatLon? = null
            var shallow: Pair<Int, LatLon>? = null
            val zones = linkedMapOf<String, LatLon>()
            for (s in 0..steps) {
                val t = s.toDouble() / steps
                val p = LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
                val r = at(p)
                val d = r.depth
                if (r.land) land = land ?: p
                else if (d == null) unknown = unknown ?: p   // no depth isn't deep: it's not known
                else if (shallow.let { it == null || d.first < it.first }) shallow = d.first to p
                for (z in r.zones) if (z["zone_class"] == "notake") zones.putIfAbsent(z["name"] as? String ?: "", p)
                if (s % 200 == 0) {
                    if (cancelled()) return null
                    progress((leg + t) / (waypoints.size - 1))
                }
            }
            land?.let { issues += Issue(Level.STOP, "$label crosses land", it) }
            shallow?.let { (min, p) ->
                if (min < safetyM) issues += Issue(Level.WARN, "$label: depth may be under ${Units.depthText(safetyM)} " +
                    "(shallowest band starts at ${Units.depthText(min.toDouble())})", p)
            }
            unknown?.let { issues += Issue(Level.WARN, "$label: no depth data for part of this leg", it) }
            for (h in hazards) {
                val what = HAZARD_KINDS[h.kind] ?: continue
                val m = Geo.segDistM(h.pos, a.pos, b.pos)
                if (m <= HAZARD_NEAR_M) issues += Issue(Level.WARN, "$label: passes ${Units.short(m)} from a" +
                    (if (what[0] in "aeiou") "n " else " ") + what + (if (h.name.isBlank()) "" else " (${h.name})"), h.pos)
            }
            zones.forEach { (name, p) ->
                issues += Issue(Level.INFO, "$label passes through no-fishing zone: $name (transit OK, no fishing)", p)
            }
        }
        return issues
    }
}
