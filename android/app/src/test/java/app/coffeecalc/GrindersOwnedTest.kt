package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class GrindersOwnedTest {
    private fun read(p: String) = File("../../shared/$p").readText()
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
    private val vectors = json.parseToJsonElement(read("test-vectors/grinders-owned.json")).jsonObject
    private fun JsonElement.ids() = jsonArray.map { it.jsonPrimitive.content }

    @Test fun ownedVectors() {
        for (row in vectors.getValue("owned").jsonArray) {
            val v = row.jsonObject
            assertEquals(v.getValue("expected").ids(), ownedGrinders(catalog.grind.grinders, v.getValue("input").ids()))
        }
    }

    @Test fun pickVectors() {
        for (row in vectors.getValue("pick").jsonArray) {
            val v = row.jsonObject
            assertEquals(v.getValue("expected").jsonPrimitive.content,
                pickGrinder(catalog.grind.grinders, v.getValue("owned").ids(),
                    v.getValue("default").jsonPrimitive.contentOrNull, v.getValue("last").jsonPrimitive.contentOrNull))
        }
    }

    @Test fun namesShowNonBreakingHyphenDataKeepsHyphenMinus() {
        assertEquals("1Zpresso J\u2011Ultra", "1Zpresso J-Ultra".showName())
        assertEquals("1Zpresso J-Ultra", catalog.grind.grinders.first { it.id == "jultra" }.name)
        assertEquals(false, catalog.grind.grinders.any { '\u2011' in it.name })
    }
}
