package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same cases as the planner's tests (web/test.mjs). */
class VectorsTest {
    private val here = LatLon(-32.0, 115.5)

    @Test
    fun lengthAndMarks() {
        // 12 kn for 6 minutes: 1.2 nm due north, a mark each minute, none at the end.
        val v = Vectors.of(here, 0.0, 12.0, 6, 14.0)!!
        assertEquals(1.2, Geo.distanceNm(here, v.to), 1e-6)
        assertEquals(listOf(false, false, false, false, false), v.marks.map { it.six })
        assertEquals(0.2, Geo.distanceNm(here, v.marks[0].pos), 1e-6)
        // 30 minutes: the six-minute marks are the big ones.
        assertEquals(listOf(6, 12, 18, 24), Vectors.of(here, 90.0, 12.0, 30, 14.0)!!.marks.withIndex().filter { it.value.six }.map { it.index + 1 })
    }

    @Test
    fun crowdedMarksAreLeftOut() {
        // Zoomed out, a minute is a couple of dp: only the six-minute marks are kept, then none.
        assertEquals(listOf(true, true, true, true), Vectors.of(here, 0.0, 12.0, 30, 9.0)!!.marks.map { it.six })
        assertEquals(0, Vectors.of(here, 0.0, 12.0, 30, 6.0)!!.marks.size)
        assertNull(Vectors.of(here, 0.0, 0.0, 6, 14.0))
    }
}
