package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Drag
import app.coffeecalc.domain.Frame
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Signal
import app.coffeecalc.domain.Step
import app.coffeecalc.domain.Txt
import app.coffeecalc.domain.Units
import app.coffeecalc.domain.angleFor
import app.coffeecalc.domain.fmtClock
import app.coffeecalc.domain.frame
import app.coffeecalc.domain.normalize
import app.coffeecalc.domain.pointerAngle
import app.coffeecalc.domain.search
import app.coffeecalc.domain.stepTarget
import app.coffeecalc.domain.stepTitle
import app.coffeecalc.domain.targetText
import app.coffeecalc.domain.turn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Same vectors as web/src/lib/session.test.ts (tools/timer.test.mjs cases, session machine, search, dial). */
class SessionTest {
    private val shared = File("../../shared")
    private fun read(path: String) = File(shared, path).readText()
    private fun vectors(path: String) = Json.parseToJsonElement(read(path)).jsonObject
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
    private val v = vectors("test-vectors/session.json")
    private val sd = vectors("test-vectors/search-dial.json")

    private fun steps(o: JsonObject) = o.getValue("steps").jsonArray.map { s ->
        val x = s.jsonObject
        val text = x["text"]?.jsonObject?.let { Txt(it.getValue("pl").jsonPrimitive.content, it.getValue("en").jsonPrimitive.content) } ?: Txt("", "")
        Step(x.getValue("at").jsonPrimitive.int, x["to"]?.jsonPrimitive?.doubleOrNull, text)
    }
    private fun recipe(o: JsonObject) = catalog.brew.recipes[0].copy(timeSec = o.getValue("timeSec").jsonPrimitive.int, steps = steps(o))
    private fun tos(l: List<Step>) = l.map { it.to }
    private fun JsonElement.toList() = jsonArray.map { it.jsonPrimitive.doubleOrNull }

    private fun check(f: Frame, e: JsonObject, label: String) {
        for ((k, ev) in e) {
            val msg = "$label $k"
            when (f) {
                is Frame.Done -> when (k) {
                    "done" -> assertEquals(msg, true, ev.jsonPrimitive.content.toBoolean())
                    "terminalCount" -> assertEquals(msg, ev.jsonPrimitive.int, f.terminal.size)
                    "terminalTo" -> assertEquals(msg, ev.toList(), tos(f.terminal))
                    "total" -> assertEquals(msg, ev.jsonPrimitive.long, f.total)
                    else -> error("$msg on done frame")
                }
                is Frame.Running -> when (k) {
                    "done" -> assertEquals(msg, false, ev.jsonPrimitive.content.toBoolean())
                    "index" -> assertEquals(msg, ev.jsonPrimitive.int, f.index)
                    "count" -> assertEquals(msg, ev.jsonPrimitive.int, f.count)
                    "elapsed" -> assertEquals(msg, ev.jsonPrimitive.long, f.elapsed)
                    "duration" -> assertEquals(msg, ev.jsonPrimitive.long, f.duration)
                    "progress" -> assertEquals(msg, ev.jsonPrimitive.double, f.progress, 1e-9)
                    "nextAt" -> assertEquals(msg, ev.jsonPrimitive.long, f.nextAt)
                    "currentTo" -> assertEquals(msg, ev.toList(), tos(f.current))
                    "nextTo" -> assertEquals(msg, ev.toList(), tos(f.next))
                    "currentCount" -> assertEquals(msg, ev.jsonPrimitive.int, f.current.size)
                    else -> error("$msg on running frame")
                }
            }
        }
    }

    @Test fun frames() {
        for (g in v.getValue("frames").jsonArray.map { it.jsonObject }) {
            val r = g.getValue("recipe").jsonObject
            for (c in g.getValue("cases").jsonArray.map { it.jsonObject }) {
                val ms = c.getValue("ms").jsonPrimitive.long
                check(frame(r.getValue("timeSec").jsonPrimitive.int, steps(r), ms), c.getValue("expect").jsonObject, "${g["id"]} @$ms")
            }
        }
    }

    @Test fun everyCatalogStepStartsASegmentOrIsTerminal() {
        for (r in catalog.brew.recipes) {
            for (s in r.steps) when (val f = frame(r, s.at * 1000L)) {
                is Frame.Done -> assertTrue(r.id, f.terminal.any { it === s })
                is Frame.Running -> { assertTrue(r.id, f.current.any { it === s }); assertTrue(f.duration > 0); assertEquals(0.0, f.progress, 0.0) }
            }
            assertTrue(r.id, frame(r, r.timeSec * 1000L) is Frame.Done)
        }
    }

