package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Shared comparison contract. Pending flags affect behavior only; every fixture is decoded/validated. */
class ComparisonTest {
    private val vectors = json.parseToJsonElement(File("../../shared/test-vectors/comparison.json").readText()).jsonObject
    private val cases = vectors.getValue("cases").jsonArray.map { it.jsonObject }
    private val grinders by lazy {
        fun read(n: String) = File("../../shared/data/$n.json").readText()
        Catalog(read("methods"), read("grinders"), read("water")).grind.grinders
    }
    private fun merge(a: JsonElement?, b: JsonElement): JsonElement = if (b is JsonObject) {
        val prior = a as? JsonObject ?: JsonObject(emptyMap())
        JsonObject((prior.keys + b.keys).associateWith { k -> b[k]?.let { merge(prior[k], it) } ?: prior.getValue(k) })
    } else b
    private fun input(c: JsonObject) = merge(vectors.getValue("base"), c.getValue("input")).jsonObject
    private fun entry(raw: JsonElement) = json.decodeFromJsonElement<JournalEntry>(raw)
    private fun pending(c: JsonObject) = c["pending"]?.jsonPrimitive?.booleanOrNull == true
    private fun same(name: String, e: JsonElement, a: JsonElement) {
        when {
            e is JsonObject && a is JsonObject -> {
                assertEquals(name, e.keys, a.keys)
                for (k in e.keys) same("$name.$k", e.getValue(k), a.getValue(k))
            }
            e is JsonArray && a is JsonArray -> {
                assertEquals(name, e.size, a.size)
                for (i in e.indices) same("$name[$i]", e[i], a[i])
            }
            e is JsonPrimitive && a is JsonPrimitive && !e.isString && !a.isString && e.doubleOrNull != null && a.doubleOrNull != null ->
                assertEquals(name, e.double, a.double, 1e-9)
            else -> assertEquals(name, e, a)
        }
    }

    @Test fun directAndConcentrateAdditionsCompareInPpm() {
        val water = entry(vectors.getValue("base").jsonObject.getValue("source")).waterSnapshot!!
        val lab = WaterLab(json.decodeFromString<WaterFile>(File("../../shared/data/water.json").readText()).molarMass)
        for (h in listOf("MgSO4_7H2O", "CaCl2_2H2O")) for (b in listOf("NaHCO3", "KHCO3")) {
            val c = water.composition!!.copy(salts = WaterSalts(h, b))
            val direct = water.copy(method = "direct", composition = c.copy(concentrates = null,
                gramsPerLitre = WaterConcentrates(60 * lab.spl(h) / 1000, 20 * lab.spl(b) / 1000)))
            assertEquals(true, sameWater(water.copy(composition = c), direct))
            assertEquals(false, sameWater(water.copy(composition = c), direct.copy(composition = direct.composition!!.copy(
                gramsPerLitre = direct.composition.gramsPerLitre!!.copy(hardness = 0.0)))))
        }
    }

    @Test fun unavailableGrindChangeExplainsWhy() {
        val source = entry(vectors.getValue("base").jsonObject.getValue("source"))
        val change = NextChange("grind", -3.0, "sour")
        for ((e, reason) in listOf(
            source.copy(grind = null) to "noGrind",
            source.copy(grind = "fine") to "noGrind",
            source.copy(grinderId = "k6") to "grinder",
            source.copy(brewSnapshot = source.brewSnapshot!!.copy(grinder = null)) to "grinder",
            source.copy(grind = "0 clicks") to "range"
        )) {
            val result = e.repeatStart(change, grinders, "en")!!
            assertFalse(result.second)
            assertEquals(e.brewSnapshot, result.first)
            assertEquals(reason, result.third)
        }
        assertNull(source.repeatStart(change, grinders, "en")!!.third)
    }

