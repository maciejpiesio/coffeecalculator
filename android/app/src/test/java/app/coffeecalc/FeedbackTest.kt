package app.coffeecalc

import app.coffeecalc.domain.CLICK_MS
import app.coffeecalc.domain.Caps
import app.coffeecalc.domain.Feedback
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.FeedbackPrefs
import app.coffeecalc.domain.Gate
import app.coffeecalc.domain.Origin
import app.coffeecalc.domain.PULSE_MS
import app.coffeecalc.domain.TimerPatterns
import app.coffeecalc.domain.decide
import app.coffeecalc.domain.dialEvent
import app.coffeecalc.domain.dialIndex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Same vectors as web/src/lib/feedback.test.ts; the manifest and samples are shared/feedback. */
class FeedbackTest {
    private val v = Json.parseToJsonElement(File("../../shared/test-vectors/feedback.json").readText()).jsonObject
    private val manifest = Json.parseToJsonElement(File("../../shared/feedback/feedback.json").readText()).jsonObject
    private fun prefs(o: JsonObject) = FeedbackPrefs(o.b("touchHaptics"), o.b("uiSounds"), o.b("dialClicks"), o.b("brewSounds"), o.b("brewVibration"))
    private fun JsonObject.b(k: String) = getValue(k).jsonPrimitive.boolean
    private fun merge(a: JsonObject, b: JsonObject?) = JsonObject(a + (b ?: JsonObject(emptyMap())))
    private fun ev(s: String) = FeedbackEvent.valueOf(s.uppercase())
    private fun evOrNull(e: kotlinx.serialization.json.JsonElement?) = if (e == null || e is JsonNull) null else ev(e.jsonPrimitive.content)

    @Test fun policyVectors() {
        for (c in v.getValue("policy").jsonArray.map { it.jsonObject }) {
            val p = prefs(merge(v.getValue("prefs").jsonObject, c["prefs"]?.jsonObject))
            val cp = merge(v.getValue("caps").jsonObject, c["caps"]?.jsonObject).let { Caps(it.b("audio"), it.b("haptics"), it.b("vibration")) }
            val gate = Gate()
            for (k in c.getValue("calls").jsonArray.map { it.jsonObject }) {
                val origin = k["origin"]?.jsonPrimitive?.content?.let { Origin.valueOf(it.uppercase()) } ?: Origin.USER
                val r = decide(ev(k.getValue("e").jsonPrimitive.content), origin, k["ok"]?.jsonPrimitive?.boolean ?: true,
                    k.getValue("t").jsonPrimitive.long, p, cp, gate, k["key"]?.jsonPrimitive?.content ?: "")
                val at = "${c["id"]}: ${k["e"]} at ${k["t"]}"
                assertEquals(at, evOrNull(k["sound"]), r.sound)
                assertEquals(at, evOrNull(k["haptic"]), r.haptic)
            }
        }
    }

    @Test fun dialVectors() {
        for (c in v.getValue("dial").jsonArray.map { it.jsonObject })
            assertEquals(c.toString(), evOrNull(c["expect"]), dialEvent(c.getValue("prev").jsonPrimitive.long, c.getValue("next").jsonPrimitive.long, c.getValue("base").jsonPrimitive.long))
        for (c in v.getValue("index").jsonArray.map { it.jsonObject })
            assertEquals(c.toString(), c.getValue("expect").jsonPrimitive.long, dialIndex(c.getValue("value").jsonPrimitive.double, c.getValue("step").jsonPrimitive.double))
    }

    @Test fun phoneDefaultsMatchTheVectors() =
        assertEquals(prefs(v.getValue("defaults").jsonObject.getValue("android").jsonObject), FeedbackPrefs())

