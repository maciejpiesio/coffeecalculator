package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** FIX-007 regression sweeps for 1.12.2. Mirror: web/src/lib/regression-1122.test.ts. Checklist: docs/roadmap/fix-007-checklist.md. */
class Regression1122Test {
    private val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
    private val recipes = catalog.brew.recipes

    @Test fun skippingEveryStepStillCompletesTheSession() {
        for (r in recipes) {
            var s = Session.begin(r, 0, "skip")
            var steps = 0
            while (!s.isLast(500)) {
                val n = s.next(500)
                assertEquals(r.id, Signal.STEP, n.signal)
                s = n.s; steps++
            }
            assertEquals(r.id, boundaries(r).size - 1, steps)
            assertEquals(r.id, Signal.END, s.next(500).signal) // the last Next moves to the planned end (overtime)
            val done = s.finish(1500)
            assertEquals(r.id, Status.DONE, done.status)
            assertEquals(r.id, r.timeSec * 1000L, done.planMs(1500))
            val entry = done.journalSnapshot(r.water, 0)
            assertEquals(r.id, 2, entry.actualSec) // 1.5 s running, skipped plan time excluded
            assertTrue(r.id, validEntry(entry))
            assertNull(r.id, done.tick(10_000_000).second)
            assertEquals(r.id, Session.Next(done, null), done.next(10_000_000))
        }
    }

    /** Process death in the same boot: the stored JSON restores as it was, settles silently, and later boundaries still signal. */
    @Test fun sessionRestoredAfterProcessDeath() {
        val r = recipes.first { it.id == "v60-hoffmann-ultimate" }
        val running = Session.begin(r, 1_000, "pd")
        val stored = json.decodeFromString<StoredSession>(json.encodeToString(StoredSession(running, 7)))
        val (back, recovered) = restoreSession(stored, 7, 20_000)
        assertEquals(running, back); assertFalse(recovered)
        val settled = back.settle(20_000)
        assertNull("nothing replays after restore", settled.tick(20_100).second)
        val nextAt = boundaries(r).first { it > 19_000 } + 1_000
        assertEquals(Signal.STEP, settled.tick(nextAt).second)

        val paused = running.pause(5_000)
        assertEquals(paused to false, restoreSession(StoredSession(paused, 7), 7, 50_000))
        val afterReboot = restoreSession(StoredSession(paused, 7), 8, 100)
        assertEquals(Status.PAUSED, afterReboot.first.status); assertTrue(afterReboot.second)
        val done = running.finish(9_000)
        assertEquals("a finished brew is not offered again after a reboot", done to false, restoreSession(StoredSession(done, 7), 8, 100))
        // A clock that went back (anchor in the future) is not trusted even in the same boot.
        assertEquals(Status.PAUSED, restoreSession(StoredSession(running, 7), 7, 500).first.status)
    }

    /** Favourites live in prefs "swiss.v1" (SwissPrefs); a process restart reads the same JSON back. */
    @Test fun favouritesSurviveAProcessRestart() {
        val last = Last(recipes[0].id, "dose", 15.0, 16.7)
        val prefs = SwissPrefs(1, listOf(recipes[2].id, recipes[0].id), last)
        val back = json.decodeFromString<SwissPrefs>(json.encodeToString(prefs))
        assertEquals(prefs, back); assertTrue(back.valid())
        assertEquals("order kept", listOf(recipes[2].id, recipes[0].id), back.favorites)
        assertEquals("unknown fields are dropped", prefs, json.decodeFromString<SwissPrefs>(json.encodeToString(prefs).dropLast(1) + ""","x":1}"""))
        assertFalse("a newer version is not read as v1", SwissPrefs(2).valid())
    }

    @Test fun manualEntriesAndBrewAgainForEveryCatalogRecipe() {
        val g = catalog.grind.grinders.first()
        for (r in recipes) {
            val entry = journalSnapshot(r, r.water, r.ratio, "manual", 1000, "journal-m", g.id, g.name).copy(grind = "${grindLabel(20, g)} ${g.unit.en}")
            assertTrue(r.id, validEntry(entry))
            val imported = mergeJournal(emptyList(), listOf(json.encodeToJsonElement(entry)))
            assertEquals(r.id, listOf(entry), imported.entries)
            assertEquals(r.id, 0, imported.rejected)
            // Without a change.
            assertEquals(r.id, Last(r.id, "dose", r.dose, r.ratio), entry.restoreBrew())
            assertEquals(r.id, g.id, entry.restoreGrinder(catalog.grind.grinders, "other"))
            assertEquals(r.id, RepeatTemps(r.tempC, r.steps.map { it.tempC }), repeatTemps(entry, r))
            assertEquals(r.id, entry.grind, entry.repeatGrind(g, null, "en"))
            // With a change: only the requested lever moves.
            val warm = repeatTemps(entry, r, NextChange("temp", 2, "x")).tempC
            val fits = r.tempC + 2 <= 100 && r.steps.all { it.tempC == null || it.tempC!! + 2 <= 100 }
            assertEquals(r.id, if (fits) r.tempC + 2 else r.tempC, warm, 0.0)
            assertEquals(r.id, repeatTemps(entry, r), repeatTemps(entry, r, NextChange("grind", 1, "x")))
            assertEquals(r.id, "${grindLabel(21, g)} ${g.unit.en}", entry.repeatGrind(g, NextChange("grind", 1, "x"), "en"))
            assertEquals(r.id, "${grindLabel(19, g)} ${g.unit.en}", entry.repeatGrind(g, NextChange("grind", -1, "x"), "en"))
            assertEquals(r.id, r.ratio + 1, entry.restoreBrew(NextChange("ratio", 1, "x")).ratio!!, 1e-9)
        }
    }

    @Test fun decimalSeparatorsAndUnitSystems() {
        for ((c, d) in listOf("16,7" to "16.7", "0,5" to "0.5", " 15 " to "15", ",5" to ".5")) assertEquals(c, parseDecimal(d), parseDecimal(c))
        for (bad in listOf("", "1,2,3", "1.2.3", "abc", "1e3", "1 000")) assertNull(bad, parseDecimal(bad))
        for (r in recipes) for (g in listOf(r.dose, r.water)) {
            assertEquals(r.id, g, toGrams(fromGrams(g, Units.IMPERIAL), Units.IMPERIAL), 1e-9)
            assertTrue(r.id, fmtMass(g, Units.IMPERIAL).endsWith(" oz"))
            assertTrue(r.id, fmtMass(g, Units.METRIC).endsWith(" g"))
            assertTrue(r.id, fmtTemp(r.tempC, Units.IMPERIAL).endsWith(" °F"))
        }
        assertEquals("199 °F", fmtTemp(93.0, Units.IMPERIAL))
        assertEquals(42.52425, toGrams(parseDecimal("1,5")!!, Units.IMPERIAL), 1e-5)
    }
}
