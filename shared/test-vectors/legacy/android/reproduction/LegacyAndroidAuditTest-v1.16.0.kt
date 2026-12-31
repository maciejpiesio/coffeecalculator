package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LegacyAndroidAuditTest {
    @Test fun writeWithThisVersionsDomainCode() {
        val out = File("/private/tmp/claude-501/s/804922286502/scratchpad/android-out/v1.16.0").apply { mkdirs() }
        val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
        val r = catalog.brew.recipes[0].copy(id = "mine-audit", name = Txt("Audyt", "Audit"))
        val m = catalog.brew.methods.first { it.id == r.method }
        val ratio = r.water / r.dose
        var e = journalSnapshot(r, r.water - r.dose * 2, ratio, "manual", 1766797200000L, "journal-audit").copy(note = "Synthetic audit", rating = 4)
        e = e.copy(brewSnapshot = BrewSnapshot.capture(r, planBrew(r, Mode.DOSE, r.dose, ratio, m.absorption, catalog.brew.methods), ratio, Mode.DOSE, r.dose, m, null, null, null))
        assertTrue(validEntry(e))
        fun vec(n: String) = json.parseToJsonElement(File("../../shared/test-vectors/$n.json").readText()).jsonObject
        fun valid(o: JsonObject) = o["valid"]?.jsonPrimitive?.booleanOrNull == true
        // off BEAN0: val beans = listOf(Bean("bean-audit", "Synthetic Kenya"))
        val beans = vec("bean-profile").getValue("valid").jsonArray.map { it.jsonObject }.filter(::valid).mapNotNull { readBean(it.getValue("bean")) }.distinctBy { it.id }.take(4)
        val water = vec("water-profile").getValue("validation").jsonArray.map { it.jsonObject }.filter(::valid).mapNotNull { readWaterProfile(it.getValue("profile")) }.distinctBy { it.id }.take(2)
        val grinders = vec("grinder-calibration").getValue("instances").jsonArray.mapNotNull { readGrinderInstance(it) }.distinctBy { it.id }.take(2)
        assertTrue(beans.isNotEmpty())
        assertTrue(water.isNotEmpty())
        assertTrue(grinders.isNotEmpty())
        // The export exactly as this version's Settings screen wrote it.
        val raw = json.encodeToString(RecipeFile.serializer(), exportFile(listOf(r), listOf(e), beans, null, water, grinders))
        File(out, "coffee-recipes.json").writeText(raw)
        // The internal files exactly as this version's stores wrote them to filesDir.
        JournalStore(File(out, "journal.json")).write(listOf(e))
        BeanStore(File(out, "beans.json")).write(beans.map { BeanRecord(it.id, 1, it) } + BeanRecord("bean-deleted-audit", 2))
        WaterStore(File(out, "water-profiles.json")).write(water)
        GrinderStore(File(out, "grinders.json")).write(grinders)
    }
}
