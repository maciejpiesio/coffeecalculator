package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.ListField
import app.coffeecalc.domain.listParts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Same vectors as web/src/lib/listline.test.ts. */
class ListLineTest {
    private fun read(p: String) = File("../../shared/$p").readText()
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))

    @Test fun vectors() {
        for (c in Json.parseToJsonElement(read("test-vectors/list-fields.json")).jsonObject.getValue("cases").jsonArray.map { it.jsonObject }) {
            val r = catalog.brew.recipes.first { it.id == c.getValue("id").jsonPrimitive.content }
            val m = catalog.method(r.method)
            val g = c["grinder"]?.jsonPrimitive?.contentOrNull?.let { id -> catalog.grind.grinders.first { it.id == id } }
            val fields = c.getValue("fields").jsonArray.map { ListField.of(it.jsonPrimitive.content)!! }.toSet()
            val got = listParts(r, fields, m.absorption, m.yieldBased, g)
            val exp = c.getValue("expect").jsonArray.map { it.jsonObject }
            val name = "${c["id"]} ${c["fields"]}"
            assertEquals(name, exp.map { it.getValue("field").jsonPrimitive.content }, got.map { it.field.id })
            got.zip(exp).forEach { (p, e) ->
                assertEquals(name, e.getValue("value").jsonPrimitive.double, p.value, 1e-6)
                assertEquals(name, e["to"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.int, p.to)
                assertEquals(name, e.getValue("labeled").jsonPrimitive.boolean, p.labeled)
            }
        }
    }

    @Test fun defaultsAreCoffeeWaterRatioTime() =
        assertEquals(setOf(ListField.DOSE, ListField.WATER, ListField.RATIO, ListField.TIME), ListField.DEFAULT)

    @Test fun everyCatalogRecipeGivesFiniteNumbers() {
        for (r in catalog.brew.recipes) {
            val m = catalog.method(r.method)
            for (p in listParts(r, ListField.entries.toSet(), m.absorption, m.yieldBased, catalog.grind.grinders.first { it.id == "c40" })) assertTrue("${r.id} ${p.field}", p.value.isFinite() && p.value > 0)
        }
    }
}
