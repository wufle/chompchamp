package au.chompchamp

import org.json.JSONObject

/**
 * What's under way: the mode, the route being followed and the anchor alarm. Saved as it changes and every minute, so it
 * all carries on if Android restarts the app's screen or closes the app. [seen] is when the app was last running.
 */
data class Session(
    val seen: Long,
    val mode: String,
    val modeAfterNav: String,
    /** From [Navigator.toJson]. */
    val nav: JSONObject?,
    val anchor: LatLon?,
) {
    /** What to do about the anchor alarm when the app starts. */
    enum class Anchor { NONE, CARRY_ON, ASK }

    private fun age(now: Long) = (now - seen).let { if (it < 0) Long.MAX_VALUE else it }

    /** Back within minutes: the app was restarted, not left, so the alarm must not stay off. Later it may no longer be wanted. */
    fun anchorNow(now: Long) = when {
        anchor == null || age(now) > ASK_MS -> Anchor.NONE
        age(now) <= RESTART_MS -> Anchor.CARRY_ON
        else -> Anchor.ASK
    }

    fun keepNav(now: Long) = nav != null && age(now) <= NAV_MS
    fun keepMode(now: Long) = age(now) <= RESTART_MS

    fun toJson(): JSONObject = JSONObject().put("seen", seen).put("mode", mode).put("after", modeAfterNav).apply {
        nav?.let { put("nav", it) }
        anchor?.let { put("anchor", JSONObject().put("lat", it.lat).put("lon", it.lon)) }
    }

    companion object {
        const val RESTART_MS = 15 * 60_000L
        const val NAV_MS = 12 * 3_600_000L
        const val ASK_MS = 24 * 3_600_000L

        fun fromJson(o: JSONObject) = Session(
            o.optLong("seen"), o.optString("mode"), o.optString("after"), o.optJSONObject("nav"),
            o.optJSONObject("anchor")?.let { LatLon(it.getDouble("lat"), it.getDouble("lon")) },
        )
    }
}
