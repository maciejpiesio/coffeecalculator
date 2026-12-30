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
import app.coffeecalc.domain.journalSnapshot
import app.coffeecalc.domain.frame
import app.coffeecalc.domain.normalize
import app.coffeecalc.domain.ratio
import app.coffeecalc.domain.pointerAngle
import app.coffeecalc.domain.search
import app.coffeecalc.domain.stepTarget
import app.coffeecalc.domain.stepTitle
import app.coffeecalc.domain.targetText
import app.coffeecalc.domain.turn
import app.coffeecalc.domain.moveGear
import app.coffeecalc.domain.orderGear
import app.coffeecalc.domain.StepCopy
import app.coffeecalc.domain.nextNote
import app.coffeecalc.domain.stepCopy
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

    /** 1.7.1 fix 3: a session restored after process death signals nothing for what passed meanwhile. */
    @Test fun restoredSessionSettlesSilently() {
        val base = catalog.brew.recipes.first { it.id == "v60-hoffmann-ultimate" }
        val r = base.copy(timeSec = 120, water = 300.0, steps = listOf(0, 10, 20, 30, 60).mapIndexed { i, at -> base.steps[0].copy(at = at, to = 60.0 * (i + 1)) })
        val s = Session.begin(r, 0, "a")
        // Before the fix, the first tick after restore gave the old boundary as a signal.
        assertEquals("the old path signals history", Signal.STEP, s.tick(35_000).second)
        assertEquals(Signal.END, s.tick(1_000_000).second)
        assertEquals("the planned end starts overtime", app.coffeecalc.domain.Status.RUNNING, s.settle(1_000_000).status)
        val done = s.settle(2_000_000) // past the 30 min overtime
        assertEquals(app.coffeecalc.domain.Status.DONE, done.status)
        assertEquals(null, done.tick(2_000_500).second)
        val mid = s.settle(35_000)
        assertEquals(null, mid.tick(35_250).second)
        assertEquals("the next real boundary still signals", Signal.STEP, mid.tick(60_000).second)
        assertEquals(Signal.END, mid.tick(60_000).first.tick(120_000).second)
        val before = s.settle(59_900)
        assertEquals("restored just before a boundary: not muted", Signal.STEP, before.tick(60_000).second)
    }

    @Test fun longClockAndRecoveryVectors() {
        for (c in v.getValue("clocks").jsonArray.map { it.jsonObject })
            assertEquals(c.getValue("text").jsonPrimitive.content, fmtClock(c.getValue("ms").jsonPrimitive.long))
        for (c in v.getValue("recovery").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").jsonPrimitive.content
            val now = c.getValue("now").jsonPrimitive.long
            val original = Session.begin(catalog.brew.recipes.first(), 0, name).copy(active = c.getValue("active").jsonPrimitive.long)
            val stored = app.coffeecalc.domain.StoredSession(original, c.getValue("savedBoot").jsonPrimitive.int)
            val (restored, recovered) = app.coffeecalc.domain.restoreSession(stored, c.getValue("boot").jsonPrimitive.int, now)
            assertEquals(name, c.getValue("expectedStatus").jsonPrimitive.content.uppercase(), restored.status.name)
            assertEquals(name, c.getValue("recovered").jsonPrimitive.content.toBoolean(), recovered)
            assertEquals(name, c.getValue("expectedActive").jsonPrimitive.long, restored.activeMs(now))
            assertEquals(name, c.getValue("actualSec").jsonPrimitive.int, restored.finish(now).journalSnapshot(200.0, 0).actualSec)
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
                when (op) {
                    "start" -> s = Session.begin(r, now, "x")
                    "pause" -> s = s!!.pause(now)
                    "resume" -> s = s!!.resume(now)
                    "finish" -> s = s!!.finish(now)
                    "next" -> s!!.next(now).also { s = it.s; signal = it.signal }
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
                    "over" -> assertEquals("$label over", x.jsonPrimitive.long, cur.overMs(now))
                    "signaled" -> assertEquals("$label signaled", x.jsonPrimitive.int, cur.signaled)
                    "actualSec" -> assertEquals("$label actualSec", x.jsonPrimitive.int, cur.journalSnapshot(cur.recipe.water, 0).actualSec)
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

    @Test fun acceptanceB01toB10() {
        val qa = vectors("test-vectors/qa.json")
        for (c in qa.getValue("cases").jsonArray.map { it.jsonObject }) {
            val original = catalog.brew.recipes.first { it.id == c.getValue("recipe").jsonPrimitive.content }
            val k = c["kasuya"]?.jsonArray?.map { it.jsonPrimitive.int }
            val base = if (k != null) app.coffeecalc.domain.kasuya(original, k[0], k[1], k[2]) else original
            val mode = app.coffeecalc.domain.Mode.valueOf(c.getValue("mode").jsonPrimitive.content.uppercase())
            val res = app.coffeecalc.domain.brewCup(base, mode, c.getValue("value").jsonPrimitive.double, base.ratio, catalog.method(base.method).absorption)
            val s = app.coffeecalc.domain.scaleTo(base, res)
            val id = c.getValue("id").jsonPrimitive.content
            for ((key, e) in c.getValue("expect").jsonObject) {
                val msg = "$id $key"
                when (key) {
                    "water" -> assertEquals(msg, e.jsonPrimitive.double, res.water, 1e-9)
                    "dose" -> assertEquals(msg, e.jsonPrimitive.double, res.dose, 1e-9)
                    "beverage" -> assertEquals(msg, e.jsonPrimitive.double, res.beverage, 1e-9)
                    "tempC" -> assertEquals(msg, e.jsonPrimitive.double, s.tempC, 1e-9)
                    "timeSec" -> assertEquals(msg, e.jsonPrimitive.int, s.timeSec)
                    "ice" -> assertEquals(msg, e.jsonPrimitive.double, s.ice!!, 1e-9)
                    "bypass" -> assertEquals(msg, e.jsonPrimitive.double, s.bypass!!, 1e-9)
                    "targetYield" -> assertEquals(msg, e.jsonPrimitive.double, s.targetYield!!, 1e-9)
                    "capacityWarning" -> assertEquals(msg, e.jsonPrimitive.content.toBoolean(), app.coffeecalc.domain.exceedsCapacity(base, res.water))
                    "targets" -> assertEquals(msg, e.toList(), s.steps.mapNotNull { it.to })
                    "ats" -> assertEquals(msg, e.jsonArray.map { it.jsonPrimitive.int }, s.steps.map { it.at })
                    else -> error(msg)
                }
            }
        }
        for (p in qa.getValue("parse").jsonArray) assertEquals(p.toString(), p.jsonArray[1].jsonPrimitive.doubleOrNull, app.coffeecalc.domain.parseDecimal(p.jsonArray[0].jsonPrimitive.content))
        for (v in qa.getValue("invalid").jsonArray) assertTrue(!app.coffeecalc.domain.validBrew(v.jsonPrimitive.content.toDouble(), 16.0, 2.0))
        var g = 20.0
        repeat(10) { g = app.coffeecalc.domain.toGrams(app.coffeecalc.domain.fromGrams(g, Units.IMPERIAL), Units.IMPERIAL) }
        assertEquals(20.0, g, 1e-9)
    }

    @Test fun kasuyaLastRoundTrip() {
        for (strength in listOf(1, 4)) {
            val last = app.coffeecalc.domain.Last("v60-kasuya-46", "dose", 20.0, null, app.coffeecalc.domain.Kasuya(60, strength, 93))
            val json = app.coffeecalc.domain.json
            val back = json.decodeFromString<app.coffeecalc.domain.Last>(json.encodeToString(last))
            assertTrue(back.valid())
            assertEquals(last, back)
        }
    }

    @Test fun restoreAfterRebootPausesAndAsks() {
        val s = Session.begin(catalog.brew.recipes[0], 1_000, "x")
        val same = app.coffeecalc.domain.restoreSession(app.coffeecalc.domain.StoredSession(s, 5), 5, 60_000)
        assertEquals(app.coffeecalc.domain.Status.RUNNING, same.first.status); assertEquals(false, same.second)
        val rebooted = app.coffeecalc.domain.restoreSession(app.coffeecalc.domain.StoredSession(s, 5), 6, 500)
        assertEquals(app.coffeecalc.domain.Status.PAUSED, rebooted.first.status); assertEquals(true, rebooted.second)
        val json = app.coffeecalc.domain.json
        val back = json.decodeFromString<app.coffeecalc.domain.StoredSession>(json.encodeToString(app.coffeecalc.domain.StoredSession(s, 5)))
        assertEquals(s, back.session)
        assertTrue(!app.coffeecalc.domain.Last("x", "dose", 0.0).valid())
        assertTrue(app.coffeecalc.domain.Last("x", "water", 300.0, null, app.coffeecalc.domain.Kasuya(50, 2, 93)).valid())
    }

    /** Brew-screen copy, shared with web/src/lib/session.test.ts (PL/EN formatter). */
    @Test fun capacityVectors() {
        val cap = vectors("test-vectors/capacity.json")
        fun num(o: JsonObject, k: String) = o[k]?.jsonPrimitive?.doubleOrNull
        for (c in cap.getValue("cases").jsonArray.map { it.jsonObject }) {
            val f = c.getValue("recipeFields").jsonObject
            val r = catalog.brew.recipes[0].copy(method = f.getValue("method").jsonPrimitive.content,
                maxWater = num(f, "maxWater"), bypass = num(f, "bypass"), ice = num(f, "ice"))
            val id = c.getValue("id").jsonPrimitive.content
            assertEquals(id, num(c, "limit"), app.coffeecalc.domain.capacityLimit(r))
            assertEquals(id, c.getValue("warning").jsonPrimitive.content.toBoolean(), app.coffeecalc.domain.exceedsCapacity(r, c.getValue("water").jsonPrimitive.double))
        }
        for (c in cap.getValue("catalog").jsonArray.map { it.jsonObject }) {
            val r = catalog.brew.recipes.first { it.id == c.getValue("recipe").jsonPrimitive.content }
            assertEquals(c.getValue("id").jsonPrimitive.content, c.getValue("warning").jsonPrimitive.content.toBoolean(), app.coffeecalc.domain.exceedsCapacity(r, c.getValue("water").jsonPrimitive.double))
        }
        val z = catalog.brew.recipes.first { it.id == "oxo-zuppa-lunga" }
        val s = app.coffeecalc.domain.scaleTo(z, app.coffeecalc.domain.brewCup(z, app.coffeecalc.domain.Mode.DOSE, 44.0, z.ratio, 1.5))
        assertEquals(160.0, app.coffeecalc.domain.capacityLimit(s))
    }

    @Test fun brewScreenCopy() {
        val c = vectors("test-vectors/session-copy.json")
        fun txt(o: JsonObject) = Txt(o.getValue("pl").jsonPrimitive.content, o.getValue("en").jsonPrimitive.content)
        for (row in c.getValue("copy").jsonArray.map { it.jsonObject }) {
            val st = row.getValue("step").jsonObject
            val step = Step(0, null, txt(st), durationSec = st["durationSec"]?.jsonPrimitive?.int)
            for (l in listOf("pl", "en")) {
                val e = row.getValue("expect").jsonObject.getValue(l).jsonObject
                val text = e.getValue("text").let { if (it is JsonNull) null else it.jsonPrimitive.content }
                assertEquals("${row["id"]} $l", StepCopy(text, e.getValue("duration").jsonPrimitive.content.toBoolean()),
                    stepCopy(step, l, row.getValue("title").jsonPrimitive.content, row.getValue("hasTarget").jsonPrimitive.content.toBoolean()))
            }
        }
        for (row in c.getValue("next").jsonArray.map { it.jsonObject }) {
            val st = row.getValue("steps").jsonArray.map { Step(0, null, txt(it.jsonObject)) }
            for (l in listOf("pl", "en")) assertEquals("${row["id"]} $l", row.getValue("expect").jsonObject.getValue(l).jsonPrimitive.content,
                nextNote(st, l, row.getValue("hasTarget").jsonPrimitive.content.toBoolean()))
        }
        for (row in c.getValue("screens").jsonArray.map { it.jsonObject }) {
            val r = catalog.brew.recipes.first { it.id == row.getValue("id").jsonPrimitive.content }
            val f = frame(r, row.getValue("ms").jsonPrimitive.long) as Frame.Running
            val title = stepTitle(r.steps, f.current, f.index).pl
            val t = stepTarget(r.steps, f.current)
            val nt = stepTarget(r.steps, f.next)
            val e = row.getValue("pl").jsonObject.mapValues { it.value.jsonPrimitive.content }
            assertEquals(e, mapOf(
                "step" to "${f.index} / ${f.count}", "title" to title, "clock" to fmtClock(f.elapsed), "of" to fmtClock(f.duration),
                "target" to targetText(t!!, "pl", Units.METRIC), "text" to stepCopy(f.current[0], "pl", title, true).text,
                "next" to (nt?.let { targetText(it, "pl", Units.METRIC) } ?: f.next.joinToString(" ") { it.text.pl }),
                "nextNote" to (if (nt != null) nextNote(f.next, "pl", true) else ""),
            ))
        }
    }

    /** Adaptive brew screen copy (changes, increment, clock, extra), shared with web/src/lib/session.test.ts. */
    @Test fun brewScreenAdaptive() {
        val c = vectors("test-vectors/session-copy.json")
        fun strs(e: JsonElement) = e.jsonArray.map { it.jsonPrimitive.content }
        fun opt(e: JsonElement?) = e?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
        for (row in c.getValue("changes").jsonArray.map { it.jsonObject }) {
            val r = catalog.brew.recipes.first { it.id == row.getValue("recipe").jsonPrimitive.content }
            val f = frame(r, row.getValue("ms").jsonPrimitive.long) as Frame.Running
            for (l in listOf("pl", "en")) {
                val e = row.getValue("expect").jsonObject.getValue(l).jsonObject
                assertEquals("${row["id"]} $l", strs(e.getValue("current")), app.coffeecalc.domain.stepChanges(r.steps, r.tempC, f.current).map { app.coffeecalc.domain.changeText(it, l, Units.METRIC) })
                assertEquals("${row["id"]} $l next", strs(e.getValue("next")), app.coffeecalc.domain.stepChanges(r.steps, r.tempC, f.next).map { app.coffeecalc.domain.changeText(it, l, Units.METRIC) })
            }
        }
        for (row in c.getValue("changeImperial").jsonArray.map { it.jsonObject }) {
            val ch = row.getValue("change").jsonObject
            val change = if (ch.getValue("kind").jsonPrimitive.content == "temp") app.coffeecalc.domain.Change.Temp(ch.getValue("tempC").jsonPrimitive.double)
                else app.coffeecalc.domain.Change.Valve(ch.getValue("open").jsonPrimitive.content.toBoolean())
            for (l in listOf("pl", "en")) assertEquals("${row["id"]} $l", row.getValue("expect").jsonObject.getValue(l).jsonPrimitive.content, app.coffeecalc.domain.changeText(change, l, Units.IMPERIAL))
        }
        for (row in c.getValue("increment").jsonArray.map { it.jsonObject }) {
            val delta = row["delta"]?.let { if (it is JsonNull) null else it.jsonPrimitive.double }
            for (l in listOf("pl", "en")) assertEquals("${row["id"]} $l", opt(row.getValue("expect").jsonObject[l]), app.coffeecalc.domain.incrementText(delta, l, Units.METRIC))
        }
        for (row in c.getValue("clock").jsonArray.map { it.jsonObject }) {
            val e = row.getValue("expect").jsonObject
            assertEquals("${row["id"]}", app.coffeecalc.domain.SegmentClock(e.getValue("ms").jsonPrimitive.long, e.getValue("left").jsonPrimitive.content.toBoolean()),
                app.coffeecalc.domain.segmentClock(row.getValue("elapsed").jsonPrimitive.long, row.getValue("duration").jsonPrimitive.long, row.getValue("pour").jsonPrimitive.content.toBoolean()))
        }
        for (row in c.getValue("extra").jsonArray.map { it.jsonObject }) {
            val r = row.getValue("recipe").jsonObject
            for (l in listOf("pl", "en")) assertEquals("${row["id"]} $l", opt(row.getValue("expect").jsonObject[l]),
                app.coffeecalc.domain.extraText(r["ice"]?.jsonPrimitive?.double, r["bypass"]?.jsonPrimitive?.double, l, Units.METRIC))
        }
    }

    /** My gear order, shared with web/src/lib/session.test.ts. */
    @Test fun gearOrder() {
        val g = vectors("test-vectors/gear-order.json")
        fun ids(e: JsonElement) = e.jsonArray.map { it.jsonPrimitive.content }
        val methods = catalog.brew.methods
        for (c in g.getValue("order").jsonArray.map { it.jsonObject }) {
            val order = c.getValue("order").let { if (it is JsonNull) null else ids(it) }
            val hidden = ids(c.getValue("hidden"))
            val out = orderGear(methods, order).filter { it.id !in hidden }.map { it.id }
            val start = ids(c.getValue("expectStart"))
            assertEquals(c["id"].toString(), start, out.take(start.size))
            assertEquals(methods.size - hidden.size, out.size)
            assertEquals(out.size, out.toSet().size)
        }
        for (c in g.getValue("move").jsonArray.map { it.jsonObject })
            assertEquals(c["id"].toString(), ids(c.getValue("expect")), moveGear(ids(c.getValue("ids")), c.getValue("move").jsonPrimitive.content, c.getValue("by").jsonPrimitive.int))
    }

    @Test fun stepMarkerGlidesBetweenRows() {
        assertEquals(null, app.coffeecalc.ui.stepMarker(0 to 40, null, 0.5f)) // the new row is off screen: no rule
        assertEquals(100f to 60f, app.coffeecalc.ui.stepMarker(null, 100 to 60, 0f)) // the old row is off screen: jump
        assertEquals(0f to 40f, app.coffeecalc.ui.stepMarker(0 to 40, 100 to 60, 0f))
        assertEquals(50f to 50f, app.coffeecalc.ui.stepMarker(0 to 40, 100 to 60, 0.5f))
        assertEquals(100f to 60f, app.coffeecalc.ui.stepMarker(0 to 40, 100 to 60, 1f))
        assertEquals(100f to 60f, app.coffeecalc.ui.stepMarker(0 to 40, 100 to 60, 2f))
    }
}
