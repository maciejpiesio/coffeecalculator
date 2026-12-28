package app.coffeecalc.domain

import kotlinx.serialization.Serializable

// Brew session model. Mirrors web/src/lib/session.ts; both pass shared/test-vectors/session.json.

sealed interface Frame {
    data class Done(val terminal: List<Step>, val total: Long) : Frame
    data class Running(
        val index: Int, val count: Int, val total: Long, val elapsed: Long, val duration: Long,
        val progress: Double, val current: List<Step>, val next: List<Step>, val nextAt: Long,
    ) : Frame
}

/** Plan position → segment. Equal `at` values form one segment; segments are half-open [at, next at). Steps at timeSec are terminal. */
fun frame(timeSec: Int, steps: List<Step>, ms: Long): Frame {
    val end = timeSec * 1000L
    val t = ms.coerceIn(0, end)
    // Segment 0 always exists; when nothing starts at 0 it is a wait before the first event.
    val groups = linkedMapOf<Long, MutableList<Step>>(0L to mutableListOf())
    for (s in steps) {
        val at = s.at * 1000L
        if (at >= end) continue
        groups.getOrPut(at) { mutableListOf() }.add(s)
    }
    val times = groups.keys.sorted()
    val terminal = steps.filter { it.at * 1000L == end }
    if (t == end) return Frame.Done(terminal, t)
    val i = times.indexOfLast { it <= t }
    val next = times.getOrNull(i + 1) ?: end
    return Frame.Running(i + 1, times.size, t, t - times[i], next - times[i],
        (t - times[i]).toDouble() / (next - times[i]), groups.getValue(times[i]), groups[next] ?: terminal, next)
}

fun frame(r: Recipe, ms: Long) = frame(r.timeSec, r.steps, ms)

/** Segment start times in ms, for notification segments. */
fun boundaries(r: Recipe) = (listOf(0L) + r.steps.map { it.at * 1000L }.filter { it < r.timeSec * 1000L }).distinct().sorted()

@Serializable
enum class Status { RUNNING, PAUSED, DONE }

enum class Signal { STEP, END }

