package app.coffeecalc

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
}