    @Test fun manifestMapsTwelveEventsAndTheirLengths() {
        val events = manifest.getValue("events").jsonArray.map { it.jsonObject }
        assertEquals(FeedbackEvent.entries.map { it.id }, events.map { it.getValue("event").jsonPrimitive.content })
        for (e in events) {
            val fe = ev(e.getValue("event").jsonPrimitive.content)
            assertEquals("dial_${fe.id}.wav", e.getValue("file").jsonPrimitive.content)
            assertEquals(fe.id, e.getValue("durationMs").jsonPrimitive.long, fe.durationMs)
            assertEquals(fe.id, fe.timer, e.getValue("group").jsonPrimitive.content == "timer")
        }
        val t = manifest.getValue("timerPatterns").jsonObject
        fun arr(d: String, k: String) = t.getValue(d).jsonObject.getValue(k).jsonArray.map { it.jsonPrimitive.long }.toLongArray()
        assertArrayEquals(arr("phone", "step"), TimerPatterns.phoneStep)
        assertArrayEquals(arr("phone", "finish"), TimerPatterns.phoneFinish)
        assertArrayEquals(arr("wear", "step"), TimerPatterns.wearStep)
        assertArrayEquals(arr("wear", "finish"), TimerPatterns.wearFinish)
    }

    /** Wear has its own copy (no domain module there); it must stay equal to the manifest. */
    @Test fun wearPatternsMatchTheManifest() {
        val src = File("../wear/src/main/java/app/coffeecalc/wear/Watch.kt").readText()
        assertTrue(src.contains("longArrayOf(0, 32)"))
        assertTrue(src.contains("longArrayOf(0, 38, 105, 52)"))
    }

    @Test fun samplesArePcm16Mono48k() {
        for (e in FeedbackEvent.entries) {
            val b = ByteBuffer.wrap(File("../../shared/feedback/audio/dial_${e.id}.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x46464952, b.getInt(0)) // RIFF
            var o = 12; var data = 0; var fmt = -1
            while (o + 8 <= b.limit()) { val id = b.getInt(o); val n = b.getInt(o + 4); if (id == 0x20746d66) fmt = o + 8; if (id == 0x61746164) data = n; o += 8 + n + (n and 1) }
            assertEquals(1, b.getShort(fmt).toInt()); assertEquals(1, b.getShort(fmt + 2).toInt())
            assertEquals(48000, b.getInt(fmt + 4)); assertEquals(16, b.getShort(fmt + 14).toInt())
            assertEquals(e.id, e.durationMs, Math.round(data / 2.0 / 48.0))
        }
    }

    @Test fun fastDragAt60And120Hz() {
        for (hz in listOf(60, 120)) {
            var t = 0L
            val haptics = mutableListOf<Long>(); val clicks = mutableListOf<Long>()
            val f = Feedback({ FeedbackPrefs(true, true, true, true, true) }, { Caps(true, true, true) }, { t }, { clicks += t }, { haptics += t })
            var prev = dialIndex(15.0, 0.1)
            for (i in 1..hz) {
                t = i * 1000L / hz
                dialEvent(prev, prev + 1, dialIndex(20.0, 0.1))?.let { f.emit(it) }
                prev += 1
            }
            assertTrue("$hz Hz pulses", haptics.zipWithNext().all { (a, b) -> b - a >= PULSE_MS })
            assertTrue("$hz Hz clicks", clicks.zipWithNext().all { (a, b) -> b - a >= CLICK_MS })
            assertEquals(haptics.size, haptics.distinct().size)
        }
    }

    @Test fun allOffMeansNoAdapterCalls() {
        var calls = 0
        val f = Feedback({ FeedbackPrefs(false, false, false, false, false) }, { Caps(true, true, true) }, { 0L }, { calls++ }, { calls++ })
        for (o in Origin.entries) for (e in FeedbackEvent.entries) f.emit(e, o, true, "$o:$e")
        assertEquals(0, calls)
    }

    @Test fun failingAdaptersNeverThrow() {
        val f = Feedback({ FeedbackPrefs(true, true, true, true, true) }, { Caps(true, true, true) }, { 0L }, { error("sound") }, { error("vibrator") })
        f.emit(FeedbackEvent.FINISH, Origin.TIMER, true, "x:done")
        val g = Feedback({ error("prefs") }, { Caps(true, true, true) }, { 0L }, { }, { })
        assertEquals(null, g.emit(FeedbackEvent.SAVE).sound)
    }
}
