package au.chompchamp

import java.util.Locale

/**
 * The Measure tool in Chart mode: a line from a start to an end, with a ring through the end.
 *
 * From the boat it's an EBL and VRM: the bearing and range stay the same as the boat moves, so the line
 * and ring move with it. Drag the start off the boat and it's a plain measure between two fixed points.
 * Plain Kotlin (no Android) so it has JVM tests; mirrored by `Measure` in the planner's core.js.
 */
class Measure(
    /** The start when it isn't the boat. */
    var start: LatLon,
    var bearing: Double,
    var rangeNm: Double,
    var fromBoat: Boolean,
) {
    /** Where the line starts: the boat's position while [fromBoat], else [start]. */
    fun origin(boat: LatLon?): LatLon = if (fromBoat && boat != null) boat else start

    fun end(boat: LatLon?): LatLon = Geo.destination(origin(boat), bearing, rangeNm)

    /** The end was dragged to [p]: new bearing and range from the start. */
    fun moveEnd(p: LatLon, boat: LatLon?) {
        val o = origin(boat)
        bearing = Geo.bearing(o, p)
        rangeNm = Geo.distanceNm(o, p)
    }

    /** The start was dragged to [p]: it leaves the boat, and the end stays where it is. */
    fun moveStart(p: LatLon, boat: LatLon?) {
        val e = end(boat)
        start = p
        fromBoat = false
        moveEnd(e, boat)
    }

    /** Back to measuring from the boat, keeping the end where it is now. */
    fun attachToBoat(boat: LatLon) {
        val e = end(boat)
        start = boat
        fromBoat = true
        moveEnd(e, boat)
    }

    /** Short label on the map: "045° 1.32 nm". */
    fun label(): String = "${Geo.fmtBearing(bearing)} ${Geo.fmtDist(rangeNm)}"

    /** The lines under the buttons. [sogKn] = speed now, for the time it takes to get there. */
    fun summary(sogKn: Double?): String {
        val first = "${Geo.fmtBearing(bearing)}T · ${Geo.fmtDist(rangeNm)}"
        val time = sogKn?.takeIf { it >= 1 && fromBoat }?.let {
            " · " + Geo.fmtDuration(rangeNm / it) + String.format(Locale.US, " at %.1f kn", it)
        }.orEmpty()
        val second = if (fromBoat) "From the boat · drag the ends"
        else "Back ${Geo.fmtBearing(bearing + 180)}T · drag the ends"
        return "$first$time\n$second"
    }

    companion object {
        /** A new measure: from the boat if there's a fix, else between two points [a] and [b] on screen. */
        fun create(boat: LatLon?, a: LatLon, b: LatLon): Measure {
            val o = boat ?: a
            return Measure(o, Geo.bearing(o, b), Geo.distanceNm(o, b), boat != null)
        }
    }
}
