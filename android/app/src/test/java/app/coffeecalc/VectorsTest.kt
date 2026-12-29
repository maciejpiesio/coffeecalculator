package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.WaterCalc
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.kasuya
import app.coffeecalc.domain.calc
import app.coffeecalc.domain.ppmToDh
import app.coffeecalc.domain.ppmToGpg
import app.coffeecalc.domain.scale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import app.coffeecalc.domain.valid
import java.io.File

/** Same vectors as web/src/lib/domain.test.ts: both implementations must agree. */
class VectorsTest {
    private val shared = File("../../shared")
    private fun read(path: String) = File(shared, path).readText()
    private fun vectors(path: String) = Json.parseToJsonElement(read(path)).jsonObject
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
    private val water = WaterCalc(catalog.water.molarMass)
    private fun JsonObject.d(k: String) = getValue(k).jsonPrimitive.double

    @Test fun kasuyaSourceVectors() {
        val base = catalog.brew.recipes.first { it.id == "v60-kasuya-46" }
        for (c in vectors("test-vectors/brew.json").getValue("kasuya").jsonArray.map { it.jsonObject }) {
            val r = kasuya(base, c.d("balance").toInt(), c.d("strength").toInt(), c.d("roast").toInt())
            val e = c.getValue("expect").jsonObject
            assertEquals(e.getValue("targets").jsonArray.map { it.jsonPrimitive.double }, r.steps.mapNotNull { it.to })
            assertEquals(e.getValue("at").jsonArray.map { it.jsonPrimitive.double.toInt() }, r.steps.map { it.at })
            assertEquals(e.d("timeSec").toInt(), r.timeSec)
            assertEquals(c.d("roast"), r.tempC!!, 0.0)
        }
    }

    @Test fun brewCalc() {
        for (c in vectors("test-vectors/brew.json").getValue("calc").jsonArray.map { it.jsonObject }) {
            val mode = Mode.valueOf(c.getValue("mode").jsonPrimitive.content.uppercase())
            val r = calc(mode, c.d("value"), c.d("ratio"), c.d("absorption"))
            val e = c.getValue("expect").jsonObject
            assertEquals(e.d("dose"), r.dose, 1e-9)
            assertEquals(e.d("water"), r.water, 1e-9)
            assertEquals(e.d("beverage"), r.beverage, 1e-9)
        }
    }

    @Test fun brewScale() {
        for (c in vectors("test-vectors/brew.json").getValue("scale").jsonArray.map { it.jsonObject }) {
            val recipe = catalog.brew.recipes.first { it.id == c.getValue("recipe").jsonPrimitive.content }
            val s = scale(recipe, c.d("dose"))
            val e = c.getValue("expect").jsonObject
            assertEquals(e.d("water"), s.water, 1e-9)
            e["ice"]?.let { assertEquals(it.jsonPrimitive.double, s.ice!!, 1e-9) }
            val expected = e.getValue("stepsTo").jsonArray.map { (it as? JsonPrimitive)?.doubleOrNull }
            assertEquals(expected, s.steps.map { it.to })
        }
    }

    @Test fun waterVectors() {
        val v = vectors("test-vectors/water.json")
        for (c in v.getValue("concentrate").jsonArray.map { it.jsonObject }) {
            val r = water.concentrate(c.d("gh"), c.d("kh"), c.d("liters"))
            val e = c.getValue("expect").jsonObject
            assertEquals(e.d("hardnessG"), r.hardnessG, 1e-4)
            assertEquals(e.d("bufferG"), r.bufferG, 1e-4)
            assertEquals(e.d("distilledG"), r.distilledG, 1e-4)
        }
        for (c in v.getValue("direct").jsonArray.map { it.jsonObject }) {
            val r = water.direct(c.d("gh"), c.d("kh"), c.d("liters"))
            val e = c.getValue("expect").jsonObject
            assertEquals(e.d("mgso4G"), r.mgso4G, 1e-4)
            assertEquals(e.d("nahco3G"), r.nahco3G, 1e-4)
        }
        val salt = v.getValue("concentrateSalt").jsonArray[0].jsonObject.getValue("expect").jsonObject
        assertEquals(salt.d("nahco3GPerL"), water.nahco3PerLitre, 1e-4)
        assertEquals(salt.d("mgso4GPerL"), water.mgso4PerLitre, 1e-4)
        val u = v.getValue("units").jsonArray[0].jsonObject
        assertEquals(u.getValue("expect").jsonObject.d("dh"), ppmToDh(u.d("ppm")), 1e-3)
        assertEquals(u.getValue("expect").jsonObject.d("gpg"), ppmToGpg(u.d("ppm")), 1e-3)
    }

    @Test fun copiedRecipePreservesProvenance() {
        for (verified in listOf(true, false)) {
            val original = catalog.brew.recipes.first().copy(verified = verified)
            val copy = scale(original, original.dose * 2).copy(id = "mine-copy")
            assertEquals(verified, copy.verified)
            assertEquals(original.source, copy.source)
        }
    }

