package au.chompchamp

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same cases as the planner's tests (web/test.mjs), so both show the same text. */
class UnitsTest {
    @After
    fun reset() {
        Units.speed = Units.Speed.KN; Units.wind = Units.Speed.KN; Units.distance = Units.Distance.NM
        Units.depth = Units.Depth.M; Units.height = Units.Height.M
    }

    @Test
    fun defaultsAreKnotsMilesMetres() {
        assertEquals("12.3", Units.speed(12.34))
        assertEquals("15 kn", Units.speedWhole(15.0))
        assertEquals("12 kn", Units.windText(12.4))
        assertEquals("104 m", Units.distText(104 / 1852.0))
        assertEquals("1.25 nm", Units.distText(1.25))
        assertEquals("12.5", Units.dist(12.5))
        assertEquals("20–25", Units.depthBand("20–25"))
        assertEquals("12–15 m", Units.depthBandText("12–15"))
        assertEquals(">2000 m", Units.depthBandText(">2000"))
        assertEquals("land", Units.depthBandText("land"))
        assertEquals("--", Units.depthBandText("--"))
        assertEquals("1.5 m", Units.heightText(1.5))
        assertEquals("+0.42", Units.tide(0.42))
        assertEquals("50 m", Units.short(50.0))
        assertEquals("93 m", Units.distChoice(0.05))
        assertEquals("0.1 nm", Units.distChoice(0.1))
        assertEquals("37 m", Units.distChoice(0.02))
    }

    @Test
    fun otherUnits() {
        Units.speed = Units.Speed.KMH; Units.wind = Units.Speed.MS; Units.distance = Units.Distance.KM
        Units.depth = Units.Depth.FT; Units.height = Units.Height.FT
        assertEquals("18.5", Units.speed(10.0))
        assertEquals("28 km/h", Units.speedWhole(15.0))
        assertEquals("10 m/s", Units.windText(20.0))
        assertEquals("1.85 km", Units.distText(1.0))
        assertEquals("295 ft", Units.distText(90 / 1852.0))       // under 0.1 km: feet
        assertEquals("66–82", Units.depthBand("20–25"))
        assertEquals("16 ft", Units.depthText(5.0))
        assertEquals("4.9 ft", Units.heightText(1.5))
        assertEquals("+1.4", Units.tide(0.42))
        assertEquals("164 ft", Units.short(50.0))

        Units.distance = Units.Distance.MI; Units.depth = Units.Depth.FM; Units.speed = Units.Speed.MPH
        assertEquals("1.15 mi", Units.distText(1.0))
        assertEquals("2.7–5.5", Units.depthBand("5–10"))
        assertEquals(">1094", Units.depthBand(">2000"))
        assertEquals("11.5", Units.speed(10.0))
    }
}
