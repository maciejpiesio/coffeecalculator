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

    private val grinders by lazy {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        Catalog(read("methods"), read("grinders"), read("water")).grind.grinders
    }
    private fun recipe(c: JsonObject) = c["recipe"]?.takeUnless { it == JsonNull }?.let { json.decodeFromJsonElement<Recipe>(it) }
    private fun change(raw: JsonElement?) = raw?.takeUnless { it == JsonNull }?.jsonObject?.let {
        NextChange(it.getValue("kind").jsonPrimitive.content, it.getValue("delta").jsonPrimitive.double,
            it.getValue("reason").jsonPrimitive.content, it["rating"]?.jsonPrimitive?.intOrNull)
    }

    @Test fun nextChangeVectors() {
        val failures = mutableListOf<String>()
        for (raw in vectors("next-change").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            val result = nextChange(entry(c.getValue("entry")), c.getValue("history").jsonArray.map(::entry), recipe(c), grinders)
            if (change(c.getValue("expected")) != result) failures += "${c.getValue("name").jsonPrimitive.content}: expected ${c["expected"]}, got $result"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun ratioPolicyVectors() {
        for (raw in vectors("change-policy").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val expected = c.getValue("expected").takeUnless { it == JsonNull }?.let { json.decodeFromJsonElement<RatioPolicy>(it) }
            assertEquals(c.getValue("name").jsonPrimitive.content, expected,
                ratioPolicy(c.getValue("method").jsonPrimitive.content, c.getValue("ratio").jsonPrimitive.double, recipe(c)))
        }
    }

    @Test fun repeatTempVectors() {
        for (raw in vectors("repeat-temp").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val r = recipe(c)!!
            val expected = json.decodeFromJsonElement<RepeatTemps>(c.getValue("expected"))
            val e = entry(c.getValue("entry"))
            val ch = change(c["change"])
            assertEquals(c.getValue("name").jsonPrimitive.content, expected, repeatTemps(e, r, ch))
            val applied = r.forJournalRepeat(e, ch)
            assertEquals(expected, RepeatTemps(applied.tempC, applied.steps.map { it.tempC }))
        }
    }

    @Test fun suggestionOutcomeVectors() {
        val failures = mutableListOf<String>()
        for (raw in vectors("suggestion-outcome").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            val result = suggestionOutcome(entry(c.getValue("entry")), entry(c.getValue("source")), change(c.getValue("shown"))!!, grinders)
            if (json.decodeFromJsonElement<SuggestionOutcome>(c.getValue("expected")) != result) failures += "${c.getValue("name").jsonPrimitive.content}: expected ${c["expected"]}, got $result"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun suggestionIsRecordedOnlyForALeverAndSurvivesTheJournalFile() {
        assertNull(NextChange("keep", 0, "balanced").recorded("journal-a"))
        assertNull(NextChange("none", 0, "atLimit").recorded("journal-a"))
        val s = NextChange("ratio", -0.5, "weak").recorded("journal-a")!!
        val e = sample.copy(suggestion = s)
        assertEquals(e, readJournalEntry(json.encodeToJsonElement(e)))
        val raw = json.encodeToJsonElement(e).jsonObject
        val bad = JsonObject(raw + ("suggestion" to JsonObject(raw.getValue("suggestion").jsonObject + ("delta" to JsonPrimitive("1")))))
        assertNull(readJournalEntry(bad))
        assertFalse(validEntry(e.copy(suggestion = s.copy(kind = "keep"))))
        // Saving the tasting fields again never edits the snapshot's suggestion.
        assertEquals(s, upsertJournal(listOf(e), e.copy(suggestion = null, rating = 4)).single().suggestion)
    }

    @Test fun comparisonVectors() {
        for (raw in vectors("journal-compare").getValue("diff").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expected"),
                json.encodeToJsonElement(diffEntries(entry(c.getValue("a")), entry(c.getValue("b")))))
        }
        for (raw in vectors("journal-compare").getValue("previous").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            val entries = c.getValue("entries").jsonArray.map(::entry)
            val current = entries.first { it.id == c.getValue("entry").jsonPrimitive.content }
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expected").jsonPrimitive.contentOrNull,
                previousEntry(entries, current)?.id)
        }
    }

    @Test fun historyFiltersRecipeBeanAndTimeBeforeSwitching() {
        val current = sample.copy(brewedAt = 5000, taste = listOf("sour"), rating = 2, beanId = "bean-k", grinderId = "c40", grind = "19 klików")
        val old = current.copy(id = "old", brewedAt = 1000, grind = "20 klików")
        // Legacy entries (no captured recipe, water or physical grinder) never teach H8; comparison.json covers the isolated case.
        assertEquals("sour", nextChange(current, listOf(old), grinders = grinders).reason)
        for (unrelated in listOf(old.copy(recipeId = "other"), old.copy(beanId = "bean-other"), old.copy(brewedAt = 6000), old.copy(beanId = null))) {
            assertEquals("sour", nextChange(current, listOf(unrelated), grinders = grinders).reason)
        }
        assertEquals("sour", nextChange(current, listOf(old, old.copy(id = "newer", brewedAt = 2000, taste = listOf("bitter"))), grinders = grinders).reason)
    }

    @Test fun tasteEditsPersistWithoutChangingSnapshot() {
        val saved = upsertJournal(listOf(sample), sample.copy(taste = listOf("balanced"), dose = 99.0)).single()
        assertEquals(listOf("balanced"), saved.taste)
        assertEquals(sample.dose, saved.dose, 0.0)
    }

    @Test fun comparisonUsesHalfUpRoundingAndTasteSets() {
        val a = sample.copy(dose = 15.05, water = 250.5, ratio = 16.65, taste = listOf("sour", "weak"))
        val b = a.copy(dose = 15.1, water = 251.0, taste = listOf("weak", "sour"))
        assertTrue(diffEntries(a, b).isEmpty())
        // The ratio is exact: 16.65 and 16.7 show the same 1 decimal but differ.
        assertEquals(listOf("ratio"), diffEntries(a, a.copy(ratio = 16.7)).map { it.field })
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
