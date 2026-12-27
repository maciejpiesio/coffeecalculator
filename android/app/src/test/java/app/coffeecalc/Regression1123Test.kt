package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Codex review round 4 of 1.12.2 (Android): step temperature lower bound, snapshot unknown fields at read boundaries. */
class Regression1123Test {
    private fun read(name: String) = File("../../shared/data/$name.json").readText()
    private val catalog = Catalog(read("methods"), read("grinders"), read("water"))
    private val snapshots = json.parseToJsonElement(File("../../shared/test-vectors/brew-snapshot.json").readText()).jsonObject.getValue("snapshots").jsonObject

    @Test fun tempLeverChecksEveryShiftedStepAgainstZero() {
        val base = catalog.brew.recipes.first { it.id == "v60-hoffmann-1cup" }
        val entry = JournalEntry("journal-x", 1000, "session", base.id, base.name, "v60", 15.0, 250.0, 250 / 15.0,
            tempC = 96.0, timeSec = 180, actualSec = 180, taste = listOf("bitter"), grinderId = "fellow-ode2", grind = "11")
        fun stepped(t: Double) = base.copy(tempC = 96.0, steps = base.steps.mapIndexed { i, s -> if (i == 0) s.copy(tempC = t) else s })
        // 1.17.0: temperature only as the grind-limit fallback (R12): bitter on the coarsest Ode setting lowers it by 2 °C.
        val grinders = catalog.grind.grinders
        assertEquals(NextChange("temp", -2, "grindLimit"), nextChange(entry, recipe = stepped(80.0), grinders = grinders))
        // A step at 1 °C would go to −1 °C: the shift is refused, so the lever must not be offered.
        assertNull(shiftTemps(stepped(1.0), 94.0))
        assertNotEquals("temp", nextChange(entry, recipe = stepped(1.0), grinders = grinders).kind)
    }

    private fun JsonElement.with(vararg kv: Pair<String, JsonElement>) = JsonObject(jsonObject + kv)

    @Test fun unknownSnapshotFieldsAreDroppedRecursivelyButTypesStayStrict() {
        val s = snapshots.getValue("roundedWater").jsonObject
        val extra = "x" to JsonPrimitive(1)
        val extended = s.with(extra, "input" to s.getValue("input").with(extra), "method" to s.getValue("method").with(extra),
            "grinder" to JsonObject(mapOf("name" to JsonPrimitive("C40"), "settingText" to JsonPrimitive("20"), "future" to JsonObject(emptyMap()))),
            "bean" to JsonObject(mapOf("name" to JsonPrimitive("Kenya"), "origin" to JsonArray(emptyList()))))
        assertNull("stored form stays strict", validBrewSnapshot(extended))
        val read = assertNotNull(readBrewSnapshot(extended))
        assertEquals(readBrewSnapshot(s)!!.copy(grinder = SnapGrinder(name = "C40", settingText = "20"), bean = SnapBean(name = "Kenya")), read)
        // Wrong types in known fields still reject the whole snapshot.
        assertNull(readBrewSnapshot(extended.with("input" to extended.getValue("input").with("value" to JsonPrimitive("15")))))
        assertNull(readBrewSnapshot(extended.with("bean" to JsonObject(mapOf("name" to JsonPrimitive(1), "origin" to JsonNull)))))
        assertNull(readBrewSnapshot(extended.with("method" to JsonPrimitive("v60"))))
        // A journal entry carrying the extended snapshot is kept, with the known fields only.
        val entry = read.journal("session", 1000, "journal-s")
        val raw = json.encodeToJsonElement(JournalEntry.serializer(), entry).with("brewSnapshot" to extended)
        assertEquals(entry, readJournalEntry(raw))
    }

    private fun <T> assertNotNull(v: T?): T { assertTrue(v != null); return v!! }
}
