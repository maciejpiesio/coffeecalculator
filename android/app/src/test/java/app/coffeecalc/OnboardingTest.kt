package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.ui.starterRecipes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Starter recipe per chosen method, shared with web/src/lib/onboarding.test.ts. */
class OnboardingTest {
    private fun read(p: String) = File("../../shared/$p").readText()
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))

    @Test fun vectors() {
        val base = catalog.brew.recipes.first()
        for (c in Json.parseToJsonElement(read("test-vectors/starter-recipes.json")).jsonObject.getValue("cases").jsonArray.map { it.jsonObject }) {
            val recipes = c.getValue("recipes").jsonArray.map { it.jsonObject }.map {
                base.copy(id = it.getValue("id").jsonPrimitive.content, method = it.getValue("method").jsonPrimitive.content, verified = it.getValue("verified").jsonPrimitive.boolean)
            }
            val methods = c.getValue("methods").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(c["id"].toString(), c.getValue("expect").jsonArray.map { it.jsonPrimitive.content }, starterRecipes(methods, recipes).map { it.id })
        }
    }

    @Test fun catalogMethodsWithRecipesGetOne() {
        val all = catalog.brew.recipes
        val out = starterRecipes(catalog.brew.methods.map { it.id }, all)
        assertEquals(catalog.brew.methods.count { m -> all.any { it.method == m.id } }, out.size)
        for (r in out) assertTrue(r.id, r.verified || all.none { it.method == r.method && it.verified })
    }
}