/** active = real running time before `anchor`; skip = plan time jumped over by "next" (never counted as brewing time). */
@Serializable
data class Session(
    val v: Int = 1, val id: String, val recipe: Recipe, val status: Status,
    val active: Long, val skip: Long, val anchor: Long?, val signaled: Int,
    val brewedAt: Long? = null, val brewRatio: Double? = null, val brewGrinder: String? = null, val brewGrinderName: String? = null,
    val brewBeanId: String? = null, val brewBean: String? = null,
    /** Grind a journal repeat prefilled ("Brew again"); null = none, as for any other brew. */
    val brewGrind: String? = null,
    /** The next-brew suggestion this brew was started with, for the journal entry (revision 5). */
    val brewSuggestion: JournalSuggestion? = null,
    /** Immutable start configuration captured at Start (FIX-006); null for sessions started before it. */
    val brewSnapshot: BrewSnapshot? = null,
    /** The water picked for this brew, captured at Start (1.15.0); null = none picked. */
    val brewWater: WaterSnapshot? = null,
    /** The user's grinder and its calibration revision at Start (1.16.0); null = a catalog model or none. */
    val brewGrinderInstance: String? = null, val brewCalibrationRev: Int? = null,
) {
    val end get() = recipe.timeSec * 1000L
    fun activeMs(now: Long) = if (status == Status.RUNNING && anchor != null) active + maxOf(0L, now - anchor) else active
    fun planMs(now: Long) = minOf(end, activeMs(now) + skip)
    /** Time past the planned end (drawdown, overtime); 0 before it. */
    fun overMs(now: Long) = maxOf(0L, activeMs(now) + skip - end)
    fun pause(now: Long) = if (status != Status.RUNNING) this else copy(status = Status.PAUSED, active = activeMs(now), anchor = null)
    fun resume(now: Long) = if (status != Status.PAUSED) this else copy(status = Status.RUNNING, anchor = now)
    /** Keeps the real brewing time; finishing before the end counts the rest of the plan as skipped. */
    fun finish(now: Long): Session {
        if (status == Status.DONE) return this
        val a = activeMs(now)
        return copy(status = Status.DONE, active = a, anchor = null, skip = maxOf(skip, end - a))
    }
    fun isLast(now: Long) = when (val f = frame(recipe, planMs(now))) { is Frame.Done -> true; is Frame.Running -> f.nextAt >= end }
    /** signaled past the last segment: the planned end was announced and the session runs in overtime. */
    private val endSignal get() = boundaries(recipe).size + 1

    data class Next(val s: Session, val signal: Signal?)
    /** Moves the plan to the next boundary; keeps pause. On the last segment it jumps to the end (END once, overtime follows). */
    fun next(now: Long): Next {
        if (status == Status.DONE) return Next(this, null)
        val p = planMs(now)
        val f = frame(recipe, p)
        if (f !is Frame.Running) return Next(this, null)
        if (f.nextAt >= end) return Next(copy(skip = skip + end - p, signaled = endSignal), Signal.END)
        return Next(copy(skip = skip + f.nextAt - p, signaled = f.index + 1), Signal.STEP)
    }

    /**
     * Advances signals from the clock: at most one per call, never a backlog. The planned end signals END once and the
     * session keeps running (overtime) until finish; OVERTIME_LIMIT_MS past the end it finishes by itself with the planned time.
     */
    fun tick(now: Long): Pair<Session, Signal?> {
        if (status != Status.RUNNING) return this to null
        if (overMs(now) >= OVERTIME_LIMIT_MS) return copy(status = Status.DONE, active = end - skip, anchor = null) to null
        val f = frame(recipe, planMs(now))
        if (f is Frame.Done) return if (signaled < endSignal) copy(signaled = endSignal) to Signal.END else this to null
        if (f is Frame.Running && f.index > signaled) return copy(signaled = f.index) to Signal.STEP
        return this to null
    }

    /** Restored after process death: moved to [now] silently (state, signaled, maybe done). Later boundaries still signal. */
    fun settle(now: Long): Session = tick(now).first

    // A snapshot session may brew a historical method that is no longer in the catalog.
    fun valid(methods: List<Method>) = v == 1 && id.isNotEmpty() && (if (brewSnapshot != null) recipe.validShape() else recipe.valid(methods)) && active >= 0 && skip >= 0 && signaled >= 0 &&
        (status != Status.RUNNING || anchor != null) &&
        (brewBeanId == null || brewBeanId.isNotEmpty()) && (brewedAt == null || brewedAt >= 0) && (brewRatio == null || brewRatio.isFinite() && brewRatio > 0) &&
        (brewSuggestion == null || brewSuggestion.kind in listOf("grind", "temp", "ratio") && brewSuggestion.delta.isFinite() && brewSuggestion.from.isNotEmpty() && brewSuggestion.reason.isNotEmpty()) &&
        (brewSnapshot == null || brewSnapshot.valid() && brewSnapshot.recipe == recipe)

    companion object {
        /** Overtime after which a forgotten session finishes by itself. */
        const val OVERTIME_LIMIT_MS = 30 * 60 * 1000L
        fun begin(recipe: Recipe, now: Long, id: String) = Session(1, id, recipe, Status.RUNNING, 0, 0, now, 1)
    }
}

/** Neutral, localised segment title. "Bloom" only when the first pour's instruction says so. */
fun stepTitle(steps: List<Step>, current: List<Step>, index: Int): Txt {
    val firstPour = steps.firstOrNull { it.to != null }
    if (current.isNotEmpty() && current[0] === firstPour && Regex("\\bbloom", RegexOption.IGNORE_CASE).containsMatchIn(firstPour.text.en)) return Txt("Bloom", "Bloom")
    if (current.any { it.to != null }) return Txt("Nalewanie", "Pour")
    return Txt("Krok $index", "Step $index")
}

data class Target(val to: Double, val first: Boolean, val delta: Double?)

/** Target on the scale (cumulative). The first pour says "pour to", later ones "top up to" with the delta as a hint. */
fun stepTarget(steps: List<Step>, group: List<Step>): Target? {
    val pour = group.lastOrNull { it.to != null } ?: return null
    val before = steps.subList(0, steps.indexOfFirst { it === pour }).lastOrNull { it.to != null }
    return Target(pour.to!!, before == null, before?.to?.let { pour.to - it })
}

fun targetText(t: Target, lang: String, u: Units, yieldBased: Boolean = false): String {
    val m = fmtMass(t.to, u)
    if (yieldBased) return if (lang == "pl") "Uzysk $m" else "Yield $m"
    return if (lang == "pl") (if (t.first) "Zalej do $m" else "Dolej do $m") else "Pour to $m"
}

