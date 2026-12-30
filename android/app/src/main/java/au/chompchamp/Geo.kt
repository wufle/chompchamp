package au.chompchamp

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)

/**
 * A recorded track point. [t] = epoch ms, or 0 for points recorded before timestamps existed.
 * [sog] = GPS speed in knots, or -1 if it wasn't recorded.
 */
data class TrackPoint(val lat: Double, val lon: Double, val t: Long, val sog: Double = -1.0) {
    val pos get() = LatLon(lat, lon)
}

/** Great-circle navigation maths. Distances in nautical miles, angles in degrees true. */
object Geo {
    /** An estimated depth band (in metres, as the chart gives it) with its unit: "12–15 m", but "land" or "--" as they are. */
    fun depthText(d: String) = Units.depthBandText(d)

    const val EARTH_NM = 3440.065
    const val M_PER_NM = 1852.0
    const val KN_PER_MS = 1.943844

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)

    fun distanceNm(a: LatLon, b: LatLon): Double {
        val dLat = rad(b.lat - a.lat)
        val dLon = rad(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_NM * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun bearing(a: LatLon, b: LatLon): Double {
        val y = sin(rad(b.lon - a.lon)) * cos(rad(b.lat))
        val x = cos(rad(a.lat)) * sin(rad(b.lat)) -
            sin(rad(a.lat)) * cos(rad(b.lat)) * cos(rad(b.lon - a.lon))
        return (deg(atan2(y, x)) + 360) % 360
    }

    /** Signed cross-track distance of [p] from the track [a]→[b]: positive = right of track. */
    fun crossTrackNm(a: LatLon, b: LatLon, p: LatLon): Double {
        val d13 = distanceNm(a, p) / EARTH_NM
        val t13 = rad(bearing(a, p))
        val t12 = rad(bearing(a, b))
        return asin((sin(d13) * sin(t13 - t12)).coerceIn(-1.0, 1.0)) * EARTH_NM
    }

    /** Distance along the track [a]→[b] to the point abeam [p]. Negative if behind [a]. */
    fun alongTrackNm(a: LatLon, b: LatLon, p: LatLon): Double {
        val d13 = distanceNm(a, p) / EARTH_NM
        val dxt = crossTrackNm(a, b, p) / EARTH_NM
        val at = acos((cos(d13) / cos(dxt)).coerceIn(-1.0, 1.0)) * EARTH_NM
        val ahead = cos(rad(bearing(a, p)) - rad(bearing(a, b))) >= 0
        return if (ahead) at else -at
    }

    /** Metres from [p] to the leg [a]→[b] (flat approximation, fine for a few miles). */
    fun segDistM(p: LatLon, a: LatLon, b: LatLon): Double {
        val m = 60 * M_PER_NM
        val k = cos(rad(p.lat)) * m
        val ax = (a.lon - p.lon) * k
        val ay = (a.lat - p.lat) * m
        val dx = (b.lon - p.lon) * k - ax
        val dy = (b.lat - p.lat) * m - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
        return hypot(ax + t * dx, ay + t * dy)
    }

    /**
     * Has the boat at [p] rounded the turn at [b], on its way from [a] to [c]? The line to cross runs through [b] and halves
     * the turn, so it doesn't matter how far off it's crossed, or if the corner is cut. In a turn of more than 90° the
     * legs run back beside each other and that line means little: there it's getting level with [b].
     */
    fun roundedTurn(a: LatLon, b: LatLon, c: LatLon, p: LatLon): Boolean {
        val k = cos(rad(b.lat))
        fun unit(from: LatLon, to: LatLon): Pair<Double, Double>? {
            val x = (to.lon - from.lon) * k
            val y = to.lat - from.lat
            val len = hypot(x, y)
            return if (len * 60 < 0.01) null else x / len to y / len
        }
        val inward = unit(a, b) ?: return false
        val out = unit(b, c)
        val x = (p.lon - b.lon) * k
        val y = p.lat - b.lat
        val sharp = out == null || inward.first * out.first + inward.second * out.second < 0
        val nx = inward.first + if (sharp) 0.0 else out!!.first
        val ny = inward.second + if (sharp) 0.0 else out!!.second
        return x * nx + y * ny >= 0
    }

    fun destination(from: LatLon, bearingDeg: Double, distNm: Double): LatLon {
        val d = distNm / EARTH_NM
        val t = rad(bearingDeg)
        val lat1 = rad(from.lat)
        val lon1 = rad(from.lon)
        val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(t))
        val lon2 = lon1 + atan2(sin(t) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        return LatLon(deg(lat2), (deg(lon2) + 540) % 360 - 180)
    }

    fun circle(center: LatLon, radiusNm: Double, steps: Int = 64): List<LatLon> =
        (0..steps).map { destination(center, it * 360.0 / steps, radiusNm) }

    fun routeLengthNm(points: List<LatLon>): Double =
        points.zipWithNext().sumOf { (a, b) -> distanceNm(a, b) }

    /** Signed smallest difference a-b in degrees, -180..180. */
    fun angleDiff(a: Double, b: Double): Double = ((a - b + 540) % 360) - 180

    // ---- Formatting ----------------------------------------------------------

    /** For data fields labelled with the distance unit: no unit unless it's a short length. Use [fmtDist] in sentences. */
    fun fmtNm(nm: Double): String = Units.dist(nm)

    /** With its unit: "104 m" or "1.25 nm" (or km, mi, ft: see [Units]). */
    fun fmtDist(nm: Double): String = Units.distText(nm)

    /** "045°". Rounded first, so 359.7 is "000°", not "360°". */
    fun fmtBearing(d: Double) = String.format(Locale.US, "%03d°", ((d % 360 + 360) % 360).roundToInt() % 360)

    /** "350 m @ 045° from boat", or "At the boat" when it's within GPS wobble and the bearing would just spin. */
    fun fromBoat(boat: LatLon, p: LatLon): String {
        val nm = distanceNm(boat, p)
        return if (nm * M_PER_NM < 10) "At the boat" else "${fmtDist(nm)} @ ${fmtBearing(bearing(boat, p))} from boat"
    }

    fun fmtDuration(hours: Double): String {
        if (hours.isNaN() || hours.isInfinite() || hours < 0 || hours > 99) return "--"
        val mins = (hours * 60).roundToInt()
        return if (mins >= 60) String.format(Locale.US, "%dh %02dm", mins / 60, mins % 60) else "${mins}m"
    }

    fun fmtClock(epochMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))

    fun fmtXte(nm: Double): String {
        val side = if (nm >= 0) "R" else "L"
        return "${fmtNm(abs(nm))} $side"
    }

    fun formatDdm(value: Double, isLat: Boolean): String {
        val hemi = if (isLat) (if (value < 0) "S" else "N") else (if (value < 0) "W" else "E")
        // Round first, so 59.9996' becomes the next degree instead of 60.000' (as fmtDdm in the planner).
        val total = Math.round(abs(value) * 60000)
        val d = total / 60000
        val m = (total % 60000) / 1000.0
        return if (isLat) String.format(Locale.US, "%02d°%06.3f'%s", d, m, hemi)
        else String.format(Locale.US, "%03d°%06.3f'%s", d, m, hemi)
    }

    /** A typed position, and whether its latitude was taken as south (it had no sign or letter). */
    data class TypedPosition(val pos: LatLon, val assumedSouth: Boolean)

    private class Tok(val num: Double = 0.0, val sign: String = "", val unit: String = "", val text: String = "",
                      val hemi: Char? = null, val sep: Boolean = false)
    private class Group(val nums: MutableList<Tok> = mutableListOf(), var hemi: Char? = null)

    private val TOKEN = java.util.regex.Pattern.compile("([NSEW])|([-+]?)\\s*(\\d+(?:\\.\\d*)?|\\.\\d+)\\s*([°'\"]?)|([,;/])|(\\s+)")

    /**
     * A position typed in any common way, or null. Mirrors parseLatLon in the planner (tested there): decimal degrees,
     * degrees and decimal minutes, or degrees, minutes and seconds; N S E W before or after each, or a minus sign;
     * °, ', " (and ′ ″ º ’ ”) or spaces between the parts; a comma, semicolon, slash or space between the two; decimal
     * commas; "geo:" links; GPS ddmm.mmm. Latitude first unless letters or a value over 90 say otherwise. With no sign
     * or letter on the latitude, near Australia it's taken as south.
     */
    fun parseLatLon(text: String): TypedPosition? {
        var s = text.trim().uppercase(Locale.ROOT)
        if (s.isEmpty() || s.length > 80) return null
        s = s.replace(Regex("^GEO:"), "").replace(Regex("[?;]Z=.*$"), "")
            .replace(Regex("[′’‘`´]"), "'").replace(Regex("[″”“]|''"), "\"").replace(Regex("[º˚]"), "°")
            .replace(Regex("[−–—]"), "-")
            .replace(Regex("\\b(LATITUDE|LONGITUDE|LAT|LONG|LON|LNG|DEG|DEGREES|MIN|MINS|SEC|SECS)\\b\\.?"), " ")
            .replace(Regex("[:=]"), " ")
        // A comma between digits is a decimal point when nothing else is: no '.' anywhere, and something else
        // (a space, semicolon or letter) separates the two numbers.
        val decimalComma = Regex("(\\d),(\\d)")
        if (!s.contains('.') && Regex("\\d,\\d").containsMatchIn(s) &&
            Regex("\\d[\\s;NSEW°'\"]+[-+NSEW]?\\s*\\d").containsMatchIn(s.replace(decimalComma, "$1.$2"))) {
            s = s.replace(decimalComma, "$1.$2")
        }
        if (Regex("[^\\d\\s.,;/\\-+NSEW°'\"]").containsMatchIn(s)) return null   // other words: a place name
        val tokens = mutableListOf<Tok>()
        val m = TOKEN.matcher(s)
        var i = 0
        while (i < s.length) {
            m.region(i, s.length)
            if (!m.lookingAt()) return null
            when {
                m.group(1) != null -> tokens += Tok(hemi = m.group(1)!![0])
                m.group(3) != null -> tokens += Tok(m.group(3)!!.toDoubleOrNull() ?: return null, m.group(2) ?: "",
                    m.group(4) ?: "", m.group(3)!!)
                m.group(5) != null -> tokens += Tok(sep = true)
            }
            i = m.end()
        }
        // Group: a separator ends one; a letter after numbers ends its group, before numbers starts the next.
        val groups = mutableListOf<Group>()
        var g = Group()
        fun close() { if (g.nums.isNotEmpty() || g.hemi != null) groups += g; g = Group() }
        for (t in tokens) {
            when {
                t.sep -> close()
                t.hemi != null -> if (g.nums.isNotEmpty() && g.hemi == null) { g.hemi = t.hemi; close() } else { close(); g.hemi = t.hemi }
                else -> {
                    // A new degree value (marked with °, or signed) after a group's own numbers starts the next group.
                    if (g.nums.isNotEmpty() && (t.unit == "°" || t.sign.isNotEmpty())) close()
                    g.nums += t
                }
            }
        }
        close()
        // A letter on its own ("3203.198,S,11544.946,E") goes with the numbers before it, or else after it.
        var k = 0
        while (k < groups.size) {
            if (groups[k].nums.isNotEmpty()) { k++; continue }
            val to = listOfNotNull(groups.getOrNull(k - 1), groups.getOrNull(k + 1))
                .firstOrNull { it.nums.isNotEmpty() && it.hemi == null } ?: return null
            to.hemi = groups[k].hemi
            groups.removeAt(k)
        }
        if (groups.size == 1) {
            // Only spaces between everything: split in half (2, 4 or 6 numbers). One letter means one coordinate.
            val n = groups[0].nums
            if (groups[0].hemi != null || n.size % 2 != 0 || n.size < 2 || n.size > 6) return null
            groups.clear()
            groups += Group(n.subList(0, n.size / 2).toMutableList())
            groups += Group(n.subList(n.size / 2, n.size).toMutableList())
        }
        if (groups.size != 2) return null

        class Value(val v: Double, val axis: Char?, val signed: Boolean)
        fun value(x: Group): Value? {
            val n = x.nums
            if (n.size > 3) return null
            var d: Double
            var mi = 0.0
            var se = 0.0
            if (n.size == 1 && n[0].unit.isEmpty() && x.hemi != null && n[0].num >= 100 &&
                Regex("^\\d{4,5}(\\.\\d+)?$").matches(n[0].text)) {
                // GPS style ddmm.mmm / dddmm.mmm with a letter: 3203.198 S
                d = Math.floor(n[0].num / 100)
                mi = n[0].num - d * 100
            } else {
                val order = listOf("°", "'", "\"")
                val part = arrayOfNulls<Double>(3)
                n.forEachIndexed { idx, t ->
                    val at = if (t.unit.isNotEmpty()) order.indexOf(t.unit) else idx
                    part[at] = if (part[at] != null) Double.NaN else t.num
                }
                if (part.any { it != null && it.isNaN() } || part[0] == null) return null
                d = part[0]!!
                mi = part[1] ?: 0.0
                se = part[2] ?: 0.0
                // Minutes and seconds go with whole degrees (minutes), and both under 60.
                if ((part[1] != null && d != Math.floor(d)) || (part[2] != null && mi != Math.floor(mi))) return null
            }
            if (mi >= 60 || se >= 60) return null
            val v = d + mi / 60 + se / 3600
            val neg = n[0].sign == "-" || x.hemi == 'S' || x.hemi == 'W'
            val axis = when (x.hemi) { 'N', 'S' -> 'y'; 'E', 'W' -> 'x'; else -> null }
            return Value(if (neg) -v else v, axis, n[0].sign.isNotEmpty() || x.hemi != null)
        }
        var a = value(groups[0]) ?: return null
        var b = value(groups[1]) ?: return null
        if (a.axis != null && a.axis == b.axis) return null
        // Latitude first, unless the letters or a value over 90 say otherwise.
        if (a.axis == 'x' || b.axis == 'y' || (a.axis == null && b.axis == null && abs(a.v) > 90 && abs(b.v) <= 90)) {
            val t = a; a = b; b = t
        }
        var lat = a.v
        val lon = b.v
        if (abs(lat) > 90 || abs(lon) > 180) return null
        // An Australian chart: an unsigned latitude near Australia is south.
        val assumedSouth = !a.signed && lat > 0 && lon >= 100 && lon <= 170
        if (assumedSouth) lat = -lat
        return TypedPosition(LatLon(lat, lon), assumedSouth)
    }
}
