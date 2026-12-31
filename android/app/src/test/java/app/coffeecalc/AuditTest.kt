package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.RecipeFile
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.importRecipes
import app.coffeecalc.domain.json
import app.coffeecalc.domain.planBrew
import app.coffeecalc.domain.Entry
import app.coffeecalc.domain.fieldValue
import app.coffeecalc.domain.retention
import app.coffeecalc.domain.setField
import app.coffeecalc.domain.showField
import app.coffeecalc.domain.ratioInUse
import app.coffeecalc.domain.ratioShown
import app.coffeecalc.domain.ratioToKeep
import app.coffeecalc.domain.LINK_BUDGET
import app.coffeecalc.domain.suggestLink
import app.coffeecalc.domain.suggestUrl
import app.coffeecalc.domain.suggestLink
import app.coffeecalc.domain.LINK_BUDGET
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import app.coffeecalc.domain.valid
import java.io.File
import java.net.URI
import java.net.URLDecoder
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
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
    private fun JsonObject.known() = str("known")

    /**
     * A known bug must fail with exactly its recorded message ("label: expected X to be Y", the same text the web
     * test prints). A pass means it was fixed; any other failure is a new problem and fails the test.
     * AUDIT_SHOW=1 runs every case plainly, so its own failure propagates.
     */
    private fun check(known: String?, name: String, show: Boolean = System.getenv("AUDIT_SHOW") != null, block: () -> Unit) {
        if (known == null || show) return block()
        val e = runCatching(block).exceptionOrNull()
            ?: throw AssertionError("$name was fixed: remove \"known\" from the vector")
        if (e !is AssertionError || e.message?.contains(known) != true)
            throw AssertionError("$name failed differently than the known bug\nwant: $known\ngot: $e", e)
    }

    private fun show(x: Any?): String = when (x) {
        null -> "undefined"
        is Double -> if (x % 1.0 == 0.0) x.toLong().toString() else x.toString()
        else -> x.toString()
    }
    private fun same(label: String, actual: Any?, want: Any?) {
        if (actual != want) throw AssertionError("$label: expected ${show(actual)} to be ${show(want)}")
    }
    private fun near(label: String, actual: Double?, want: Double, tol: Double = 0.0) {
        if (actual == null || abs(actual - want) > tol + 1e-9) throw AssertionError("$label: expected ${show(actual)} to be ${show(want)}")
    }

    @Test fun knownBugMustFailAsRecorded() {
        val sig = "x: expected 1 to be 2"
        check(sig, "same failure", show = false) { same("x", 1.0, 2.0) }
        val other = assertThrows(AssertionError::class.java) { check(sig, "other failure", show = false) { error("boom") } }
        assertTrue(other.message!!.contains("failed differently"))
        val wrongValue = assertThrows(AssertionError::class.java) { check(sig, "other value", show = false) { same("x", 3.0, 2.0) } }
        assertTrue(wrongValue.message!!.contains("failed differently"))
        val fixed = assertThrows(AssertionError::class.java) { check(sig, "fixed", show = false) {} }
        assertTrue(fixed.message!!.contains("was fixed"))
        // AUDIT_SHOW: the case's own failure comes through unchanged.
        val shown = assertThrows(AssertionError::class.java) { check(sig, "show", show = true) { same("x", 1.0, 2.0) } }
        assertEquals(sig, shown.message)
    }

    @Test fun saveReopen() {
        for (c in v.getValue("saveReopen").jsonArray.map { it.jsonObject }) check(c.known(), c.str("id")!!) {
            val base = recipe(c.str("recipe")!!)
            val a = absorption(base)
            val value = c.getValue("value").jsonPrimitive.double
            val ratio = c["ratio"]?.jsonPrimitive?.doubleOrNull ?: (base.water / base.dose)
            val plan = planBrew(base, Mode.valueOf(c.str("mode")!!.uppercase()), value, ratio, a, catalog.brew.methods)
            val preview = plan.res
            val accepted = plan.ok
            same("accepted", accepted, c.getValue("accepted").jsonPrimitive.content.toBoolean())
            if (!accepted) return@check
            val e = c.getValue("expect").jsonObject
            val tol = c["tolerance"]?.jsonPrimitive?.double ?: 0.0
            fun expect(label: String, actual: Double?, key: String) = e[key]?.jsonPrimitive?.double?.let { near(label, actual, it, tol) }
            expect("preview water", preview.water, "water"); expect("preview cup", preview.beverage, "beverage")
            val copy = plan.recipe.copy(id = "mine-audit")
            expect("saved targetYield", copy.targetYield, "targetYield"); expect("saved bypass", copy.bypass, "bypass")
            same("saved copy valid", copy.valid(catalog.brew.methods), true)
            near("saved water", copy.water, preview.water)
            near("last pour = water", copy.steps.mapNotNull { it.to }.last(), preview.water)
            near("reopened cup", cup(copy), preview.beverage)
            val back = importRecipes(json.encodeToString(RecipeFile.serializer(), RecipeFile(1, listOf(copy))), emptyList(), catalog.brew.methods).single()
            near("imported cup", cup(back), preview.beverage)
        }
    }

    @Test fun ratioRestore() {
        for (c in v.getValue("ratioRestore").jsonArray.map { it.jsonObject }) check(c.known(), c.str("id")!!) {
            val base = recipe(c.str("recipe")!!)
            val dose = c.getValue("dose").jsonPrimitive.double
            val want = c.getValue("expectWater").jsonPrimitive.double
            fun water(r: Double) = brewCup(base, Mode.DOSE, dose, r, absorption(base)).water
            // First open: the field shows ratioShown; typing replaces it and marks it touched.
            val typed = c.str("typed")
            val touched = typed != null
            val text = typed ?: ratioShown(base, null).toString()
            near("first open", water(ratioInUse(base, text, touched, null)), want)
            val kept = ratioToKeep(text, touched, null) // Last.ratio
            // Recent: the kept number is used as is, the field untouched.
            near("after Recent", water(ratioInUse(base, ratioShown(base, kept).toString(), false, kept)), want)
        }
    }

    /** Same vectors as the web test (shared/test-vectors/community-links.json): the same decoded link, within budget. */
    @Test fun communityLinksMatchTheWeb() {
        val cl = Json.parseToJsonElement(File(shared, "test-vectors/community-links.json").readText()).jsonObject
        for (c in cl.getValue("cases").jsonArray.map { it.jsonObject }) {
            val r = json.decodeFromJsonElement(Recipe.serializer(), c.getValue("recipe"))
            val e = c.getValue("expect").jsonObject
            val id = c.str("id")
            val link = suggestLink(r)
            same("$id: link of ${link.url.length} characters within budget", link.url.length <= LINK_BUDGET, true)
            same("$id complete", link.complete, e.getValue("complete").jsonPrimitive.boolean)
            same("$id omitted", link.omitted.joinToString(","), e.getValue("omitted").jsonArray.joinToString(",") { it.jsonPrimitive.content })
            // Without recipe data the link is the same text on both sides, so the same length.
            if (!link.complete) same("$id length", link.url.length, e.getValue("length").jsonPrimitive.int)
            val q = URI(link.url).rawQuery.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8) }
            same("$id params", q - "recipe_json", e.getValue("params").jsonObject.mapValues { it.value.jsonPrimitive.content })
            same("$id recipe_json only in a complete link", q.containsKey("recipe_json"), link.complete)
            val data = json.parseToJsonElement(q["recipe_json"] ?: link.payload).jsonObject.getValue("recipe").jsonObject
            val back = json.decodeFromJsonElement(Recipe.serializer(), JsonObject(data + mapOf("id" to JsonPrimitive(r.id), "verified" to JsonPrimitive(r.verified))))
            same("$id recipe data", back, r)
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
        check(c["known"]?.jsonObject?.str("android-link"), "A04 suggest link") {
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
            same("parameters missing from the link", missing.size, 0)
        }
    }

    @Test fun modeSwitchKeepsTheRecipe() {
        for (c in v.getValue("modeSwitch").jsonArray.map { it.jsonObject }) {
            val base = recipe(c.str("recipe")!!)
            val a = absorption(base)
            val dose = c.getValue("dose").jsonPrimitive.double
            fun plan(e: Entry) = planBrew(base, e.mode, e.value, base.water / base.dose, a, catalog.brew.methods)
            var entry = Entry(Mode.DOSE, dose, Mode.DOSE)
            val first = plan(entry)
            same("accepted", first.ok, true)
            for (m in c.getValue("path").jsonArray.map { Mode.valueOf(it.jsonPrimitive.content.uppercase()) }) {
                entry = showField(entry, m)
                val p = plan(entry)
                same("${c.str("id")} recipe after showing $m", p.recipe, first.recipe)
                same("$m field", fieldValue(entry, p.res), if (m == Mode.DOSE) dose else first.res.of(m))
            }
            entry = setField(showField(entry, Mode.WATER), first.res.water)
            same("edited field", entry.mode, Mode.WATER)
        }
    }

    @Test fun acceptedPlanHasPositiveExtract() {
        for (base in catalog.brew.recipes) {
            val a = absorption(base)
            val ret = retention(base, a)
            for (f in listOf(0.5, 1.0, 2.0)) for (d in listOf(0.005, 0.01, 0.03, 0.05, 0.1)) {
                val dose = Math.round(base.dose * f * 10) / 10.0
                val plan = planBrew(base, Mode.DOSE, dose, ret + d, a, catalog.brew.methods)
                if (plan.ok) same("${base.id} $dose g 1:${ret + d} extract > 0", Math.round(plan.res.water - plan.res.dose * ret) > 0, true)
            }
        }
    }

    @Test fun everyRecipePlansSavesAndReopens() {
        for (base in catalog.brew.recipes) for (f in listOf(0.5, 1.0, 2.0)) for (k in listOf(0.9, 1.0, 1.1)) {
            val a = absorption(base)
            val plan = planBrew(base, Mode.DOSE, Math.round(base.dose * f * 10) / 10.0, base.water / base.dose * k, a, catalog.brew.methods)
            if (!plan.ok) continue
            val copy = plan.recipe
            val at = "${base.id} x$f ratio x$k"
            assertTrue(at, copy.valid(catalog.brew.methods))
            assertEquals(at, copy.water, copy.steps.mapNotNull { it.to }.last(), 1e-9)
            assertEquals(at, plan.res.beverage, cup(copy), 1e-9)
            val again = planBrew(copy, Mode.DOSE, copy.dose, copy.water / copy.dose, a, catalog.brew.methods)
            assertEquals(at, listOf(true, plan.res.beverage, copy.water), listOf(again.ok, again.res.beverage, again.recipe.water))
        }
    }

    @Test fun payloadCarriesTheWholeRecipe() {
        // The JS parser reads this payload (web test runs it on the web payload); here: the Android payload is the
        // recipe itself, minus id and trust, and the link stays under the budget for every catalog recipe.
        for (r in catalog.brew.recipes) {
            val link = suggestLink(r)
            assertTrue(r.id, link.complete && link.url.length <= LINK_BUDGET)
            val doc = Json.parseToJsonElement(link.payload).jsonObject
            assertEquals(1, doc.getValue("v").jsonPrimitive.int)
            val back = json.decodeFromJsonElement(Recipe.serializer(), JsonObject(doc.getValue("recipe").jsonObject + ("id" to JsonPrimitive(r.id)) + ("verified" to JsonPrimitive(r.verified))))
            assertEquals(r.id, r.copy(verification = null, scalingPolicy = null), back)
        }
    }
}
