package au.chompchamp

/** How long a position stays good. Past that the boat may be somewhere else, so it's shown as old and nothing uses it. */
object FixAge {
    /** GPS gives a fix every second, so a few missed ones mean it's lost. */
    const val GPS_MS = 10_000L
    /** Positions from Wi-Fi and phone towers come less often, and are rougher anyway. */
    const val NETWORK_MS = 60_000L

    fun limitMs(gps: Boolean) = if (gps) GPS_MS else NETWORK_MS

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
