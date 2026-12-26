package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class InsightTest {
    private fun vectors(name: String) = json.parseToJsonElement(File("../../shared/test-vectors/$name.json").readText()).jsonObject
    private fun entry(raw: JsonElement) = json.decodeFromJsonElement<JournalEntry>(raw)
    private val sample get() = entry(vectors("next-change").getValue("cases").jsonArray.first().jsonObject.getValue("entry"))

    @Test fun nextChangeVectors() {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val grinders = Catalog(read("methods"), read("grinders"), read("water")).grind.grinders
        for (raw in vectors("next-change").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val result = nextChange(entry(c.getValue("entry")), c.getValue("history").jsonArray.map(::entry), grinders)
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expected"), json.encodeToJsonElement(result))
        }
    }

    @Test fun comparisonVectors() {
        for (raw in vectors("journal-compare").getValue("diff").jsonArray) {
            val c = raw.jsonObject
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expected"),
                json.encodeToJsonElement(diffEntries(entry(c.getValue("a")), entry(c.getValue("b")))))
        }
        for (raw in vectors("journal-compare").getValue("previous").jsonArray) {
            val c = raw.jsonObject
            val entries = c.getValue("entries").jsonArray.map(::entry)
            val current = entries.first { it.id == c.getValue("entry").jsonPrimitive.content }
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expected").jsonPrimitive.contentOrNull,
                previousEntry(entries, current)?.id)
        }
    }

    @Test fun historyFiltersRecipeBeanAndTimeBeforeSwitching() {
        val current = sample.copy(brewedAt = 5000, taste = listOf("sour"), rating = 2)
        val old = current.copy(id = "old", brewedAt = 1000)
        assertEquals("switchLever", nextChange(current, listOf(old)).reason)
        for (unrelated in listOf(old.copy(recipeId = "other"), old.copy(beanId = "bean-other"), old.copy(brewedAt = 6000))) {
            assertEquals("sour", nextChange(current, listOf(unrelated)).reason)
        }
        assertEquals("sour", nextChange(current, listOf(old, old.copy(id = "newer", brewedAt = 2000, taste = listOf("bitter")))).reason)
    }

    @Test fun tasteEditsPersistWithoutChangingSnapshot() {
        val saved = upsertJournal(listOf(sample), sample.copy(taste = listOf("balanced"), dose = 99.0)).single()
        assertEquals(listOf("balanced"), saved.taste)
        assertEquals(sample.dose, saved.dose, 0.0)
    }

    @Test fun comparisonUsesHalfUpRoundingAndTasteSets() {
        val a = sample.copy(dose = 15.05, water = 250.5, ratio = 16.65, taste = listOf("sour", "weak"))
        val b = a.copy(dose = 15.1, water = 251.0, ratio = 16.7, taste = listOf("weak", "sour"))
        assertTrue(diffEntries(a, b).isEmpty())
    }
    @Test fun repeatAppliesOnlyRequestedLeverAndKeepsTheGrindText() {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val recipe = Catalog(read("methods"), read("grinders"), read("water")).brew.recipes.first()
        val e = sample.copy(tempC = 96.0, ratio = 16.0, grind = "22 clicks")
        assertEquals(15.0, e.restoreBrew(NextChange("ratio", -1, "weak")).ratio!!, 0.0)
        assertEquals(98.0, recipe.forJournalRepeat(e, NextChange("temp", 2, "sourSlow")).tempC, 0.0)
        assertEquals(recipe.grindUm, recipe.forJournalRepeat(e, NextChange("grind", -1, "sour")).grindUm)
        assertEquals("22 clicks", e.grind)
        val stepped = recipe.copy(tempC = 90.0, steps = recipe.steps.map { it.copy(tempC = 80.0) })
        assertEquals(88.0, stepped.forJournalRepeat(e, NextChange("temp", 2, "sourSlow")).steps.first().tempC!!, 0.0)
    }

    @Test fun invalidTasteCannotEnterStorage() {
        assertFalse(validEntry(sample.copy(taste = listOf("unknown"))))
        assertFalse(validEntry(sample.copy(taste = listOf("sour", "sour"))))
        val raw = json.encodeToJsonElement(sample).jsonObject
        assertFalse(validEntry(JsonObject(raw + ("taste" to JsonArray(listOf(JsonPrimitive(1)))))))
    }
}
