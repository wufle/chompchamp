package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same places as the planner's tests (web/test.mjs), so both offer the same chart for where you are. */
class ChartSetTest {
    private val both = listOf("wa-north", "wa-south")

    @Test
    fun sectionForPlace() {
        assertEquals("wa-south", ChartSet.sectionFor(-32.0533, 115.7491, both))      // Fremantle
        assertEquals("wa-north", ChartSet.sectionFor(-17.96, 122.24, both))          // Broome
        assertEquals("wa-north", ChartSet.sectionFor(-25.9, 113.5, both))            // Shark Bay
        assertEquals("wa-south", ChartSet.sectionFor(-28.77, 114.61, both))          // Geraldton
        assertEquals("wa-south", ChartSet.sectionFor(-35.2, 111.0, both))            // offshore, west of the box
        assertEquals("wa-south", ChartSet.sectionFor(-32.0, 131.0, both))            // just over the SA border
        assertNull(ChartSet.sectionFor(-33.87, 151.21, both))                        // Sydney: too far from WA
        assertNull(ChartSet.sectionFor(-34.93, 138.6, both))                         // Adelaide
        assertEquals("wa-north", ChartSet.sectionFor(-25.9, 113.5, listOf("wa-north")))
        assertNull(ChartSet.sectionFor(-32.0533, 115.7491, listOf("wa-north")))      // only the other one offered
        assertNull(ChartSet.sectionFor(-32.0533, 115.7491, listOf("wa")))            // a section without a box
    }
}
