package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.RecipeFile
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.importRecipes
import app.coffeecalc.domain.json
import app.coffeecalc.domain.num
import app.coffeecalc.domain.parseDecimal
import app.coffeecalc.domain.scaleTo
import app.coffeecalc.domain.suggestUrl
import app.coffeecalc.domain.valid
import app.coffeecalc.domain.validBrew
import java.io.File
import java.net.URI
import java.net.URLDecoder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit regressions A01–A04 (shared/test-vectors/audit-regressions.json, roadmap PR 01), same cases as
 * web/src/lib/audit.test.ts. A05 (two browser tabs) has no Android counterpart: one process holds the state.
 * A "known" case still reproduces, so it must fail; AUDIT_SHOW=1 runs it plainly to see the failing assertion.
 * The fix PR removes "known" and the same assertions must pass.
 */
class AuditTest {
    private val shared = File("../../shared")
    private val v = Json.parseToJsonElement(File(shared, "test-vectors/audit-regressions.json").readText()).jsonObject
    private val catalog = Catalog(File(shared, "data/methods.json").readText(), File(shared, "data/grinders.json").readText(), File(shared, "data/water.json").readText())
    private fun recipe(id: String) = catalog.brew.recipes.first { it.id == id }
    private fun absorption(r: Recipe) = catalog.brew.methods.first { it.id == r.method }.absorption
    private fun cup(r: Recipe, ratio: Double = r.water / r.dose) = brewCup(r, Mode.DOSE, r.dose, ratio, absorption(r)).beverage
    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.isKnown() = this["known"]?.jsonPrimitive?.booleanOrNull == true

    private fun check(known: Boolean, name: String, block: () -> Unit) {
        if (System.getenv("AUDIT_SHOW") != null) runCatching(block).onFailure { println("AUDIT $name: $it") }.onSuccess { println("AUDIT $name: ok") }
        else if (!known) block()
        else assertThrows("$name was fixed: remove \"known\" from the vector", AssertionError::class.java) { block() }
    }

    @Test fun saveReopen() {
        for (c in v.getValue("saveReopen").jsonArray.map { it.jsonObject }) check(c.isKnown(), c.str("id")!!) {
            val base = recipe(c.str("recipe")!!)
            val a = absorption(base)
            val value = c.getValue("value").jsonPrimitive.double
            val ratio = c["ratio"]?.jsonPrimitive?.doubleOrNull ?: (base.water / base.dose)
            val preview = brewCup(base, Mode.valueOf(c.str("mode")!!.uppercase()), value, ratio, a)
            val accepted = validBrew(value, ratio, a) && preview.dose > 0 && preview.water > 0
            assertEquals("${c.str("id")} accepted", c.getValue("accepted").jsonPrimitive.content.toBoolean(), accepted)
            if (!accepted) return@check
            val e = c.getValue("expect").jsonObject
            val tol = c["tolerance"]?.jsonPrimitive?.double ?: 0.0
            fun near(actual: Double?, key: String) = e[key]?.jsonPrimitive?.double?.let { want ->
                assertTrue("$key: $actual vs $want", actual != null && abs(actual - want) <= tol)
            }
            near(preview.water, "water"); near(preview.beverage, "beverage")
            val copy = scaleTo(base, preview).copy(id = "mine-audit")
            near(copy.targetYield, "targetYield"); near(copy.bypass, "bypass")
            assertTrue("saved copy valid", copy.valid(catalog.brew.methods))
            assertEquals(preview.water, copy.water, 1e-9)
            assertEquals("last pour = water", preview.water, copy.steps.mapNotNull { it.to }.last(), 1e-9)
            assertEquals("reopened cup", preview.beverage, cup(copy), 1e-9)
            val back = importRecipes(json.encodeToString(RecipeFile.serializer(), RecipeFile(1, listOf(copy))), emptyList(), catalog.brew.methods).single()
            assertEquals("imported cup", preview.beverage, cup(back), 1e-9)
        }
    }

    @Test fun ratioRestore() {
        for (c in v.getValue("ratioRestore").jsonArray.map { it.jsonObject }) check(c.isKnown(), c.str("id")!!) {
            val base = recipe(c.str("recipe")!!)
            val dose = c.getValue("dose").jsonPrimitive.double
            val want = c.getValue("expectWater").jsonPrimitive.double
            val shown = (base.water / base.dose * 10).roundToInt() / 10.0
            // As RecipeScreen does today: a typed value equal to the shown one counts as the default.
            val typed = c.str("typed")?.let { parseDecimal(it)!! } ?: shown
            fun water(r: Double) = brewCup(base, Mode.DOSE, dose, if (r == shown) base.water / base.dose else r, absorption(base)).water
            assertEquals("first open", want, water(typed), 1e-9)
            val saved = if (typed == shown) null else typed // Last.ratio
            assertEquals("after Recent", want, water(parseDecimal(num(saved ?: shown, 1))!!), 1e-9)
        }
    }

    @Test fun community() {
        val c = v.getValue("community").jsonObject
        // Control: plain JSON export/import keeps every catalog recipe.
        val back = importRecipes(json.encodeToString(RecipeFile.serializer(), RecipeFile(1, catalog.brew.recipes)), emptyList(), catalog.brew.methods)
        assertEquals(catalog.brew.recipes.size, back.size)
        back.zip(catalog.brew.recipes).forEach { (b, r) -> assertEquals(r.id, r.copy(id = ""), b.copy(id = "")) }
        // Control: published cup masses.
        for ((id, mass) in c.getValue("cupMass").jsonObject) assertEquals(id, mass.jsonPrimitive.double, cup(recipe(id)), 1e-9)
        // The issue parser is JS (web test runs the full round trip); here the Android link must at least carry
        // every parameter the recipe has, by name, whatever the format.
        check(c.isKnown(), "A04 suggest link") {
            val missing = catalog.brew.recipes.flatMap { r ->
                val text = URI(suggestUrl(r)).rawQuery.split('&').joinToString("\n") { URLDecoder.decode(it, Charsets.UTF_8) }
                val present = listOfNotNull(
                    "bypass".takeIf { r.bypass != null }, "targetYield".takeIf { r.targetYield != null },
                    "minDose".takeIf { r.minDose != null }, "maxDose".takeIf { r.maxDose != null }, "maxWater".takeIf { r.maxWater != null },
                    "tempC".takeIf { r.steps.any { it.tempC != null } }, "valve".takeIf { r.steps.any { it.valve != null } },
                    "durationSec".takeIf { r.steps.any { it.durationSec != null } },
                )
                present.filterNot { text.contains(it) }.map { "${r.id}.$it" }
            }
            assertEquals(emptyList<String>(), missing)
        }
    }
}
