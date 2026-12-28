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
            assertTrue(name, expected.isNotEmpty() && expected.keys.all { it in setOf("outcome", "change", "diff", "previous", "repeat") })
            for (raw in listOf(v.getValue("source"), v.getValue("entry")) + v.getValue("history").jsonArray) {
                assertTrue("$name: valid fixture", validEntry(entry(raw)))
            }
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
            expected["diff"]?.let { same(name, it, json.encodeToJsonElement(diffEntries(source, current))) }
            expected["previous"]?.let { same(name, it, previousEntry(history, current)?.id?.let(::JsonPrimitive) ?: JsonNull) }
            expected["repeat"]?.let {
                val before = json.encodeToJsonElement(source)
                // BUG-008's implementer must route through the journal action with its actual grind baseline.
                val (snapshot, applied) = source.brewSnapshot!!.repeat(shown, grinders, v.getValue("lang").jsonPrimitive.content)
                val actual = buildJsonObject { put("applied", applied); put("settingText", snapshot.grinder?.settingText?.let(::JsonPrimitive) ?: JsonNull) }
                same(name, it, actual)
                assertEquals(name, before, json.encodeToJsonElement(source))
            }
        }
    }
}