    @Test fun sessions() {
        for (g in v.getValue("sessions").jsonArray.map { it.jsonObject }) {
            val r = recipe(g.getValue("recipe").jsonObject)
            var s: Session? = null
            for (ev in g.getValue("events").jsonArray.map { it.jsonArray }) {
                val op = ev[0].jsonPrimitive.content
                val now = ev[1].jsonPrimitive.long
                var signal: Signal? = null
                var confirm = false
                when (op) {
                    "start" -> s = Session.begin(r, now, "x")
                    "pause" -> s = s!!.pause(now)
                    "resume" -> s = s!!.resume(now)
                    "finish" -> s = s!!.finish(now)
                    "next" -> s!!.next(now).also { s = it.s; signal = it.signal; confirm = it.confirm }
                    else -> s!!.tick(now).also { s = it.first; signal = it.second }
                }
                val e = ev.getOrNull(2)?.jsonObject ?: continue
                val cur = s!!
                val f = frame(cur.recipe, cur.planMs(now))
                val label = "${g["id"]} $op@$now"
                for ((k, x) in e) when (k) {
                    "plan" -> assertEquals("$label plan", x.jsonPrimitive.long, cur.planMs(now))
                    "active" -> assertEquals("$label active", x.jsonPrimitive.long, cur.activeMs(now))
                    "status" -> assertEquals("$label status", x.jsonPrimitive.content.uppercase(), cur.status.name)
                    "signal" -> assertEquals("$label signal", if (x is JsonNull) null else x.jsonPrimitive.content.uppercase(), signal?.name)
                    "confirm" -> assertEquals("$label confirm", x.jsonPrimitive.content.toBoolean(), confirm)
                    else -> check(f, JsonObject(mapOf(k to x)), label)
                }
            }
        }
    }

    @Test fun titlesAndTargets() {
        for (g in v.getValue("titles").jsonArray.map { it.jsonObject }) {
            val st = steps(g)
            for (row in g.getValue("expect").jsonArray.map { it.jsonObject }) {
                val i = row.getValue("index").jsonPrimitive.int
                val f = frame(st.last().at, st, st[i - 1].at * 1000L) as Frame.Running
                val t = row.getValue("title").jsonObject
                assertEquals(Txt(t.getValue("pl").jsonPrimitive.content, t.getValue("en").jsonPrimitive.content), stepTitle(st, f.current, f.index))
                val target = stepTarget(st, f.current)
                val te = row["target"]
                if (te is JsonNull) assertEquals(null, target)
                else {
                    assertEquals(te!!.jsonObject.getValue("pl").jsonPrimitive.content, targetText(target!!, "pl", Units.METRIC))
                    assertEquals(te.jsonObject.getValue("en").jsonPrimitive.content, targetText(target, "en", Units.METRIC))
                }
                assertEquals(row["delta"]?.jsonPrimitive?.doubleOrNull, target?.delta)
            }
        }
    }

    @Test fun snapshotIsIndependentAndClockFormat() {
        val s = Session.begin(catalog.brew.recipes[0], 0, "x")
        val edited = catalog.brew.recipes[0].copy(steps = catalog.brew.recipes[0].steps.map { it.copy(to = 999.0) })
        assertNotEquals(edited.steps, s.recipe.steps)
        assertEquals("0:30", fmtClock(30_000))
        assertEquals("16:00:00", fmtClock(57_600_000))
        assertEquals("25:00:00", fmtClock(90_000_000))
    }

    @Test fun searchVectors() {
        for (p in sd.getValue("normalize").jsonArray) assertEquals(p.jsonArray[1].jsonPrimitive.content, normalize(p.jsonArray[0].jsonPrimitive.content))
        for (c in sd.getValue("search").jsonArray.map { it.jsonObject }) {
            val ids = search(c.getValue("query").jsonPrimitive.content, catalog.brew.recipes, catalog.brew.methods).map { it.id }
            c["first"]?.let { assertEquals(it.jsonPrimitive.content, ids.first()) }
            c["includes"]?.jsonArray?.forEach { assertTrue("${c["query"]} $it", it.jsonPrimitive.content in ids) }
            c["excludes"]?.jsonArray?.forEach { assertTrue("${c["query"]} $it", it.jsonPrimitive.content !in ids) }
            c["count"]?.let { assertEquals(it.jsonPrimitive.int, ids.size) }
        }
    }

    @Test fun dialVectors() {
        val d = sd.getValue("dial").jsonObject
        fun JsonObject.n(k: String) = getValue(k).jsonPrimitive.double
        for (c in d.getValue("angle").jsonArray.map { it.jsonObject }) assertEquals(c.n("angle"), angleFor(c.n("value"), c.n("min"), c.n("max")), 1e-6)
        for (c in d.getValue("pointer").jsonArray.map { it.jsonObject }) assertEquals(c.n("angle"), pointerAngle(c.n("dx"), c.n("dy")), 1e-6)
        for (c in d.getValue("delta").jsonArray.map { it.jsonObject }) assertEquals(c.n("delta"), turn(c.n("from"), c.n("to")), 1e-6)
        for (c in d.getValue("drag").jsonArray.map { it.jsonObject }) {
            val angles = c.getValue("angles").jsonArray.map { it.jsonPrimitive.double }
            val drag = Drag(c.n("base"), c.n("min"), c.n("max"), c.n("step"), angles[0])
            var value = c.n("base")
            for (a in angles.drop(1)) value = drag.move(a)
            assertEquals(c["id"].toString(), c.n("expect"), value, 1e-9)
        }
    }
}
