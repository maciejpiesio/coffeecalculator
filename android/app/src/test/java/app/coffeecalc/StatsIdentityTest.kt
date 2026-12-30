package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** shared/test-vectors/stats-identity.json: D-32 statistics identity (final review F1/F11/F13). */
class StatsIdentityTest {
    private fun read(path: String) = File("../../shared/$path").readText()
    private val v = json.parseToJsonElement(read("test-vectors/stats-identity.json")).jsonObject
    private val base = json.parseToJsonElement(read("test-vectors/comparison.json")).jsonObject.getValue("base").jsonObject.getValue("source")
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
    private val tz = v.getValue("tz").jsonPrimitive.content

    /** Objects merge, arrays and scalars replace. */
    private fun merge(a: JsonElement, p: JsonElement): JsonElement =
        if (a is JsonObject && p is JsonObject) JsonObject((a.keys + p.keys).associateWith { k -> p[k]?.let { x -> a[k]?.let { merge(it, x) } ?: x } ?: a.getValue(k) })
        else p
    private fun txt(e: JsonElement) = e.jsonObject.let { Txt(it.getValue("pl").jsonPrimitive.content, it.getValue("en").jsonPrimitive.content) }
    private fun StatsRange(o: JsonObject) = StatsRange(o["from"]?.jsonPrimitive?.contentOrNull, o["to"]?.jsonPrimitive?.contentOrNull)

    @Test fun cases() {
        val grinders = catalog.grind.grinders
        for (raw in v.getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val name = c.getValue("name").jsonPrimitive.content
            val es = c.getValue("entries").jsonArray.map { requireNotNull(readJournalEntry(merge(base, it))) { "$name: $it" } }
            val range = StatsRange(c.getValue("range").jsonObject)
            val expect = c.getValue("expect").jsonObject
            val ins = insights(es, emptyList(), range, tz, grinders).filter { it.kind == "grindChange" }
            val gc = expect["grindChange"]
            if (gc == null || gc is JsonNull) assertEquals(name, emptyList<StatsInsight>(), ins)
            else {
                assertEquals(name, 1, ins.size)
                val o = gc.jsonObject; val i = ins[0]
                assertEquals(name, listOf(o.getValue("from").jsonPrimitive.content, o.getValue("to").jsonPrimitive.content, o.getValue("direction").jsonPrimitive.content,
                    o.getValue("n").jsonPrimitive.int, o.getValue("beanName").jsonPrimitive.content), listOf(i.from, i.to, i.direction, i.n, i.beanName))
            }
            val events = trends(es, range, tz, 0L, grinders).changes.events.map { it.entryId to it.params }
            assertEquals(name, expect.getValue("events").jsonArray.map { it.jsonObject.let { e -> e.getValue("entryId").jsonPrimitive.content to e.getValue("params").jsonArray.map { p -> p.jsonPrimitive.content } } }, events)
            expect["grinderKeys"]?.let { keys -> assertEquals(name, keys.jsonArray.map { it.jsonPrimitive.content }, es.map(::grinderKey)) }
        }
    }

    @Test fun labels() {
        val names = v.getValue("changeNames").jsonObject
        assertEquals(txt(names.getValue("recipe")), CHANGE_NAMES["recipe"])
        assertEquals(txt(names.getValue("grinder")), CHANGE_NAMES["grinder"])
        assertEquals(txt(names.getValue("grinderUnknown")), CHANGE_NAMES["grinderUnknown"])
        assertEquals(txt(v.getValue("legacyRevName")), LEGACY_REV_NAME)
        for (raw in v.getValue("textCases").jsonArray) {
            val c = raw.jsonObject
            val i = json.decodeFromJsonElement<StatsInsight>(c.getValue("insight"))
            for (lang in listOf("pl", "en")) assertEquals(c.getValue(lang).jsonPrimitive.content, insightText(i, lang) { catalog.method(it).name.of(lang) })
        }
    }
}
