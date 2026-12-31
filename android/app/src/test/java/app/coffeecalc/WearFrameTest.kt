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

    /** 1.7.1 fix 4: the stable identity the watch keys its buzz on; the language never changes it. */
    @Test fun sessionAndBoundaryAreStableAcrossLanguages() {
        val s = Session.begin(recipe, 0, "uuid-1")
        val pl = wearFrame(s, 0, wall, "pl", Units.METRIC)
        val en = wearFrame(s, 0, wall, "en", Units.METRIC)
        assertEquals("uuid-1", pl.session)
        assertEquals(pl.session to pl.boundary, en.session to en.boundary)
        assertEquals(1, en.boundary)
        assertEquals("uuid-1", wearFrame(s.finish(5), 5, wall, "en", Units.METRIC).session)
    }

    /** 1.20.0: past the planned end the watch counts the drawdown up from the moment the end was crossed. */
    @Test fun overtimeCountsUpFromTheEnd() {
        val end = recipe.timeSec * 1000L
        val (s, _) = Session.begin(recipe, 0, "x").tick(end)
        val f = wearFrame(s, end + 65_000, wall, "pl", Units.METRIC)
        assertEquals("running", f.status)
        assertTrue(f.over)
        assertEquals("Odciek", f.target)
        assertEquals(wall - 65_000, f.stepEnd)
        assertEquals("Drawdown", wearFrame(s, end, wall, "en", Units.METRIC).target)
        val p = wearFrame(s.pause(end + 10_000), end + 99_000, wall, "en", Units.METRIC)
        assertEquals("paused", p.status)
        assertEquals(10_000L, p.stepLeft)
        assertEquals(0L, p.stepEnd)
        assertEquals("done", wearFrame(s.finish(end + 20_000), end + 20_000, wall, "en", Units.METRIC).status)
    }
}

/** W6: a boundary reached silently on the phone is marked quiet for the watch; "none" carries nothing. */
class WearQuietTest {
    private val recipe = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText()).brew.recipes.first()

    @Test fun quietIsCarriedOnlyWhenAsked() {
        val s = Session.begin(recipe, 0, "x")
        assertTrue(wearFrame(s, 0, 0, "en", Units.METRIC, quiet = true).quiet)
        assertTrue(!wearFrame(s, 0, 0, "en", Units.METRIC).quiet)
        assertTrue(!wearFrame(null, 0, 0, "en", Units.METRIC, quiet = true).quiet)
        // The 30-minute cap finishes without a signal: that DONE frame is the quiet one.
        val (capped, signal) = s.tick(recipe.timeSec * 1000L + Session.OVERTIME_LIMIT_MS)
        assertEquals(null, signal)
        assertEquals("done", wearFrame(capped, 0, 0, "en", Units.METRIC, quiet = true).status)
    }
}

/** W4: the frame revision is a persisted counter that starts above the wall-clock seq of older phones. */
class WearRevTest {
    @Test fun revisionGrowsFromTheStoredValueNotTheClock() {
        val first = app.coffeecalc.wear.nextRev(0, 1_700_000_000_000)
        assertEquals(1_700_000_000_000, first)
        assertEquals(first + 1, app.coffeecalc.wear.nextRev(first, 5)) // wall clock set back: still grows
        assertEquals(first + 1, app.coffeecalc.wear.nextRev(first, first + 99_999))
    }
}
