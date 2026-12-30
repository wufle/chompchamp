package au.chompchamp

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Waypoint(var lat: Double, var lon: Double, var name: String) {
    val pos get() = LatLon(lat, lon)
}

data class Route(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "",
    val waypoints: MutableList<Waypoint> = mutableListOf(),
) {
    fun lengthNm() = Geo.routeLengthNm(waypoints.map { it.pos })

    fun duplicate(newId: Boolean = false) = Route(
        if (newId) UUID.randomUUID().toString() else id, name,
        waypoints.map { it.copy() }.toMutableList(),
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name)
        .put("waypoints", JSONArray().apply {
            waypoints.forEach { put(JSONObject().put("lat", it.lat).put("lon", it.lon).put("name", it.name)) }
        })

    companion object {
        fun fromJson(o: JSONObject) = Route(
            o.getString("id"), o.optString("name"),
            o.getJSONArray("waypoints").let { a ->
                MutableList(a.length()) { i ->
                    a.getJSONObject(i).let { Waypoint(it.getDouble("lat"), it.getDouble("lon"), it.optString("name")) }
                }
            },
        )
    }
}

/** A saved spot: fish caught, a reef, a wreck... */
data class Mark(
    val id: String = UUID.randomUUID().toString(),
    val lat: Double,
    val lon: Double,
    var name: String,
    val time: Long = System.currentTimeMillis(),
    val depth: String? = null,
    /** Photo ids (see [Photos]), oldest first. */
    val photos: MutableList<String> = mutableListOf(),
    /** Name of its [MarkGroup]; "" = ungrouped. */
    var group: String = "",
) {
    val pos get() = LatLon(lat, lon)

    /** False when read from a file that predates groups, so a merge doesn't wipe the group. */
    var groupKnown = true

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("lat", lat).put("lon", lon).put("name", name).put("time", time)
        .put("group", group)
        .apply {
            depth?.let { put("depth", it) }
            if (photos.isNotEmpty()) put("photos", JSONArray().apply { photos.forEach { put(it) } })
        }

    companion object {
        fun fromJson(o: JSONObject) = Mark(
            o.getString("id"), o.getDouble("lat"), o.getDouble("lon"), o.optString("name"),
            o.optLong("time"), if (o.has("depth")) o.getString("depth") else null,
            o.optJSONArray("photos")?.let { a -> MutableList(a.length()) { a.getString(it) } } ?: mutableListOf(),
            MarkGroup.cleanName(o.optString("group")),
        ).also { it.groupKnown = o.has("group") }
    }
}

/** Tiny JSON-file store; everything here is small enough to rewrite on each change. */
class Store(dir: File) {
    private val routesFile = File(dir, "routes.json")
    private val planFile = File(dir, "plan.json")
    private val marksFile = File(dir, "marks.json")
    private val trackFile = File(dir, "track.json")
    private val groupsFile = File(dir, "mark-groups.json")
    private val sessionFile = File(dir, "session.json")

    init { dir.mkdirs() }

    fun routes(): MutableList<Route> = readArray(routesFile).map { Route.fromJson(it) }.toMutableList()
    fun saveRoutes(list: List<Route>) = writeArray(routesFile, list.map { it.toJson() })

    fun plan(): Route = runCatching { Route.fromJson(JSONObject(planFile.readText())) }.getOrElse { Route() }
    fun savePlan(r: Route) = write(planFile, r.toJson().toString())

    fun marks(): MutableList<Mark> = readArray(marksFile).map { Mark.fromJson(it) }.toMutableList()
    fun saveMarks(list: List<Mark>) = writeArray(marksFile, list.map { it.toJson() })

    fun markGroups(): List<MarkGroup> = readArray(groupsFile).map { MarkGroup.fromJson(it) }
    fun saveMarkGroups(list: List<MarkGroup>) = writeArray(groupsFile, list.map { it.toJson() })

    /** What's under way (see [Session]). Not in backups or snapshots. */
    fun session(): Session? = runCatching { Session.fromJson(JSONObject(sessionFile.readText())) }.getOrNull()
    fun saveSession(s: Session) = write(sessionFile, s.toJson().toString())

    /** v2: {"v":2,"pts":[lat,lon,t,...],"sog":[kn or -1,...]} (sog may be missing). v1 (old): [lat,lon,...] without times. */
    fun track(): MutableList<TrackPoint> = runCatching {
        val text = trackFile.readText().trimStart()
        if (text.startsWith("{")) JSONObject(text).let { decodeTrack(it.getJSONArray("pts"), 3, it.optJSONArray("sog")) }
        else decodeTrack(JSONArray(text), 2)
    }.getOrElse { mutableListOf() }

    fun saveTrack(points: List<TrackPoint>) =
        write(trackFile, JSONObject().put("v", 2).put("pts", encodeTrack(points)).put("sog", encodeSog(points)).toString())

    companion object {
        fun encodeTrack(points: List<TrackPoint>) = JSONArray().apply {
            points.forEach { put(it.lat); put(it.lon); put(it.t) }
        }

        /** Speeds go in their own list, so older versions and the planner can still read the points. */
        fun encodeSog(points: List<TrackPoint>) = JSONArray().apply {
            points.forEach { put(if (it.sog >= 0) Math.round(it.sog * 10) / 10.0 else -1.0) }
        }

        /** [stride] 3 = lat,lon,t; 2 = old lat,lon (time unknown → 0). */
        fun decodeTrack(a: JSONArray, stride: Int, sog: JSONArray? = null): MutableList<TrackPoint> =
            MutableList(a.length() / stride) { i ->
                TrackPoint(a.getDouble(i * stride), a.getDouble(i * stride + 1),
                    if (stride == 3) a.getLong(i * stride + 2) else 0L,
                    sog?.optDouble(i, -1.0) ?: -1.0)
            }
    }

    private fun readArray(f: File): List<JSONObject> = runCatching {
        val a = JSONArray(f.readText())
        List(a.length()) { a.getJSONObject(it) }
    }.getOrElse { emptyList() }

    private fun writeArray(f: File, items: List<JSONObject>) =
        write(f, JSONArray().apply { items.forEach { put(it) } }.toString())

    @Synchronized
    private fun write(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }
}
