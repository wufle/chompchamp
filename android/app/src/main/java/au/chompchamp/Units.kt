package au.chompchamp

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The units things are shown in, picked under Settings → Units. Everything is still worked out and stored in knots,
 * nautical miles and metres; only the text changes. Plain logic, mirrored by Units in the planner's core.js (keep
 * them in step; tested in UnitsTest and web/test.mjs).
 */
object Units {
    /** [key] is what the setting stores (set_u_*): never renumber. */
    enum class Speed(val key: Int, val unit: String, val perKn: Double, val label: String) {
        KN(0, "kn", 1.0, "Knots (kn)"),
        KMH(1, "km/h", 1.852, "Kilometres an hour (km/h)"),
        MPH(2, "mph", 1.150779, "Miles an hour (mph)"),
        MS(3, "m/s", 0.514444, "Metres a second (m/s)"),
    }

    enum class Distance(val key: Int, val unit: String, val perNm: Double, val label: String) {
        NM(0, "nm", 1.0, "Nautical miles (nm)"),
        KM(1, "km", 1.852, "Kilometres (km)"),
        MI(2, "mi", 1.150779, "Miles (mi)"),
    }

    enum class Depth(val key: Int, val unit: String, val perM: Double, val label: String) {
        M(0, "m", 1.0, "Metres (m)"),
        FT(1, "ft", 3.28084, "Feet (ft)"),
        FM(2, "fm", 0.546807, "Fathoms (fm)"),
    }

    /** Wave and tide heights, and short lengths: anchor radius, a vessel's size, distances under a tenth of a mile. */
    enum class Height(val key: Int, val unit: String, val perM: Double, val label: String) {
        M(0, "m", 1.0, "Metres (m)"),
        FT(1, "ft", 3.28084, "Feet (ft)"),
    }

    @Volatile var speed = Speed.KN
    @Volatile var wind = Speed.KN
    @Volatile var distance = Distance.NM
    @Volatile var depth = Depth.M
    @Volatile var height = Height.M

    fun speedOf(key: Int) = Speed.entries.firstOrNull { it.key == key } ?: Speed.KN
    fun distanceOf(key: Int) = Distance.entries.firstOrNull { it.key == key } ?: Distance.NM
    fun depthOf(key: Int) = Depth.entries.firstOrNull { it.key == key } ?: Depth.M
    fun heightOf(key: Int) = Height.entries.firstOrNull { it.key == key } ?: Height.M

    private fun f(digits: Int, v: Double) = String.format(Locale.US, "%.${digits}f", v)

    // ---- Boat speed (SOG, VMG, drift, trips, planning speed, other vessels) ----

    /** "12.3" in the speed unit, no unit (for data fields, which carry it in their label). */
    fun speed(kn: Double) = f(1, kn * speed.perKn)
    fun speedText(kn: Double) = "${speed(kn)} ${speed.unit}"
    /** Whole numbers: "15 kn", "28 km/h". */
    fun speedWhole(kn: Double) = "${(kn * speed.perKn).roundToInt()} ${speed.unit}"

    // ---- Wind ----

    fun wind(kn: Double) = (kn * wind.perKn).roundToInt().toString()
    fun windText(kn: Double) = "${wind(kn)} ${wind.unit}"
    /** A wind speed in knots in the wind unit, for scales and charts. */
    fun windValue(kn: Double) = kn * wind.perKn

    // ---- Distance ----

    /** Under a tenth of the distance unit, shown as a short length (m or ft) instead. */
    private fun isShort(nm: Double) = abs(nm) * distance.perNm < 0.1

    /** For data fields labelled with the distance unit: no unit, unless it's a short length ("104 m"). */
    fun dist(nm: Double): String {
        if (isShort(nm)) return short(nm * Geo.M_PER_NM)
        val v = nm * distance.perNm
        return if (abs(v) < 10) f(2, v) else f(1, v)
    }

    /** With its unit: "104 m", "1.25 nm", "2.32 km". */
    fun distText(nm: Double) = dist(nm) + if (isShort(nm)) "" else " ${distance.unit}"

    /** A distance setting's choice in nm, as a short label: "0.1 nm", "185 m". */
    fun distChoice(nm: Double): String {
        if (isShort(nm)) return short(nm * Geo.M_PER_NM)
        val v = nm * distance.perNm
        return "${trim(if (v < 1) f(2, v) else f(1, v))} ${distance.unit}"
    }

    // ---- Short lengths (anchor radius, a vessel's length, track spacing) ----

    fun short(m: Double) = "${shortValue(m)} ${height.unit}"
    /** Whole metres or feet, no unit. */
    fun shortValue(m: Double) = (m * height.perM).roundToInt().toString()

    // ---- Depth ----

    /** Depth in metres in the depth unit: whole feet, fathoms to one place under 10. */
    fun depth(m: Double): String {
        val v = m * depth.perM
        return if (depth == Depth.FM && abs(v) < 10) trim(f(1, v)) else v.roundToInt().toString()
    }

    fun depthText(m: Double) = "${depth(m)} ${depth.unit}"

    /**
     * A depth band in metres, as the chart gives it ("20–25", ">2000") or a mark keeps it, in the depth unit without
     * the unit; "land", "--" and other words as they are.
     */
    fun depthBand(d: String): String {
        val m = Regex("^(>?)(\\d+(?:\\.\\d+)?)(?:–(\\d+(?:\\.\\d+)?))?$").find(d.trim()) ?: return d
        val (gt, a, b) = m.destructured
        return gt + depth(a.toDouble()) + if (b.isNotEmpty()) "–" + depth(b.toDouble()) else ""
    }

    /** A band with its unit: "12–15 m", "39–49 ft", but "land" or "--" as they are. */
    fun depthBandText(d: String): String {
        val b = depthBand(d)
        return if (b.firstOrNull()?.let { it.isDigit() || it == '>' } == true) "$b ${depth.unit}" else b
    }

    // ---- Heights (waves, tide) ----

    /** One decimal place: "1.5" m or "4.9" ft. */
    fun height(m: Double) = f(1, m * height.perM)
    fun heightText(m: Double) = "${height(m)} ${height.unit}"
    /** A tide height above or below mean sea level, with its sign: "+0.42" m, "+1.4" ft. */
    fun tide(m: Double) = String.format(Locale.US, if (height == Height.M) "%+.2f" else "%+.1f", m * height.perM)

    /** "1.50" -> "1.5", "2.0" -> "2". */
    private fun trim(s: String) = if ('.' in s) s.trimEnd('0').trimEnd('.') else s
}
