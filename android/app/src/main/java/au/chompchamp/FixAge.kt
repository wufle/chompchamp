package au.chompchamp

/** How long a position stays good, and which positions are good at all. What isn't is shown as such and nothing uses it. */
object FixAge {
    /** GPS gives a fix every second, so a few missed ones mean it's lost. */
    const val GPS_MS = 10_000L
    /** Positions from Wi-Fi and phone towers come less often, and are rougher anyway. */
    const val NETWORK_MS = 60_000L
    /** A GPS fix this far out or more is no use. "Approximate" location comes as GPS with about 2 km. */
    const val ROUGH_M = 100f
    /** With GPS gone, its last fix beats a rough one for this long: that could put the boat kilometres away. */
    const val KEEP_GPS_MS = 5 * 60_000L

    fun limitMs(gps: Boolean) = if (gps) GPS_MS else NETWORK_MS

    /**
     * Too rough to go by. Anything from Wi-Fi or towers is, whatever accuracy it claims: a router on board is remembered
     * where it was last seen, at home.
     */
    fun rough(gps: Boolean, accuracyM: Float?) = !gps || (accuracyM != null && accuracyM > ROUGH_M)

    /**
     * Should a new fix take the place of the last one? A good one always does. A rough one only if there's nothing better:
     * the last was rougher or has gone old, or was good but too long ago.
     */
    fun replaces(newRough: Boolean, newAccuracyM: Float?, lastRough: Boolean, lastAccuracyM: Float?, lastAgeMs: Long): Boolean = when {
        !newRough -> true
        !lastRough -> lastAgeMs > KEEP_GPS_MS
        else -> lastAgeMs > GPS_MS || (newAccuracyM ?: Float.MAX_VALUE) <= (lastAccuracyM ?: Float.MAX_VALUE)
    }

    /** "40 s", "12 min", "2 h 5 min", "3 days". */
    fun text(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val min = s / 60
        val h = min / 60
        return when {
            s < 60 -> "$s s"
            h < 1 -> "$min min"
            h < 48 -> if (min % 60 == 0L) "$h h" else "$h h ${min % 60} min"
            else -> "${h / 24} days"
        }
    }
}
