package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GrinderDialTest {
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
    private fun read(path: String) = File("../../shared/$path").readText()

    @Test fun integrity() {
        // Revision 3: the dial is found by mechanism(g), never by firstUm; every catalog entry passes validGrinder.
        for (g in catalog.grind.grinders) {
            assertEquals(g.id, emptyList<String>(), validGrinder(g))
            if (mechanism(g) == "dial") assertEquals(g.id, "", g.subLabels!!.firstOrNull())
        }
        assertTrue(catalog.grind.grinders.map { it.id }.containsAll(listOf("fellow-ode2", "fellow-opus")))
    }

    @Test fun listUsesDialSteps() {
        val recipe = catalog.brew.recipes.first().copy(grindUm = listOf(600, 750))
        val grinder = catalog.grind.grinders.first { it.id == "fellow-ode2" }
        val part = listParts(recipe, setOf(ListField.GRIND), 2.0, false, grinder).single()
        assertEquals("4.2", grindLabel(part.value.toInt(), grinder))
        assertEquals("6.1", grindLabel(part.to!!, grinder))
    }

    @Test fun vectors() {
        val vectors = json.parseToJsonElement(read("test-vectors/grinder-dial.json")).jsonObject
        for (raw in vectors.getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val g = catalog.grind.grinders.first { it.id == c.getValue("grinder").jsonPrimitive.content }
            val step = grindSetting(c.getValue("um").jsonPrimitive.double, g)!!
            assertEquals(c.getValue("step").jsonPrimitive.int, step)
            assertEquals(c.getValue("label").jsonPrimitive.content, grindLabel(step, g))
        }
        for (raw in vectors.getValue("suggestions").jsonArray) {
            val c = raw.jsonObject
            val g = catalog.grind.grinders.first { it.id == c.getValue("grinder").jsonPrimitive.content }
            val steps = grindSuggestions(c.getValue("grindUm").jsonArray.map { it.jsonPrimitive.double }, g)
            assertEquals(c.getValue("steps").jsonArray.map { it.jsonPrimitive.int }, steps)
            for (lang in listOf("pl", "en")) {
                assertEquals(c.getValue("text").jsonObject.getValue(lang).jsonArray.map { it.jsonPrimitive.content },
                    steps.map { "${grindLabel(it, g)} ${g.unit.of(lang)}" })
            }
        }
    }
}
