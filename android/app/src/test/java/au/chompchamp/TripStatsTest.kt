package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Test

/** The same track as the planner's tests (web/test.mjs). */
class TripStatsTest {
    @Test
    fun driftingIsNotRunning() {
        // Running at 12 kn for 10 minutes, then drifting at 2 kn while fishing: only the running counts towards the average.
        val run = mutableListOf<TrackPoint>()
        for (i in 0..120) {
            val kn = if (i <= 60) 12.0 else 2.0
            val lat = (run.lastOrNull()?.lat ?: -32.0) - kn / 360 / 60
            run.add(TrackPoint(lat, 115.0, 1_000_000_000_000L + i * 10_000L, kn))
        }
        val s = TripStats.of(run)
        assertEquals(600_000L, s.movingMs)
        assertEquals(12.0, s.avgMovingKn!!, 0.05)
    }
}
