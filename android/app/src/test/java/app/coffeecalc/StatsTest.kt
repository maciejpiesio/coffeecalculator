package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StatsTest {
    private fun vectors(name: String) = json.parseToJsonElement(File("../../shared/test-vectors/$name.json").readText()).jsonObject
    private val fixture = vectors("stats-fixture")
    private val tz = fixture.getValue("tz").jsonPrimitive.content
    private val now = fixture.getValue("now").jsonPrimitive.long
    private val entries = fixture.getValue("entries").jsonArray.map { requireNotNull(readJournalEntry(it)) { it.toString() } }
    private val beans = fixture.getValue("beans").jsonArray.map { requireNotNull(readBean(it)) { it.toString() } }
    private val grinders = fixture.getValue("grinders").jsonArray.map { json.decodeFromJsonElement<Grinder>(it) }

    @Test fun civilCalendarBoundariesAndOffsets() {
        val v = vectors("time-calendar")
        for (raw in v.getValue("instants").jsonArray) {
            val c = raw.jsonObject
            val at = c.getValue("at").jsonPrimitive.long
            val tz = c.getValue("tz").jsonPrimitive.content
            assertEquals(c.getValue("date").jsonPrimitive.content, localDate(at, tz).toString())
            assertEquals(c.getValue("iso").jsonPrimitive.content, java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.of(tz)).format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxxx")))
        }
        for (raw in v.getValue("days").jsonArray) {
            val c = raw.jsonObject
            val date = c.getValue("date").jsonPrimitive.content
            val tz = c.getValue("tz").jsonPrimitive.content
            assertEquals(c.getValue("inside").jsonArray.map { it.jsonPrimitive.boolean },
                c.getValue("at").jsonArray.map { inRange(localDate(it.jsonPrimitive.long, tz), StatsRange(date, date)) })
        }
        for (raw in v.getValue("periods").jsonArray) {
            val c = raw.jsonObject
            assertEquals(StatsRange(c.getValue("from").jsonPrimitive.content, c.getValue("to").jsonPrimitive.content),
                period(c.getValue("kind").jsonPrimitive.content, c.getValue("now").jsonPrimitive.long, c.getValue("tz").jsonPrimitive.content).range)
        }
    }

    @Test fun indexedCostsKeepBagOrderUndosAndMissingPrices() {
        val bean = Bean("bags", "Bags", price = 10.0, currency = "PLN", stock = BeanStock(0, 100.0, listOf(
            BagEvent("z", 20, 200.0), BagEvent("a", 20, 100.0, price = 30.0, currency = "EUR"),
            BagEvent("cancelled", 30, 100.0, price = 99.0), UndoEvent("undo", 40, "cancelled"))))
        val es = listOf(10L, 20L, 30L).mapIndexed { i, at -> entries.first().copy(id = "cost-$i", brewedAt = at, beanId = bean.id, dose = 10.0) }
        assertEquals(listOf(Cost(1.0, "PLN"), null, null), es.map { entryCost(it, listOf(bean)) })
        val rows = historyCsv(es, listOf(bean), grinders, tz).split("\r\n").drop(1).dropLast(1).map { it.split(',').takeLast(2) }
        assertEquals(listOf(listOf("1", "PLN"), listOf("", ""), listOf("", "")), rows)
        assertEquals("new", beanName("missing", emptyList(), listOf(es[0].copy(beanId = "missing", bean = "old"), es[1].copy(beanId = "missing", bean = "new"))))
        assertEquals("Bags", beanName(bean.id, listOf(bean), es))
    }

    /** null and absent mean the same; numbers within 1e-9 (the spec's tolerance). */
    private fun same(path: String, expected: JsonElement?, actual: JsonElement?) {
        val e = expected ?: JsonNull
        val a = actual ?: JsonNull
        when {
            e is JsonNull || a is JsonNull -> assertTrue("$path: expected $e, got $a", e is JsonNull && a is JsonNull)
            e is JsonObject -> {
                assertTrue("$path: expected object, got $a", a is JsonObject)
                for (k in e.keys + (a as JsonObject).keys) same("$path.$k", e[k], a[k])
            }
            e is JsonArray -> {
                assertTrue("$path: expected array, got $a", a is JsonArray)
                assertEquals("$path size: $a", e.size, (a as JsonArray).size)
                e.indices.forEach { same("$path[$it]", e[it], a[it]) }
            }
            e is JsonPrimitive && !e.isString && e.booleanOrNull == null -> {
                val x = (a as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                assertNotNull("$path: expected $e, got $a", x)
                assertEquals(path, e.double, x!!, 1e-9)
            }
            else -> assertEquals(path, e, a)
        }
    }

    private fun range(c: JsonObject) = c["range"]?.let { json.decodeFromJsonElement<StatsRange>(it) }
        ?: period(c.getValue("kind").jsonPrimitive.content, now, tz, c["custom"]?.let { json.decodeFromJsonElement<StatsRange>(it) }).range!!

    @Test fun periods() {
        val v = vectors("stats-period")
        val ids = v.getValue("entries").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content to it.jsonObject.getValue("brewedAt").jsonPrimitive.long }
        for (raw in v.getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val name = c.getValue("name").jsonPrimitive.content
            val ctz = c.getValue("tz").jsonPrimitive.content
            val cnow = c.getValue("now").jsonPrimitive.long
            val p = period(c.getValue("kind").jsonPrimitive.content, cnow, ctz, c["custom"]?.let { json.decodeFromJsonElement<StatsRange>(it) })
            val exp = c.getValue("expected").jsonObject
            exp["error"]?.let { assertEquals(name, it.jsonPrimitive.content, p.error); assertNull(name, p.range); continue }
            val r = p.range!!
            assertEquals(name, exp["from"]?.jsonPrimitive?.contentOrNull, r.from)
            assertEquals(name, exp["to"]?.jsonPrimitive?.contentOrNull, r.to)
            val inside = ids.filter { inRange(localDate(it.second, ctz), r) }.sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first })
            assertEquals(name, exp.getValue("entries").jsonArray.map { it.jsonPrimitive.content }, inside.map { it.first })
            assertEquals(name, exp["granularity"]?.jsonPrimitive?.contentOrNull, granularity(r, inside.map { localDate(it.second, ctz) }, cnow, ctz))
        }
    }

    @Test fun overviewVectors() {
        for (raw in vectors("stats-overview").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            same(c.getValue("name").jsonPrimitive.content, c["expected"], json.encodeToJsonElement(overview(entries, beans, range(c), tz)))
        }
    }

    /** n entries: fixture copies shifted back one hour per copy, ids unique (RI-01). */
    private fun journal(n: Int) = List(n) { i -> val e = entries[i % entries.size]; val k = i / entries.size; e.copy(id = "${e.id}-$k", brewedAt = e.brewedAt - k * 3_600_000L) }

    @Test fun previousIndexMatchesPreviousEntry() {
        val es = journal(300) + entries[0].copy(id = "journal-0-tie") + entries[0].copy(id = "journal-a-tie", beanId = null)
        val previousOf = previousIndex(es)
        for (e in es) assertEquals(e.id, previousEntry(es, e)?.id, previousOf(e)?.id)
    }

    @Test fun trendsScales() {
        for (n in listOf(100, 1000, 10000)) {
            val es = journal(n)
            val t0 = System.nanoTime()
            trends(es, StatsRange(null, null), tz, now, grinders, beans)
            val ms = (System.nanoTime() - t0) / 1e6
            println("trends $n: ${"%.1f".format(ms)} ms")
            assertTrue("trends $n took $ms ms", ms < 2000)
        }
    }

    @Test fun trendVectors() {
        for (raw in vectors("stats-trends").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            val name = c.getValue("name").jsonPrimitive.content
            val t = trends(entries, range(c), tz, now, grinders, beans)
            val exp = c.getValue("expected").jsonObject
            assertEquals(name, exp.getValue("granularity").jsonPrimitive.content, t.granularity)
            val charts = listOf(t.rating, t.grind, t.time, t.temp).map { json.encodeToJsonElement(it) } +
                listOf(json.encodeToJsonElement(t.changes), json.encodeToJsonElement(t.beans), json.encodeToJsonElement(t.methods),
                    json.encodeToJsonElement(t.taste), json.encodeToJsonElement(t.water))
            same(name, exp["charts"], JsonArray(charts))
        }
    }

    @Test fun insightVectorsAndWording() {
        val v = vectors("stats-insights")
        val methodNames = v.getValue("methodNames").jsonObject
        val banned = v.getValue("bannedWords").jsonObject
        for ((k, txt) in v.getValue("paramNames").jsonObject) assertEquals(k, json.decodeFromJsonElement<Txt>(txt), PARAM_NAMES[k])
        var texts = 0
        for (raw in v.getValue("cases").jsonArray) {
            val c = raw.jsonObject
            val name = c.getValue("name").jsonPrimitive.content
            val list = insights(entries, beans, range(c), tz, grinders)
            same(name, c["expected"], json.encodeToJsonElement(list))
            val expectedText = c.getValue("text").jsonArray.map { it.jsonObject }
            assertEquals(name, expectedText.size, list.size)
            for ((i, ins) in list.withIndex()) for (lang in listOf("pl", "en")) {
                val text = insightText(ins, lang) { m -> methodNames.getValue(m).jsonObject.getValue(lang).jsonPrimitive.content }
                assertEquals("$name/$lang", expectedText[i].getValue(lang).jsonPrimitive.content, text)
                for (w in banned.getValue(lang).jsonArray.map { it.jsonPrimitive.content }) assertFalse("$name: '$w' in $text", text.lowercase().contains(w))
                texts++
            }
        }
        assertTrue(texts > 0)
        for (raw in v.getValue("textCases").jsonArray) {
            val c = raw.jsonObject
            val ins = json.decodeFromJsonElement<StatsInsight>(c.getValue("insight"))
            for (lang in listOf("pl", "en")) assertEquals("${c.getValue("name").jsonPrimitive.content}/$lang",
                c.getValue("text").jsonObject.getValue(lang).jsonPrimitive.content, insightText(ins, lang) { it })
        }
        // Every kind and direction, small or not, is checked against the banned words, not only the vector cases.
        val base = StatsInsight("grindChange", 4, true, recipeName = Txt("A", "A"), beanName = "B", from = "1", to = "2", direction = "lower",
            before = InsightRun(4.0, 2, emptyList()), after = InsightRun(3.0, 2, emptyList()),
            better = WaterSide("W", 70.0, 20.5, 4.0, 3), other = WaterSide("X", 40.0, 20.0, 3.0, 3), hardness = "harder",
            confounders = PARAMS, method = "v60", grinderName = "G", brews = 6, total = 9)
        for (kind in INSIGHT_KINDS) for (h in listOf("harder", null)) for (lang in listOf("pl", "en")) {
            val text = insightText(base.copy(kind = kind, hardness = h), lang) { it }
            for (w in banned.getValue(lang).jsonArray.map { it.jsonPrimitive.content }) assertFalse("'$w' in $text", text.lowercase().contains(w))
        }
        assertEquals("parzenie", brewsWord(1, "pl")); assertEquals("parzenia", brewsWord(22, "pl")); assertEquals("parzeń", brewsWord(12, "pl"))
    }

    @Test fun compareVectors() {
        val v = vectors("stats-compare")
        val byId = entries.associateBy { it.id }
        for (raw in v.getValue("pairs").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            same(c.getValue("name").jsonPrimitive.content, c["expected"], json.encodeToJsonElement(
                comparePair(byId.getValue(c.getValue("a").jsonPrimitive.content), byId.getValue(c.getValue("b").jsonPrimitive.content), grinders)))
        }
        for (raw in v.getValue("lastVsBest").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            same(c.getValue("name").jsonPrimitive.content, c["expected"],
                json.encodeToJsonElement(lastVsBest(entries, c.getValue("entryId").jsonPrimitive.contentOrNull, grinders)))
        }
        for (raw in v.getValue("groups").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            val arg = c.getValue("arg").let { if (it is JsonArray) it.map { x -> x.jsonPrimitive.content } else listOf(it.jsonPrimitive.content) }
            same(c.getValue("name").jsonPrimitive.content, c["expected"],
                json.encodeToJsonElement(groupCompare(entries, c.getValue("mode").jsonPrimitive.content, arg, grinders)))
        }
        assertNull(lastVsBest(emptyList(), null, grinders))
    }

    @Test fun exportVectors() {
        val v = vectors("stats-export")
        for (raw in v.getValue("num").jsonArray) {
            val c = raw.jsonObject
            assertEquals(c.toString(), c.getValue("expected").jsonPrimitive.content, csvNum(c.getValue("x").jsonPrimitive.double, c.getValue("d").jsonPrimitive.int))
        }
        for (raw in v.getValue("text").jsonArray) {
            val c = raw.jsonObject
            assertEquals(c.getValue("expected").jsonPrimitive.content, csvText(c.getValue("s").jsonPrimitive.content))
        }
        val byId = entries.associateBy { it.id }
        for ((key, raw) in v.getValue("files").jsonObject) {
            val f = raw.jsonObject
            val chosen = f.getValue("entries").let { if (it is JsonArray) it.map { id -> byId.getValue(id.jsonPrimitive.content) } else entries }
            val name = f.getValue("name").jsonPrimitive.content
            val (kind, text) = when (key) {
                "history" -> "history" to historyCsv(chosen, beans, grinders, tz)
                "beans" -> "beans" to beansCsv(beans, chosen)
                "grinder" -> "grinder-observations" to grinderCsv(chosen, beans, grinders, emptyList(), tz)
                else -> "journal" to journalCsv(chosen, tz)
            }
            assertEquals(key, name, csvName(kind, now, tz))
            assertArrayEquals(key, f.getValue("expected").jsonPrimitive.content.toByteArray(Charsets.UTF_8), text.toByteArray(Charsets.UTF_8))
        }
    }

    @Test fun yearVectors() {
        for (raw in vectors("stats-year").getValue("cases").jsonArray) {
            val c = raw.jsonObject
            same(c.getValue("name").jsonPrimitive.content, c["expected"],
                json.encodeToJsonElement(yearSummary(entries, beans, c.getValue("year").jsonPrimitive.int, tz, c.getValue("now").jsonPrimitive.long)))
        }
    }
}
