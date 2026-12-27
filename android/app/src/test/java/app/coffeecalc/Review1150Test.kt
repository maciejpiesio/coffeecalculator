package app.coffeecalc

import app.coffeecalc.domain.*
import app.coffeecalc.ui.initialBrewWater
import app.coffeecalc.ui.machineQualifier
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Codex review of 1.15.0 (Water Lab), Android. */
class Review1150Test {
    private val shared = File("../../shared")
    private val catalog = Catalog(File(shared, "data/methods.json").readText(), File(shared, "data/grinders.json").readText(), File(shared, "data/water.json").readText())
    private val lab = WaterLab(catalog.water.molarMass)

    // (1) Completion Repeat: the finished session's water wins over the remembered preference, like a journal Repeat.
    @Test fun completionRepeatPreselectsTheSessionsWater() {
        val (a, b) = catalog.water.recipes[0] to catalog.water.recipes[1]
        val water = lab.snapshot(a)
        val session = Session.begin(catalog.brew.recipes.first(), 0, "s").copy(brewWater = water)
        val carried = json.decodeFromString<Session>(json.encodeToString(session)).brewWater
        assertEquals(water, carried)
        // What MainActivity passes through Dest.Recipe(water = JSON) reads back the same.
        val restored = readWaterSnapshot(json.parseToJsonElement(json.encodeToString(carried)))
        val repeat = repeatWater(restored, emptyList(), catalog.water.recipes)
        assertEquals(a.id, initialBrewWater(restored, repeat, b.id))
        // No water recorded: the preference stays.
        assertEquals(b.id, initialBrewWater(null, repeatWater(null, emptyList(), catalog.water.recipes), b.id))
    }

    // (3) Chloride counts only the salts (basis added), also for a blend, and the row says so.
    @Test fun chlorideRowIsQualifiedAsSaltsOnly() {
        val spec = MachineSpec(gh = SpecRange(max = 200.0), chloride = SpecRange(max = 30.0))
        val rows = machineCheck(WaterHardness(90.0, 40.0), emptyMap(), spec) // a blend adds no salts
        val cl = rows.single { it.param == "chloride" }
        assertEquals("added", cl.basis)
        assertEquals(R.string.water_salts_only, machineQualifier(cl))
        assertNull(machineQualifier(rows.single { it.param == "gh" }))
        for ((dir, words) in listOf("values" to "from the salts only", "values-pl" to "tylko z soli")) {
            val xml = File("src/main/res/$dir/strings.xml").readText()
            val line = xml.lines().single { "name=\"water_salts_only\"" in it }
            assertTrue(line, "%1\$s" in line && words in line)
        }
    }
}
