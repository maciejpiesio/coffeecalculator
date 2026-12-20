package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Units
import app.coffeecalc.wear.wearFrame
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WearFrameTest {
    private fun read(p: String) = File("../../shared/$p").readText()
    private val recipe = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
        .brew.recipes.first { it.steps.size > 2 }
    private val wall = 1_000_000L

    @Test fun noSessionIsNone() = assertEquals("none", wearFrame(null, 0, wall, "en", Units.METRIC).status)

    @Test fun runningAtStartShowsFirstStep() {
        val s = Session.begin(recipe, 0, "x")
        val f = wearFrame(s, 0, wall, "en", Units.METRIC)
        assertEquals("running", f.status)
        assertTrue(f.step, f.step.startsWith("1/"))
        assertTrue(f.stepLen > 0)
        assertEquals(wall + f.stepLen, f.stepEnd)
        assertEquals(recipe.name.of("en"), f.title)
    }

    @Test fun pausedKeepsLeftNotEnd() {
        val s = Session.begin(recipe, 0, "x").pause(2_000)
        val f = wearFrame(s, 5_000, wall, "pl", Units.METRIC)
        assertEquals("paused", f.status)
        assertEquals(0L, f.stepEnd)
        assertEquals(f.stepLen - 2_000, f.stepLeft)
    }

    @Test fun finishedIsDone() {
        val s = Session.begin(recipe, 0, "x").finish(1_000)
        assertEquals("done", wearFrame(s, 1_000, wall, "en", Units.METRIC).status)
    }
}