    @Test fun overlaysAndAllInputsIncludingPending() {
        val a = json.parseToJsonElement("""{"nested":{"a":1,"b":2},"values":[1,2]}""")
        val patch = json.parseToJsonElement("""{"nested":{"a":null},"values":[3]}""")
        assertEquals(json.parseToJsonElement("""{"nested":{"a":null,"b":2},"values":[3]}"""), merge(a, patch))
        assertEquals("{\"nested\":{\"a\":1,\"b\":2},\"values\":[1,2]}", a.toString())
        assertEquals(cases.size, cases.map { it.getValue("id").jsonPrimitive.content }.toSet().size)
        assertEquals(cases.any(::pending), vectors["pendingImplementation"]?.jsonPrimitive?.booleanOrNull == true)
        for (c in cases) {
            val name = c.getValue("id").jsonPrimitive.content
            val v = input(c)
            val expected = c.getValue("expected").jsonObject
            assertTrue(name, expected.isNotEmpty() && expected.keys.all { it in setOf("outcome", "change", "diff", "previous", "repeat", "pair") })
            // invalidEntry: the entry is a deliberately inconsistent record that readers reject; the pair must still classify alike on both sides.
            val invalid = c["invalidEntry"]?.jsonPrimitive?.booleanOrNull == true
            for (raw in listOf(v.getValue("source")) + v.getValue("history").jsonArray) assertTrue("$name: valid fixture", validEntry(entry(raw)))
            assertEquals("$name: entry validity", !invalid, validEntry(entry(v.getValue("entry"))))
        }
    }

    @Test fun waterInputRowReplacesTheDerivedWaterRow() {
        for ((id, water) in listOf("r4-water-input-only" to true, "r4-beverage-input-only" to false)) {
            val v = input(cases.first { it.getValue("id").jsonPrimitive.content == id })
            val a = entry(v.getValue("source")); val b = entry(v.getValue("entry"))
            val row = app.coffeecalc.ui.inputRow(a, b, comparePair(a, b, grinders))!!
            assertEquals(id, water, row.water)
            val fields = app.coffeecalc.ui.tableChanges(a, b, input = row).map { it.field }
            // A water input's numbers stay only in its own row; a cup input's Water row and the other derived rows stay.
            assertEquals(id, !water, "water" in fields)
            assertTrue(id, "dose" in fields)
            assertTrue(id, "water" in app.coffeecalc.ui.tableChanges(b, a, input = app.coffeecalc.ui.inputRow(b, a, comparePair(b, a, grinders))).map { it.field } == !water)
        }
    }

    @Test fun behaviorVectors() {
        val failures = mutableListOf<String>()
        for (c in cases) {
            if (c.skipPending()) continue
            val name = c.getValue("id").jsonPrimitive.content
            try { behavior(c, name) } catch (e: AssertionError) { failures += e.message ?: name }
        }
        assertTrue(failures.size.toString() + " failed\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private fun behavior(c: JsonObject, name: String) {
        run {
            val v = input(c)
            val source = entry(v.getValue("source")); val current = entry(v.getValue("entry"))
            val shown = json.decodeFromJsonElement<NextChange>(v.getValue("shown"))
            val history = v.getValue("history").jsonArray.map(::entry)
            val expected = c.getValue("expected").jsonObject
            expected["outcome"]?.let { same(name, it, json.encodeToJsonElement(suggestionOutcome(current, source, shown, grinders))) }
            expected["change"]?.let {
                val recipe = v["recipe"]?.takeUnless { r -> r == JsonNull }?.let { r -> json.decodeFromJsonElement<Recipe>(r) }
                same(name, it, json.encodeToJsonElement(nextChange(current, history, recipe, grinders)))
            }
            expected["pair"]?.let { same(name, it, json.encodeToJsonElement(comparePair(source, current, grinders))) }
            expected["diff"]?.let { same(name, it, json.encodeToJsonElement(diffEntries(source, current))) }
            expected["previous"]?.let { same(name, it, previousEntry(history, current)?.id?.let(::JsonPrimitive) ?: JsonNull) }
            expected["repeat"]?.let {
                val before = json.encodeToJsonElement(source)
                // The journal action: its actual grind is the baseline of a grind change (BUG-008).
                val (snapshot, applied) = source.repeatStart(shown, grinders, v.getValue("lang").jsonPrimitive.content)!!
                val actual = buildJsonObject { put("applied", applied); put("settingText", snapshot.grinder?.settingText?.let(::JsonPrimitive) ?: JsonNull) }
                same(name, it, actual)
                assertEquals(name, before, json.encodeToJsonElement(source))
            }
        }
    }
}
