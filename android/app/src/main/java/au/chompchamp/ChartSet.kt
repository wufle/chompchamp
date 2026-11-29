package au.chompchamp

import java.io.File
import kotlin.math.cos
import kotlin.math.hypot

/**
 * The chart sections installed in [dir], one file each: "<section>.pmtiles" (wa-south, wa-north; wa.pmtiles is the
 * single chart from before sections, section "wa"). Sections meet at a line and never overlap, so they are shown and
 * looked up together. Mirrors ChartSet in the planner.
 */
class ChartSet(private val dir: File) {

    data class Section(val id: String, val file: File) {
        val title get() = title(id)
    }

    private var list: List<Section>? = null
    private val readers = mutableMapOf<String, ChartReader>()

    /** Installed sections, sorted by id. Call [refresh] after adding or removing one. */
    @Synchronized
    fun sections(): List<Section> = list ?: (dir.listFiles() ?: emptyArray())
        .filter { it.isFile && it.name.endsWith(".pmtiles") && it.name != RELIEF }
        .map { Section(it.name.removeSuffix(".pmtiles"), it) }
        .sortedBy { it.id }
        .also { list = it }

    fun isEmpty() = sections().isEmpty()

    @Synchronized
    fun refresh() {
        list = null
        readers.values.forEach { it.reset() }
        readers.clear()
    }

    fun file(id: String) = File(dir, "$id.pmtiles")

    /**
     * Land, depth and source at a place from the first section with land or a depth there; zones from every section,
     * as a zone is kept whole in one section even where it reaches past the line.
     */
    @Synchronized
    fun at(lat: Double, lon: Double): ChartReader.Result {
        var found: ChartReader.Result? = null
        var first: ChartReader.Result? = null
        val zones = mutableListOf<Map<String, Any?>>()
        for (s in sections()) {
            val r = readers.getOrPut(s.id) { ChartReader(s.file) }
            if (!r.covers(lat, lon)) continue
            val res = r.at(lat, lon)
            if (!res.known) continue
            if (first == null) first = res
            if (found == null && (res.land || res.depth != null)) found = res
            res.zones.forEach { if (it !in zones) zones += it }
        }
        return (found ?: first)?.copy(zones = zones) ?: ChartReader.Result(false)
    }

    companion object {
        /** The offline reef relief pack, kept in the same folder. */
        const val RELIEF = "relief.pmtiles"

        /** The section a chart covers, from its metadata name "ChompChamp chart <id>"; the single chart from
         *  before sections ("ChompChamp WA chart") is "wa". Same as chartSection in the planner. */
        fun sectionOf(name: String?): String =
            Regex("^ChompChamp chart ([a-z0-9-]+)$").find(name ?: "")?.groupValues?.get(1) ?: "wa"

        /** Sections that can't be shown together: one is part of the other ("wa" and "wa-south"). */
        fun clash(a: String, b: String) = a == b || a.startsWith("$b-") || b.startsWith("$a-")

        private val TITLES = mapOf(
            "wa" to "Western Australia (older single chart)",
            "wa-south" to "WA south: Kalbarri to Esperance and the SA border",
            "wa-north" to "WA north: Shark Bay to the Kimberley",
        )

        fun title(id: String) = TITLES[id] ?: id

        /** Each section's box (west, south, east, north), as in pipeline/scripts/sections.py. Same as the planner's. */
        private val BOUNDS = mapOf(
            "wa-north" to doubleArrayOf(112.0, -27.0, 129.0, -13.0),
            "wa-south" to doubleArrayOf(112.0, -36.0, 129.0, -27.0),
        )

        /** Roughly how far [lat], [lon] is from section [id]'s box in km (0 inside); null for a section not known here. */
        fun distanceKm(id: String, lat: Double, lon: Double): Double? {
            val (w, s, e, n) = BOUNDS[id]?.toList() ?: return null
            val dLat = maxOf(s - lat, 0.0, lat - n)
            val dLon = maxOf(w - lon, 0.0, lon - e) * cos(Math.toRadians(lat))
            return 111.2 * hypot(dLat, dLon)
        }

        /**
         * The section of [offered] for a place: the one it lies in, or the nearest within [NEAR_KM] (a boat well
         * offshore, or just over a border); on a line between two, the first. Null when none is near.
         */
        fun sectionFor(lat: Double, lon: Double, offered: Collection<String>): String? =
            offered.mapNotNull { id -> distanceKm(id, lat, lon)?.let { id to it } }
                .filter { it.second <= NEAR_KM }
                .minByOrNull { it.second }?.first

        const val NEAR_KM = 300.0
    }
}
