package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.ENGINE
import app.coffeecalc.domain.calc
import app.coffeecalc.domain.Entry
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.fieldValue
import app.coffeecalc.domain.json
import app.coffeecalc.domain.kasuya
import app.coffeecalc.domain.parseDecimal
import app.coffeecalc.domain.planBrew
import app.coffeecalc.domain.ratio
import app.coffeecalc.domain.retention
import app.coffeecalc.domain.showField
import app.coffeecalc.domain.valid
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** shared/test-vectors/properties.json (roadmap PR 05): the same 1200 seeded configurations as web/src/lib/properties.test.ts. */
class PropertiesTest {
    private val shared = File("../../shared")
    private val catalog = Catalog(File(shared, "data/methods.json").readText(), File(shared, "data/grinders.json").readText(), File(shared, "data/water.json").readText())
    private val methods = catalog.brew.methods
    private val file = json.parseToJsonElement(File(shared, "test-vectors/properties.json").readText()).jsonObject
    private val tolerance = file.getValue("tolerance").jsonObject.getValue("retention").jsonPrimitive.double

    private fun JsonElement?.num() = (this as? JsonElement)?.takeIf { it !is JsonNull }?.jsonPrimitive?.doubleOrNull
    private fun r1(x: Double) = Math.round(x * 10) / 10.0

    @Test fun sameEngineAndSize() {
        assertEquals(ENGINE, file.getValue("engine").jsonPrimitive.int)
        assertTrue(file.getValue("cases").jsonArray.size >= 1000)
    }

    @Test fun noNumberIsNaNEverywhere() {
        for (el in file.getValue("nonFinite").jsonArray) {
            val c = el.jsonObject
            val r = calc(Mode.valueOf(c.getValue("mode").jsonPrimitive.content.uppercase()), c.getValue("value").jsonPrimitive.double,
                c["ratio"].num() ?: Double.NaN, c.getValue("absorption").jsonPrimitive.double)
            assertTrue("${c["why"]}: $r", r.dose.isNaN() && r.water.isNaN() && r.beverage.isNaN())
        }
    }

    @Test fun everyCaseMatchesTheWeb() {
        val failures = mutableListOf<String>()
        file.getValue("cases").jsonArray.forEachIndexed { i, el ->
            val c = el.jsonObject
            runCatching { check(c) }.onFailure { failures += "case $i ${c["id"]}: ${it.message}" }
        }
        assertTrue(failures.take(10).joinToString("\n") + "\n(${failures.size} failing)", failures.isEmpty())
    }

    private fun eq(label: String, want: Any?, got: Any?) = check(want == got) { "$label: expected $want, got $got" }

    private fun check(c: JsonObject) {
        val id = c.getValue("id").jsonPrimitive.content
        val r = catalog.brew.recipes.first { it.id == id }
        val k = c["kasuya"]?.jsonArray?.map { it.jsonPrimitive.int }
        val base = if (k != null) kasuya(r, k[0], k[1], k[2]) else r
        val absorption = methods.first { it.id == base.method }.absorption
        val mode = Mode.valueOf(c.getValue("mode").jsonPrimitive.content.uppercase())
        val value = c.getValue("value").jsonPrimitive.double
        val ratio = c["ratioText"]?.let { parseDecimal(it.jsonPrimitive.content) ?: Double.NaN } ?: c["ratio"].num() ?: base.ratio
        val want = c.getValue("expect").jsonObject

        val p = planBrew(base, mode, value, ratio, absorption, methods)
        eq("ok", want.getValue("ok").jsonPrimitive.boolean, p.ok)
        val res = want["res"]?.takeIf { it !is JsonNull }?.jsonObject
        val finite = listOf(p.res.dose, p.res.water, p.res.beverage).all { it.isFinite() }
        if (res == null) eq("res", false, finite) else {
            eq("dose", res.getValue("dose").jsonPrimitive.double, p.res.dose)
            eq("water", res.getValue("water").jsonPrimitive.double, p.res.water)
            eq("beverage", res.getValue("beverage").jsonPrimitive.double, p.res.beverage)
            eq("dose quantised", r1(p.res.dose), p.res.dose)
            eq("water whole", Math.round(p.res.water).toDouble(), p.res.water)
        }
        check(abs(retention(base, absorption) - want.getValue("retention").jsonPrimitive.double) <= tolerance) { "retention" }
        val steps = want.getValue("steps").jsonArray.map { it.num() }
        if (p.ok) {
            eq("steps", steps, p.recipe.steps.map { it.to })
            eq("targetYield", want["targetYield"].num(), p.recipe.targetYield)
            eq("bypass", want["bypass"].num(), p.recipe.bypass)
            eq("ice", want["ice"].num(), p.recipe.ice)
        }
        // Switching the shown field never re-plans.
        for (m in Mode.entries) {
            val e = showField(Entry(mode, value), m)
            eq("plan after showing $m", p, planBrew(base, e.mode, e.value, ratio, absorption, methods))
            eq("field $m", if (m == mode) value else p.res.of(m), fieldValue(e, p.res))
        }
        if (!p.ok) return
        // Accepted means it can be saved and read back to the same cup, timeline and pours.
        val saved = json.decodeFromString(Recipe.serializer(), json.encodeToString(Recipe.serializer(), p.recipe))
        eq("saved valid", true, saved.valid(methods))
        val again = planBrew(saved, Mode.DOSE, saved.dose, saved.ratio, absorption, methods)
        eq("reopened ok", true, again.ok)
        eq("reopened cup", p.res, again.res)
        eq("reopened steps", saved.steps, again.recipe.steps)
        eq("times", base.steps.map { it.at }, saved.steps.map { it.at })
        eq("last pour", p.res.water, saved.steps.mapNotNull { it.to }.last())
    }
}