    @Test fun validationVectors() {
        val v = vectors("test-vectors/validation.json")
        for (c in v.getValue("brew").jsonArray.map { it.jsonObject }) {
            assertEquals(c.getValue("valid").jsonPrimitive.content.toBoolean(), app.coffeecalc.domain.validBrew(c.d("value"), c.d("ratio"), c.d("absorption")))
        }
        for (c in v.getValue("water").jsonArray.map { it.jsonObject }) {
            assertEquals(c.getValue("valid").jsonPrimitive.content.toBoolean(), app.coffeecalc.domain.validWater(c.d("gh"), c.d("kh"), c.d("liters"), c.getValue("direct").jsonPrimitive.content.toBoolean()))
        }
        assertTrue(!app.coffeecalc.domain.validBrew(Double.NaN, 16.0, 2.0))
    }

    @Test fun portableRecipes() {
        val r = catalog.brew.recipes.first().copy(verified = false)
        val raw = app.coffeecalc.domain.json.encodeToString(app.coffeecalc.domain.RecipeFile(1, listOf(r)))
        assertTrue(raw.contains("\"url\""))
        val first = app.coffeecalc.domain.importRecipes(raw, emptyList(), catalog.brew.methods)
        assertEquals(first, app.coffeecalc.domain.importRecipes(raw, first, catalog.brew.methods))
        val conflict = app.coffeecalc.domain.importRecipes(raw, listOf(r.copy(dose = r.dose + 1)), catalog.brew.methods)
        assertEquals(2, conflict.size)
        assertTrue(conflict.last().id != r.id)
        assertEquals(r.source, conflict.last().source)
        assertEquals(false, conflict.last().verified)
        assertTrue(runCatching { app.coffeecalc.domain.importRecipes("{", first, catalog.brew.methods) }.isFailure)
    }

    @Test fun importRenamesCatalogIds() {
        val r = catalog.brew.recipes.first().let { it.copy(dose = it.dose + 1) }
        val raw = app.coffeecalc.domain.json.encodeToString(app.coffeecalc.domain.RecipeFile(1, listOf(r)))
        val imported = app.coffeecalc.domain.importRecipes(raw, emptyList(), catalog.brew.methods, catalog.brew.recipes).single()
        assertTrue(imported.id.startsWith("mine-"))
    }

    @Test fun communityFileAndFiltering() {
        val shipped = java.io.File("../../shared/community/recipes.json").readText()
        val count = kotlinx.serialization.json.Json.parseToJsonElement(shipped).jsonObject.getValue("recipes").jsonArray.size
        assertEquals(count, app.coffeecalc.domain.parseCommunity(shipped, catalog.brew.recipes, catalog.brew.methods).size)
        val ok = catalog.brew.recipes.first().copy(id = "community-x-1", verified = true)
        val enc = { r: app.coffeecalc.domain.Recipe -> app.coffeecalc.domain.json.encodeToString(app.coffeecalc.domain.Recipe.serializer(), r) }
        val raw = "{\"version\":1,\"recipes\":[${enc(ok)},${enc(ok)},${enc(catalog.brew.recipes.first())},{\"id\":\"community-bad\"}]}"
        val list = app.coffeecalc.domain.parseCommunity(raw, catalog.brew.recipes, catalog.brew.methods)
        assertEquals(listOf("community-x-1"), list.map { it.id })
        assertFalse(list.single().verified)
        assertFalse(ok.copy(source = ok.source.copy(url = "javascript:alert(1)")).valid(catalog.brew.methods))
        val url = app.coffeecalc.domain.suggestUrl(catalog.brew.recipes.first { it.timeSec >= 3600 })
        assertTrue(url, url.contains("template=recipe.yml") && Regex("time=\\d+%3A\\d{2}%3A\\d{2}").containsMatchIn(url))
    }

    @Test fun catalogParses() {
        assertTrue(catalog.brew.recipes.all { r -> catalog.brew.methods.any { it.id == r.method } })
    }

    @Test fun cupAndPours() {
        val wac = catalog.brew.recipes.first { it.id == "aeropress-wac-2019" }
        assertEquals(180.0, brewCup(wac, Mode.DOSE, 30.0, 100.0 / 30, 2.0).beverage, 0.01)
        assertEquals(30.0, brewCup(wac, Mode.BEVERAGE, 180.0, 100.0 / 30, 2.0).dose, 0.01)
        assertEquals(60.0, scale(wac, 15.0).bypass!!, 0.01)
        val base = catalog.brew.recipes.first { it.id == "v60-kasuya-46" }
        assertEquals(listOf(50.0, 120.0, 210.0, 300.0), kasuya(base, 50, 2, 93).steps.mapNotNull { it.to })
    }
}
