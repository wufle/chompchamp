package au.chompchamp

import kotlin.math.cos
import kotlin.math.pow

/**
 * Velocity vectors drawn as an ECDIS draws them (IEC 62288, IHO S-52): from the vessel along its course over ground, as
 * long as the distance it covers in the vector time, with a mark every minute and a bigger one every six minutes. Your boat
 * and the AIS targets use the same vector time, so their ends show where each will be at the same moment.
 * Mirrors the planner's `Vectors` in core.js.
 */
object Vectors {
    /** Vector times to pick from in Display, minutes. */
    val TIMES = listOf(3, 6, 12, 30)
    const val DEFAULT_MIN = 6
    /** Marks closer together than this on screen (dp) are left out: the one-minute marks first, then the six-minute ones. */
    const val MIN_GAP_DP = 10.0

    class Mark(val pos: LatLon, val six: Boolean)
    class Vector(val from: LatLon, val to: LatLon, val marks: List<Mark>)

    /** Screen dp per nautical mile at [zoom] (MapLibre's 512 dp tiles, Web Mercator) and latitude [lat]. */
    fun dpPerNm(zoom: Double, lat: Double) = 512.0 * 2.0.pow(zoom) / 360.0 / 60.0 / cos(Math.toRadians(lat))

    /** The vector for [minutes] at [sogKn] towards [cog], with the marks that fit on screen at [zoom]; null if not moving. */
    fun of(pos: LatLon, cog: Double, sogKn: Double, minutes: Int, zoom: Double): Vector? {
        if (!(sogKn > 0) || minutes <= 0) return null
        val to = Geo.destination(pos, cog, sogKn * minutes / 60.0)
        val gap = sogKn / 60.0 * dpPerNm(zoom, pos.lat)
        val step = when { gap >= MIN_GAP_DP -> 1; gap * 6 >= MIN_GAP_DP -> 6; else -> 0 }
        val marks = if (step == 0) emptyList() else (step until minutes step step).map { k ->
            Mark(Geo.destination(pos, cog, sogKn * k / 60.0), k % 6 == 0)
        }
        return Vector(pos, to, marks)
    }
}
