package au.chompchamp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same views as the planner's tests (web/test.mjs), so both fetch a forecast for the same areas. */
class WindBoxTest {
    private val hour = WindForecast.HOUR

    /** A forecast for the box [WindBox.grid] picks for a view, fetched at 0 and running 200 hours. */
    private fun forecastFor(w: Double, s: Double, e: Double, n: Double): WindForecast {
        val g = WindBox.grid(w, s, e, n)
        val m = g.nx * g.ny * 200
        return WindForecast(g.w, g.s, g.e, g.n, g.nx, g.ny, 0, 200, 0, FloatArray(m), FloatArray(m), FloatArray(m))
    }

    private fun fits(f: WindForecast, w: Double, s: Double, e: Double, n: Double) = WindBox.fits(f, w, s, e, n, false, 1000)

    @Test
    fun gridCoversTheView() {
        for (v in listOf(doubleArrayOf(115.5, -32.2, 115.9, -31.9), doubleArrayOf(112.0, -36.0, 126.0, -20.0))) {
            val g = WindBox.grid(v[0], v[1], v[2], v[3])
            assertTrue(g.nx <= 17 && g.ny <= 17)
            if (v[2] - v[0] < 9) assertTrue(g.w <= v[0] && g.e >= v[2] && g.s <= v[1] && g.n >= v[3])
        }
        val wide = WindBox.grid(105.0, -40.0, 135.0, -10.0)   // the whole coast: the middle 12°
        assertTrue(wide.e - wide.w >= 11.9 && wide.n - wide.s >= 11.9)
    }

    @Test
    fun keptForecastFits() {
        val perth = forecastFor(115.5, -32.2, 115.9, -31.9)
        assertTrue(fits(perth, 115.5, -32.2, 115.9, -31.9))
        assertFalse(fits(perth, 118.0, -32.2, 118.4, -31.9))                // panned along the coast
        assertFalse(fits(perth, 112.0, -36.0, 126.0, -20.0))                // zoomed out: Perth's box is too small
        assertFalse(WindBox.fits(perth, 115.5, -32.2, 115.9, -31.9, false, 4 * hour))   // stale

        val wa = forecastFor(112.0, -36.0, 126.0, -20.0)
        assertTrue(fits(wa, 112.0, -36.0, 126.0, -20.0))
        assertTrue(fits(wa, 113.0, -35.0, 127.0, -19.0))                   // nudged a little
        assertFalse(fits(wa, 112.0, -24.0, 126.0, -8.0))                    // panned north to the Kimberley
        assertFalse(fits(wa, 115.5, -32.2, 115.9, -31.9))                   // zoomed in: too coarse
    }

    @Test
    fun budgetWait() {
        val min = 60_000L
        assertTrue(WindBox.budgetWait(emptyList(), 289, 0) == 0L)
        // Two fetches of 289 points fit in a minute (600), 10 s apart; a third waits for the first to be a minute old.
        assertTrue(WindBox.budgetWait(listOf(0L to 289), 289, 1000) == 9000L)
        assertTrue(WindBox.budgetWait(listOf(0L to 289), 289, 30_000) == 0L)
        assertTrue(WindBox.budgetWait(listOf(0L to 289, 10_000L to 289), 289, 15_000) == 45_000L)
        // A small fetch still waits the 10 s.
        assertTrue(WindBox.budgetWait(listOf(0L to 50), 50, 4000) == 6000L)
        // 15 full fetches (4335 points) in the last hour: the next 289 would pass 4500, so wait for the oldest to drop out.
        val hourFull = (0 until 15).map { it * 3 * min to 289 }
        val now = 45 * min
        assertTrue(WindBox.budgetWait(hourFull, 289, now) == 60 * min - now)
        assertTrue(WindBox.budgetWait(hourFull, 100, now) == 0L)
    }
}
