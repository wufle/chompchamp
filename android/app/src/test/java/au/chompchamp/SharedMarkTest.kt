package au.chompchamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same cases as the planner's tests (web/test.mjs), so each opens the other's links. */
class SharedMarkTest {
    private val reef = SharedMark(-32.0533, 115.7491, "Dave's reef (2).", "5–10")

    @Test
    fun linkAndMessage() {
        val link = "https://wufle.github.io/chompchamp/#mark=-32.053300,115.749100&name=Dave%27s%20reef%20%282%29%2E&depth=5%E2%80%9310"
        assertEquals(link, reef.link())
        assertEquals("Dave's reef (2).\n32°03.198'S 115°44.946'E\nDepth (est.): 5–10 m\n$link", reef.message())
        assertEquals("https://wufle.github.io/chompchamp/#mark=-32.000000,115.000000&name=A", SharedMark(-32.0, 115.0, "A", "land").link())
    }

    @Test
    fun readsItBack() {
        assertEquals(reef, SharedMark.parse(reef.link()))
        assertEquals(reef, SharedMark.parse("Look:\n${reef.message()}\nsee you there"))
        assertEquals(reef, SharedMark.parse(reef.message().replace("\n", "")))   // pasted into a one-line box
        assertEquals(reef, SharedMark.parse(reef.link().replace(SharedMark.SITE + "#", "chompchamp://mark?")))
        assertEquals(SharedMark(-32.5, 115.0, "🐟 & a=b"), SharedMark.parse(SharedMark(-32.5, 115.0, "🐟 & a=b").link()))
        assertEquals(SharedMark(-32.5, 115.0, "Shared mark"), SharedMark.parse("#mark=-32.5%2C115&name=%zz&depth=%3Cb%3E"))
    }

    @Test
    fun refusesOthers() {
        for (t in listOf("", "-32.05, 115.7", "#mark=", "#mark=abc,1", "#mark=-95,115", "#mark=-32,190", SharedMark.SITE)) assertNull(t, SharedMark.parse(t))
    }
}