/** m:ss, from one hour h:mm:ss; never wraps after 24 h. */
fun fmtClock(ms: Long): String {
    val s = maxOf(0L, ms) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private val POUR_N = Regex("^(Nalewanie|Pour) [0-9]+$")

data class StepCopy(val text: String?, val duration: Boolean)

/**
 * The one instruction line under the current target. Only recognised templates are rewritten:
 * "Pour N" is dropped when a target already says it (its pour time stays), and the exact "Bloom, swirl" pair
 * under a Bloom title becomes one sentence. Anything else is kept whole. duration: durationSec still needs showing.
 */
fun stepCopy(x: Step, lang: String, title: String, hasTarget: Boolean): StepCopy {
    val d = x.durationSec
    if (d != null && d > 0 && title == "Bloom" && x.text.pl == "Bloom, zawiruj" && x.text.en == "Bloom, swirl")
        return StepCopy(if (lang == "pl") "Nalewaj przez $d s, następnie zawiruj." else "Pour for $d s, then swirl.", false)
    if (hasTarget && POUR_N.matches(x.text.of(lang)))
        return StepCopy(if (d != null && d > 0) (if (lang == "pl") "Nalewaj przez $d s." else "Pour for $d s.") else null, false)
    return StepCopy(x.text.of(lang), d != null && d > 0)
}

/** Note under the next target: the next steps' texts without a bare "Pour N" the target already covers. */
fun nextNote(next: List<Step>, lang: String, hasTarget: Boolean) =
    next.map { it.text.of(lang) }.filterNot { hasTarget && POUR_N.matches(it) }.joinToString(" ")

sealed interface Change {
    data class Temp(val tempC: Double) : Change
    data class Valve(val open: Boolean) : Change
}

/**
 * What the current segment changes against everything before it: a step temperature other than the one in use
 * (the recipe's until a step sets one), and a valve state other than the last one (the first valve step always counts).
 */
fun stepChanges(steps: List<Step>, tempC: Double, group: List<Step>): List<Change> {
    val start = group.firstOrNull()?.let { g -> steps.indexOfFirst { it === g } } ?: -1
    val before = if (start < 0) emptyList() else steps.subList(0, start)
    var t = before.lastOrNull { it.tempC != null }?.tempC ?: tempC
    var v = before.lastOrNull { it.valve != null }?.valve
    val out = mutableListOf<Change>()
    for (s in group) {
        if (s.tempC != null && s.tempC != t) { t = s.tempC; out += Change.Temp(t) }
        if (s.valve != null && s.valve != v) { v = s.valve; out += Change.Valve(v == "open") }
    }
    return out
}

fun changeText(c: Change, lang: String, u: Units) = when (c) {
    is Change.Temp -> if (lang == "pl") "Woda ${fmtTemp(c.tempC, u)}" else "Water ${fmtTemp(c.tempC, u)}"
    is Change.Valve -> if (lang == "pl") (if (c.open) "Otwórz zawór" else "Zamknij zawór") else (if (c.open) "Open the valve" else "Close the valve")
}

/** The water this pour adds, shown next to the cumulative scale target; none for the first pour (both are the same). */
fun incrementText(delta: Double?, lang: String, u: Units) =
    delta?.let { if (lang == "pl") "+${fmtMass(it, u)} w tym nalewaniu" else "+${fmtMass(it, u)} this pour" }

data class SegmentClock(val ms: Long, val left: Boolean)

/** The dial's clock: a pour counts up, any other segment counts down the time left (whole seconds rounded up, so 0:00 is the end). */
fun segmentClock(elapsed: Long, duration: Long, pour: Boolean) =
    if (pour) SegmentClock(elapsed, false) else SegmentClock((maxOf(0L, duration - elapsed) + 999) / 1000 * 1000, true)

/** Ice and bypass never count toward the scale target; one quiet line names them apart. */
fun extraText(ice: Double?, bypass: Double?, lang: String, u: Units): String? {
    val parts = listOfNotNull(ice?.takeIf { it > 0 }?.let { (if (lang == "pl") "lód " else "ice ") + fmtMass(it, u) }, bypass?.takeIf { it > 0 }?.let { "bypass " + fmtMass(it, u) })
    return if (parts.isEmpty()) null else (if (lang == "pl") "Poza celem wagi: " else "Not in the scale target: ") + parts.joinToString(" · ")
}
