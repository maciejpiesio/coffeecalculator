package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 1.17.0 dial-in engine vectors (spec docs/superpowers/specs/2026-12-29-dial-in-engine.md). Mirrors the web tests. */
class DialInTest {
    private fun vectors(name: String) = json.parseToJsonElement(File("../../shared/test-vectors/$name.json").readText()).jsonObject
    private fun cases(name: String, key: String = "cases") = vectors(name).getValue(key).jsonArray.map { it.jsonObject }
    private fun entry(raw: JsonElement) = json.decodeFromJsonElement<JournalEntry>(raw)
    private fun JsonObject.name() = getValue("name").jsonPrimitive.content
    private fun JsonObject.opt(k: String) = this[k]?.takeUnless { it == JsonNull }
    private fun recipe(c: JsonObject) = c.opt("recipe")?.let { json.decodeFromJsonElement<Recipe>(it) }
    private fun bean(c: JsonObject) = c.opt("bean")?.let { json.decodeFromJsonElement<Bean>(it) }
    private fun num(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

    private val rules by lazy { parseRuleRationale(File("../../shared/data/dial-in-rules.json").readText()) }

    private val grinders by lazy {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        Catalog(read("methods"), read("grinders"), read("water")).grind.grinders
    }

    /** Numbers within 1e-9, null and absent the same, everything else exact. */
    private fun same(a: JsonElement?, b: JsonElement?): Boolean {
        val x = a ?: JsonNull
        val y = b ?: JsonNull
        if (num(x) != null && num(y) != null) return Math.abs(num(x)!! - num(y)!!) <= 1e-9
        return when {
            x is JsonObject && y is JsonObject -> (x.keys + y.keys).all { same(x[it], y[it]) }
            x is JsonArray && y is JsonArray -> x.size == y.size && x.indices.all { same(x[it], y[it]) }
            else -> x == y
        }
    }
    private fun assertSame(what: String, expected: JsonElement?, actual: JsonElement) =
        assertTrue("$what\nexpected $expected\nactual   $actual", same(expected, actual))

    @Test fun strategyVectors() {
        for (c in cases("dial-in-strategy")) assertSame(c.name(), c["expected"],
            json.encodeToJsonElement(strategyFor(c.getValue("method").jsonPrimitive.content, num(c["bypass"]), num(c["ice"]))))
    }

    @Test fun tasteModelVectors() {
        fun tags(k: String, c: JsonObject) = c.opt(k)?.jsonArray?.map { it.jsonPrimitive.content }
        for (c in cases("taste-model")) assertSame(c.name(), c["expected"], json.encodeToJsonElement(tasteModel(tags("taste", c), tags("tasteDetail", c))))
    }

    @Test fun contextVectors() {
        val base = cases("dial-in-context", "comparable").first().getValue("a").jsonObject
        for (c in cases("dial-in-context", "timeSignal")) {
            val e = entry(JsonObject(base + mapOf("method" to c.getValue("method"), "timeSec" to c.getValue("timeSec"), "actualSec" to c.getValue("actualSec"))))
            assertSame(c.name(), c["expected"], json.encodeToJsonElement(timeSignal(e, strategyFor(e.method, null, null))))
        }
        for (c in cases("dial-in-context", "beanAge")) assertSame(c.name(), c["expected"],
            json.encodeToJsonElement(beanAge(c.getValue("brewedAt").jsonPrimitive.long, c.opt("roastedOn")?.jsonPrimitive?.content)))
        for (c in cases("dial-in-context", "comparable")) assertSame(c.name(), c["expected"],
            json.encodeToJsonElement(comparable(entry(c.getValue("a")), entry(c.getValue("b")), grinders)))
        for (c in cases("dial-in-context", "grindNotch"))
            assertEquals(c.name(), c.getValue("expected").jsonPrimitive.int, grindNotch(entry(c.getValue("entry")), grinders))
        for (c in cases("dial-in-context", "observations")) assertSame(c.name(), c["expected"],
            json.encodeToJsonElement(observations(entry(c.getValue("entry")), bean(c))))
    }

    @Test fun decisionVectors() {
        val failures = mutableListOf<String>()
        for (c in cases("dial-in-decision")) {
            if (c.skipPending()) continue
            assertTrue("${c.name()}: the fixture is a valid entry", validEntry(c.getValue("entry")))
            val e = entry(c.getValue("entry"))
            val history = c.getValue("history").jsonArray.map(::entry)
            val record = recommend(e, history, recipe(c), bean(c), grinders)
            val actual = json.encodeToJsonElement(record)
            if (!same(c["expected"], actual)) failures += "${c.name()}\n  expected ${c["expected"]}\n  actual   $actual"
            assertEquals(c.name(), c.getValue("rule").jsonPrimitive.content, record.rule)
            // nextChange is the record's change without the bean.
            val plain = recommend(e, history, recipe(c), null, grinders)
            assertEquals(c.name(), plain.change, nextChange(e, history, recipe(c), grinders))
            assertTrue(c.name(), validRecommendation(record))
            assertEquals(c.name(), record, readRecommendation(actual))
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun statusVectors() {
        val failures = mutableListOf<String>()
        for (c in cases("recommendation-status")) {
            if (c.skipPending()) continue
            val record = json.decodeFromJsonElement<Recommendation>(c.getValue("record"))
            val actual = json.encodeToJsonElement(recommendationStatus(record, c.getValue("entries").jsonArray.map(::entry), grinders))
            if (!same(c["expected"], actual)) failures += "${c.name()}\n  expected ${c["expected"]}\n  actual   $actual"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun copyVectors() {
        val decisions = cases("dial-in-decision").associateBy { it.name() }
        for (c in cases("dial-in-copy")) {
            val record = json.decodeFromJsonElement<Recommendation>(c.getValue("record"))
            // A case names its decision case or comparison case, or (for paths neither reaches) carries a valid record of its own.
            val decision = c.opt("decision")
            val comparison = c.opt("comparison")
            when {
                decision != null -> assertSame("${c.name()} record", decisions.getValue(decision.jsonPrimitive.content)["expected"], c.getValue("record"))
                comparison != null -> {
                    val i = comparisonInput(comparison.jsonPrimitive.content)
                    assertSame("${c.name()} record", json.encodeToJsonElement(recommend(entry(i.getValue("entry")), i.getValue("history").jsonArray.map(::entry),
                        i["recipe"]?.takeUnless { it == JsonNull }?.let { json.decodeFromJsonElement<Recipe>(it) }, null, grinders)), c.getValue("record"))
                }
                else -> assertTrue(c.name(), validRecommendation(record))
            }
            val units = if (c.getValue("units").jsonPrimitive.content == "metric") Units.METRIC else Units.IMPERIAL
            for (l in listOf("pl", "en")) assertSame("${c.name()} $l", c[l], json.encodeToJsonElement(recommendationText(record, l, units, grinders, rules)))
            assertEquals(c.name(), c.getValue("actions").jsonArray.map { it.jsonPrimitive.content },
                recommendationActions(record, c.getValue("recipeExists").jsonPrimitive.boolean))
        }
    }

    @Test fun copyCoversEveryReasonAskAndTag() {
        val v = vectors("dial-in-copy")
        val sample = json.decodeFromJsonElement<Recommendation>(cases("dial-in-copy").first().getValue("record"))
        for ((reason, text) in v.getValue("reasons").jsonObject) for (l in listOf("pl", "en"))
            assertEquals(reason, text.jsonObject.getValue(l).jsonPrimitive.content,
                recommendationText(sample.copy(kind = "none", reason = reason), l, Units.METRIC, grinders).reason)
        for ((ask, text) in v.getValue("asks").jsonObject) for (l in listOf("pl", "en"))
            assertEquals(ask, text.jsonObject.getValue(l).jsonPrimitive.content, recommendationText(sample.copy(ask = ask), l, Units.METRIC, grinders).ask)
        for ((tag, text) in v.getValue("taste").jsonObject) for (l in listOf("pl", "en"))
            assertEquals(tag, text.jsonObject.getValue(l).jsonPrimitive.content, REC_TASTE.getValue(tag).let { if (l == "pl") it.pl else it.en })
    }

    @Test fun knowledgeBaseListsEveryRuleAndVector() {
        val rules = json.parseToJsonElement(File("../../shared/data/dial-in-rules.json").readText()).jsonObject.getValue("rules").jsonArray.map { it.jsonObject }
        for (r in rules) for (l in listOf("pl", "en")) assertTrue(r.getValue("id").toString(), r.getValue("rationale").jsonObject.getValue(l).jsonPrimitive.content.isNotEmpty())
        val ids = rules.map { it.getValue("id").jsonPrimitive.content }.toSet()
        for (c in cases("dial-in-decision")) assertTrue(c.name(), c.getValue("rule").jsonPrimitive.content in ids)
        for (r in rules) for (ref in r.getValue("vectors").jsonArray.map { it.jsonPrimitive.content }) {
            val (file, case) = ref.split('#', limit = 2).let { it[0] to it.getOrNull(1) }
            val f = File("../../shared/test-vectors/$file")
            assertTrue(ref, f.exists())
            if (case != null) {
                val o = json.parseToJsonElement(f.readText()).jsonObject
                val found = o[case] != null || o.values.any { v -> v is JsonArray && v.any { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull == case } }
                assertTrue(ref, found)
            }
        }
    }

    @Test fun recordIsStoredOnlyByAnActionAndKeepsTheBrewValues() {
        val c = cases("dial-in-decision").first()
        val e = entry(c.getValue("entry"))
        val rec = recommend(e, emptyList(), null, null, grinders)
        val stored = recordRecommendation(listOf(e), rec, "dismissed", 600).single()
        assertEquals(listOf(RecEvent("dismissed", 600)), stored.recommendation!!.events)
        assertEquals(e.copy(recommendation = null), stored.copy(recommendation = null))
        assertEquals(stored, readJournalEntry(json.encodeToJsonElement(stored)))
        // A form save never touches the record; a second action appends.
        val edited = upsertJournal(listOf(stored), e.copy(note = "x"))
        assertEquals(stored.recommendation, edited.single().recommendation)
        val twice = recordRecommendation(listOf(stored), rec, "accepted", 700).single()
        assertEquals(listOf("dismissed", "accepted"), twice.recommendation!!.events.map { it.status })
        // A malformed record rejects the entry; absent or null is valid.
        val raw = json.encodeToJsonElement(stored).jsonObject
        val bad = JsonObject(raw + ("recommendation" to JsonObject(raw.getValue("recommendation").jsonObject + ("kind" to JsonPrimitive("maybe")))))
        assertNull(readJournalEntry(bad))
        val quoted = JsonObject(raw + ("recommendation" to JsonObject(raw.getValue("recommendation").jsonObject + ("delta" to JsonPrimitive("-1")))))
        assertNull(readJournalEntry(quoted))
        assertNotNull(readJournalEntry(JsonObject(raw + ("recommendation" to JsonNull))))
    }

    @Test fun brewWithAppliesTheStoredRecordTheCardShows() {
        val e = entry(cases("dial-in-decision").first().getValue("entry"))
        val computed = recommend(e, emptyList(), null, null, grinders)
        // The stored (accepted) record differs from a fresh recompute, e.g. after the bean's roast changed.
        val other = computed.copy(kind = if (computed.kind == "ratio") "grind" else "ratio", delta = 1.0)
        val stored = recordRecommendation(listOf(e), other, "accepted", 500).single()
        assertEquals(other.change, currentRecommendation(stored, computed, listOf(stored), grinders).change)
        // Once the source's inputs change, the stored record is superseded and the fresh one counts.
        val rerated = stored.copy(rating = (stored.rating ?: 3) % 5 + 1)
        assertEquals(computed, currentRecommendation(rerated, computed, listOf(rerated), grinders))
    }

    @Test fun revertIsOnlyActionableWhileItsTargetExists() {
        // The revert record of comparison.json l2-revert (its copy case in dial-in-copy.json).
        val i = comparisonInput("l2-revert")
        val history = i.getValue("history").jsonArray.map(::entry)
        val rec = recommend(entry(i.getValue("entry")), history, null, null, grinders)
        assertEquals("revert", rec.kind)
        val target = history.first { it.id == rec.revertTo }
        assertEquals(target, revertTarget(rec, history))
        assertNull(revertTarget(rec, history.filter { it.id != target.id }))
    }

    /** comparison.json input: its case overlaid on base (objects merge, arrays and null replace), as ComparisonTest reads it. */
    private fun comparisonInput(id: String): JsonObject {
        val v = json.parseToJsonElement(File("../../shared/test-vectors/comparison.json").readText()).jsonObject
        fun merge(a: JsonElement?, b: JsonElement): JsonElement = if (b is JsonObject) {
            val prior = a as? JsonObject ?: JsonObject(emptyMap())
            JsonObject((prior.keys + b.keys).associateWith { k -> b[k]?.let { merge(prior[k], it) } ?: prior.getValue(k) })
        } else b
        return merge(v.getValue("base"), v.getValue("cases").jsonArray.map { it.jsonObject }.first { it["id"]?.jsonPrimitive?.content == id }.getValue("input")).jsonObject
    }

    @Test fun tasteDetailIsValidatedAndEditable() {
        val e = entry(cases("dial-in-decision").first().getValue("entry"))
        assertTrue(validEntry(e.copy(tasteDetail = listOf("sweet", "acidity"))))
        assertFalse(validEntry(e.copy(tasteDetail = listOf("sour"))))
        assertFalse(validEntry(e.copy(tasteDetail = listOf("sweet", "sweet"))))
        assertEquals(listOf("clean"), upsertJournal(listOf(e), e.copy(tasteDetail = listOf("clean"))).single().tasteDetail)
        val raw = json.encodeToJsonElement(e).jsonObject
        assertNull(readJournalEntry(JsonObject(raw + ("tasteDetail" to JsonArray(listOf(JsonPrimitive("smoky")))))))
    }

    @Test fun applyPathsForSteepAndDilution() {
        val press = recipe(cases("dial-in-decision").first { it.name() == "french press sour: steep 30 s longer" })!!
        val longer = press.shiftSteep(30)!!
        assertEquals(press.timeSec + 30, longer.timeSec)
        assertEquals(listOf(0, 270, 570, 630), longer.steps.map { it.at })
        assertEquals(press.steps.map { it.to }, longer.steps.map { it.to })
        assertNull(press.shiftSteep(-240))
        val c = cases("dial-in-decision").first { it.name() == "bypass weak: 10 % less bypass" }
        val e = entry(c.getValue("entry"))
        val snap = e.brewSnapshot!!
        val (next, changed) = snap.repeat(recommend(e, emptyList(), null, null, grinders).change, grinders, "pl")
        assertTrue(changed)
        assertEquals(108.0, next.recipe.bypass!!, 0.0)
        assertEquals(snap.recipe.water, next.recipe.water, 0.0)
        assertEquals(snap.cup - 12, next.cup)
        assertTrue(next.valid())
    }
}
