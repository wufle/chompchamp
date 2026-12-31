package au.chompchamp

import au.chompchamp.AnchorWatch.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnchorWatchTest {
    @Test
    fun oneStrayFixIsNotDragging() {
        val w = AnchorWatch(0)
        w.fix(10.0, 5.0, 50.0, 1000)
        w.fix(80.0, 5.0, 50.0, 2000)
        w.fix(80.0, 5.0, 50.0, 3000)
        assertEquals(State.OK, w.state)
        w.fix(12.0, 5.0, 50.0, 4000)
        w.fix(80.0, 5.0, 50.0, 5000)
        assertEquals(State.OK, w.state)
        assertFalse(w.sounding(5000))
    }

    @Test
    fun soundsWhileOutsideAndStopsBackInside() {
        val w = AnchorWatch(0)
        for (i in 1..3) w.fix(60.0, 5.0, 50.0, i * 1000L)
        assertEquals(State.DRAGGING, w.state)
        assertTrue(w.sounding(3000))
        w.fix(49.0, 5.0, 50.0, 4000)
        assertEquals(State.OK, w.state)
        assertFalse(w.sounding(4000))
    }

    @Test
    fun lostGpsSoundsAfterAMinute() {
        val w = AnchorWatch(0)
        w.fix(10.0, 5.0, 50.0, 1000)
        w.tick(61_000)
        assertEquals(State.OK, w.state)
        w.tick(61_001)
        assertEquals(State.NO_GPS, w.state)
        assertTrue(w.sounding(61_001))
        w.fix(10.0, 5.0, 50.0, 62_000)
        assertEquals(State.OK, w.state)
    }

    @Test
    fun fixesTooRoughForTheCircleDontCount() {
        val w = AnchorWatch(0)
        for (i in 1..61) w.fix(500.0, 80.0, 50.0, i * 1000L)
        assertEquals(State.OK, w.state)   // can't say it's dragging either
        w.tick(61_000)
        assertEquals(State.NO_GPS, w.state)
        assertTrue(AnchorWatch.canTell(25.0, 20.0))   // good GPS counts, however small the circle
        assertTrue(AnchorWatch.canTell(null, 20.0))
        assertFalse(AnchorWatch.canTell(31.0, 20.0))
    }

    @Test
    fun draggingStaysDraggingWhenGpsGoes() {
        val w = AnchorWatch(0)
        for (i in 1..3) w.fix(60.0, 5.0, 50.0, i * 1000L)
        w.tick(500_000)
        assertEquals(State.DRAGGING, w.state)
        assertTrue(w.sounding(500_000))
    }

    @Test
    fun silence() {
        val w = AnchorWatch(0)
        for (i in 1..3) w.fix(60.0, 5.0, 50.0, i * 1000L)
        w.silence(3000)
        assertFalse(w.sounding(4000))
        w.fix(80.0, 5.0, 50.0, 5000)
        assertFalse(w.sounding(5000))
        // Swinging in and out at the edge doesn't end the silence, but going a good deal further does.
        w.fix(45.0, 5.0, 50.0, 6000)
        for (i in 7..9) w.fix(60.0, 5.0, 50.0, i * 1000L)
        assertFalse(w.sounding(9000))
        w.fix(86.0, 5.0, 50.0, 10_000)
        assertTrue(w.sounding(10_000))
        // And it only lasts so long.
        w.silence(10_000)
        assertFalse(w.sounding(10_000 + AnchorWatch.SILENCE_MS - 1))
        assertTrue(w.sounding(10_000 + AnchorWatch.SILENCE_MS))
    }

    @Test
    fun silencingLostGpsDoesntSilenceDragging() {
        val w = AnchorWatch(0)
        w.tick(61_000)
        w.silence(61_000)
        assertFalse(w.sounding(62_000))
        for (i in 63..65) w.fix(90.0, 5.0, 50.0, i * 1000L)
        assertTrue(w.sounding(65_000))
    }
}
