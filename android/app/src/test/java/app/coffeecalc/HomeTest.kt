package app.coffeecalc

import app.coffeecalc.domain.*
import app.coffeecalc.domain.HomeInput
import app.coffeecalc.domain.HomeSection
import app.coffeecalc.domain.homeSections
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HomeTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun homeSectionVectors() {
        val cases = Json.parseToJsonElement(File("../../shared/test-vectors/home-sections.json").readText()).jsonObject["cases"]!!.jsonArray
        check(cases.isNotEmpty())
        for (c in cases) {
            val o = c.jsonObject
            val input = json.decodeFromJsonElement(HomeInput.serializer(), o["input"]!!)
            val expect = o["expect"]!!.jsonArray.map { json.decodeFromJsonElement(HomeSection.serializer(), it) }
            assertEquals(o["id"]!!.jsonPrimitive.content, expect, homeSections(input))
        }
    }

    @Test fun callersPassTheExactStarts() {
        val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
        val r = catalog.brew.recipes.first { it.dose == 30.0 && it.water == 500.0 }
        assertEquals(HomeStart("dose", 30.0, 500.0 / 30), recentStart(Last(r.id, "dose", 30.0), r))
        assertEquals(HomeStart("water", 400.0, 16.0), recentStart(Last(r.id, "water", 400.0, 16.0), r))
        val snap = BrewSnapshot(1, 1, r, 15.5, SnapInput("beverage", 250.0), SnapMethod(r.method, 2.0, false), 0, 2.0)
        assertEquals(HomeStart("beverage", 250.0, 15.5), entryStart(snap))
        assertEquals(null, entryStart(null))
    }

    @Test fun favoritesFirstKeepsTheListOrderInBothParts() {
        val list = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("b", "d", "a", "c", "e"), favoritesFirst(list, listOf("d", "x", "b")) { it })
        assertEquals(list, favoritesFirst(list, emptyList()) { it })
        assertEquals(list, favoritesFirst(list, listOf("e", "d", "c", "b", "a")) { it })
    }
}
