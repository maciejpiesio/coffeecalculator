package app.coffeecalc.domain

/**
 * Sound and haptics: one pure decision per event. Mirrors web/src/lib/feedback.ts; vectors in
 * shared/test-vectors/feedback.json, samples and patterns in shared/feedback/. Brew logic never depends on this file.
 */
enum class FeedbackEvent(val timer: Boolean = false, val dial: Boolean = false) {
    TICK(dial = true), MARK(dial = true), SELECT, ON, OFF, SAVE, REJECT, START, PAUSE, RESUME, STEP(timer = true), FINISH(timer = true);
    val id get() = name.lowercase()
    /** Sample length (shared/feedback/feedback.json durationMs); a timer signal keeps the dial quiet this long. */
    val durationMs: Long get() = DURATION_MS.getValue(this)
}

private val DURATION_MS = mapOf(
    FeedbackEvent.TICK to 26L, FeedbackEvent.MARK to 43L, FeedbackEvent.SELECT to 62L, FeedbackEvent.ON to 94L,
    FeedbackEvent.OFF to 86L, FeedbackEvent.SAVE to 230L, FeedbackEvent.REJECT to 152L, FeedbackEvent.START to 305L,
    FeedbackEvent.PAUSE to 135L, FeedbackEvent.RESUME to 150L, FeedbackEvent.STEP to 340L, FeedbackEvent.FINISH to 760L,
)

/** Android wait/pulse waveforms from feedback.json timerPatterns, starting with a 0 ms wait, never repeated. */
object TimerPatterns {
    val phoneStep = longArrayOf(0, 42)
    val phoneFinish = longArrayOf(0, 48, 95, 72)
    val wearStep = longArrayOf(0, 32)
    val wearFinish = longArrayOf(0, 38, 105, 52)
}

/** USER: this client's own action; TIMER: a boundary it committed; REMOTE: the watch; RESTORE: attach, recovery, loading. */
enum class Origin { USER, TIMER, REMOTE, RESTORE }

data class FeedbackPrefs(
    val touchHaptics: Boolean = true,
    val uiSounds: Boolean = false,
    val dialClicks: Boolean = false,
    /** Off on the phone by default: an update must not start playing sounds for existing users. */
    val brewSounds: Boolean = false,
    val brewVibration: Boolean = true,
)

/** audio: a player is ready; haptics: short UI effects; vibration: timer waveforms. */
data class Caps(val audio: Boolean, val haptics: Boolean, val vibration: Boolean)

data class Effect(val sound: FeedbackEvent?, val haptic: FeedbackEvent?) { companion object { val NONE = Effect(null, null) } }

/** Mutable per-client policy state: last pulse, last dial click, end of the running timer signal, last boundary. */
class Gate {
    var pulseAt = -1_000_000_000_000L
    var clickAt = -1_000_000_000_000L
    var timerUntil = -1_000_000_000_000L
    var boundary = ""
}

const val PULSE_MS = 80L
const val CLICK_MS = 100L

/**
 * At most one sound and one haptic for an event that already happened. Nothing for a failed operation, the watch or
 * a restore. A boundary key (session id + target index or done) sounds once. The dial is quiet while a timer signal
 * plays and is rate limited: one pulse per 80 ms, one click per 100 ms, later values replace skipped ones.
 */
fun decide(e: FeedbackEvent, origin: Origin, ok: Boolean, now: Long, prefs: FeedbackPrefs, caps: Caps, gate: Gate, key: String = ""): Effect {
    if (!ok || origin == Origin.REMOTE || origin == Origin.RESTORE) return Effect.NONE
    if (e.timer) {
        if (key.isNotEmpty() && key == gate.boundary) return Effect.NONE
        if (key.isNotEmpty()) gate.boundary = key
        val r = Effect(e.takeIf { prefs.brewSounds && caps.audio }, e.takeIf { prefs.brewVibration && caps.vibration })
        if (r.sound != null || r.haptic != null) gate.timerUntil = now + e.durationMs
        if (r.haptic != null) gate.pulseAt = now
        return r
    }
    if (e.dial && now < gate.timerUntil) return Effect.NONE
    val haptic = e.takeIf { prefs.touchHaptics && caps.haptics && (!e.dial || now - gate.pulseAt >= PULSE_MS) }
    val sound = e.takeIf { prefs.uiSounds && caps.audio && (!e.dial || (prefs.dialClicks && now - gate.clickAt >= CLICK_MS)) }
    if (haptic != null) gate.pulseAt = now
    if (sound != null && e.dial) gate.clickAt = now
    return Effect(sound, haptic)
}

/** Dial position as an integer index of the quantised value (never pixels, angles or float modulo). Half-up, as on the web. */
fun dialIndex(value: Double, step: Double): Long = Math.round(value / step)

/** TICK for a real change, MARK when it reaches the recipe value or passes a multiple of 10 positions; null without a change. */
fun dialEvent(prev: Long, next: Long, base: Long): FeedbackEvent? {
    if (next == prev) return null
    if (next == base) return FeedbackEvent.MARK
    val crossed = if (next > prev) Math.floorDiv(next, 10L) > Math.floorDiv(prev, 10L)
    else -Math.floorDiv(-next, 10L) < -Math.floorDiv(-prev, 10L)
    return if (crossed) FeedbackEvent.MARK else FeedbackEvent.TICK
}

/** The client's one entry point: decides, then calls the adapters; an adapter error never reaches the caller. */
class Feedback(
    private val prefs: () -> FeedbackPrefs,
    private val caps: () -> Caps,
    private val now: () -> Long,
    private val play: (FeedbackEvent) -> Unit,
    private val haptic: (FeedbackEvent) -> Unit,
) {
    private val gate = Gate()
    @Synchronized
    fun emit(e: FeedbackEvent, origin: Origin = Origin.USER, ok: Boolean = true, key: String = ""): Effect {
        val r = runCatching { decide(e, origin, ok, now(), prefs(), caps(), gate, key) }.getOrElse { return Effect.NONE }
        r.sound?.let { s -> runCatching { play(s) } }
        r.haptic?.let { h -> runCatching { haptic(h) } }
        return r
    }
}
