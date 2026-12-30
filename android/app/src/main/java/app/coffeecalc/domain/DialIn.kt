package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** Dial-in rules version (1.12.2 counts as 1). Provenance only: a stored record is never recomputed because of it. */
const val DIAL_IN = 2

val TASTE_DETAILS = listOf("hollow", "heavy", "sweet", "clean", "acidity")
private val DEFECTS = listOf("sour", "flat", "bitter", "astringent", "weak", "strong", "hollow", "heavy")
private val POSITIVES = listOf("balanced", "sweet", "clean", "acidity")
val REC_KINDS = listOf("none", "keep", "grind", "temp", "ratio", "steep", "bypass", "ice", "revert")
/** The kinds that change one parameter ("Brew again with this change"). */
val LEVER_KINDS = listOf("grind", "temp", "ratio", "steep", "bypass", "ice")

// ENGINE-002: strategies

@Serializable
data class TimeRule(val signal: String, val minSec: Double?, val fraction: Double?, val decides: Boolean)

@Serializable
data class Strategy(val strategy: String, val levers: List<String>, val time: TimeRule, val ratioPolicy: String?)

private val PERCOLATION = setOf("pourOver", "oxo", "iced", "unknown")
private val STEEPED = setOf("immersion", "aeropress", "hybrid")

/** [bypass], [ice]: grams in entry.brewSnapshot.recipe, null without a snapshot (dial-in-strategy.json). */
fun strategyFor(method: String, bypass: Double?, ice: Double?): Strategy {
    val s = when (method) {
        "v60", "kalita", "chemex", "origami", "orea", "april", "melitta", "phin" -> "pourOver"
        "frenchpress", "siphon" -> "immersion"
        "clever", "switch" -> "hybrid"
        "aeropress" -> "aeropress"
        "oxo" -> "oxo"
        "espresso" -> "espresso"
        "moka" -> "moka"
        "coldbrew" -> "coldBrew"
        "iced" -> "iced"
        else -> "unknown"
    }
    val time = when (s) {
        "pourOver", "hybrid", "iced" -> TimeRule("drawdown", 15.0, 0.1, true)
        "oxo", "unknown" -> TimeRule("total", 15.0, 0.1, true)
        "espresso" -> TimeRule("shot", 5.0, 0.0, false)
        else -> TimeRule("none", null, null, false)
    }
    val strength = when {
        s == "espresso" -> "ratio"
        (bypass ?: 0.0) > 0 -> "bypass"
        (ice ?: 0.0) > 0 -> "ice"
        ratioPolicy(method, 1.0, null) != null -> "ratio"
        else -> null
    }
    val levers = buildList {
        add("grind")
        if (s !in setOf("espresso", "moka", "coldBrew")) add("temp")
        if (strength == "ratio") add("ratio")
        if (s in STEEPED || s == "coldBrew") add("steep")
        if (strength == "bypass" || strength == "ice") add(strength)
    }
    return Strategy(s, levers, time, method.takeIf { strength == "ratio" })
}

private fun JournalEntry.strategy() = strategyFor(method, brewSnapshot?.recipe?.bypass, brewSnapshot?.recipe?.ice)

// ENGINE-003: taste model

@Serializable
data class TasteModel(val defects: List<String>, val positives: List<String>, val extraction: String, val strength: String)

fun tasteModel(taste: List<String>?, tasteDetail: List<String>?): TasteModel {
    val tags = (taste.orEmpty().filter { it in TASTES } + tasteDetail.orEmpty().filter { it in TASTE_DETAILS }).toSet()
    val defects = DEFECTS.filter { it in tags }
    val positives = POSITIVES.filter { it in tags }
    fun pair(a: Boolean, b: Boolean, both: String, ifA: String, ifB: String) = if (a && b) both else if (a) ifA else if (b) ifB else "none"
    return TasteModel(defects, positives,
        pair("sour" in tags, "bitter" in tags, "mixed", "under", "over"),
        pair("strong" in tags || "heavy" in tags, "weak" in tags, "mixed", "strong", "weak"))
}

// ENGINE-004: context

@Serializable
data class TimeSignal(val code: String, val value: Int?)

fun timeSignal(entry: JournalEntry, strategy: Strategy): TimeSignal {
    val t = strategy.time
    if (t.signal == "none") return TimeSignal("none", null)
    val plan = entry.timeSec ?: return TimeSignal("unknown", null)
    val actual = entry.actualSec ?: return TimeSignal("unknown", null)
    val d = actual - plan
    val limit = maxOf(t.minSec ?: 0.0, (t.fraction ?: 0.0) * plan)
    return TimeSignal(if (d >= limit) "slow" else if (d <= -limit) "fast" else "onTarget", d)
}

@Serializable
data class BeanAge(val days: Int, val code: String?)

private val ISO_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)

/** Whole UTC days from [roastedOn] 00:00 UTC to [brewedAt]; null for no date, a malformed one or one after the brew. */
fun beanAge(brewedAt: Long, roastedOn: String?): BeanAge? {
    val day = roastedOn?.let { runCatching { LocalDate.parse(it, ISO_DATE) }.getOrNull() } ?: return null
    val ms = brewedAt - day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    if (ms < 0) return null
    val days = Math.floorDiv(ms, 86_400_000L).toInt()
    return BeanAge(days, if (days <= 3) "fresh" else if (days >= 42) "old" else null)
}

/** The significant parameters that differ (recipe, bean, grinder, grind, tempC, ratio, dose, water); comparable = at most one. */
fun comparable(a: JournalEntry, b: JournalEntry, grinders: List<Grinder>): List<String> = buildList {
    if (a.recipeId != b.recipeId) add("recipe")
    if (a.beanId != b.beanId) add("bean")
    if (a.grinderId != b.grinderId) { add("grinder"); add("grind") }
    else {
        val g = a.entryGrinder(grinders)
        val sa = g?.let { grindStep(a.grind, it) }
        val sb = g?.let { grindStep(b.grind, it) }
        if (if (sa != null && sb != null) sa != sb else a.grind.orEmpty().trim() != b.grind.orEmpty().trim()) add("grind")
    }
    if (a.tempC != b.tempC) add("tempC")
    if (Math.round(a.ratio * 10) != Math.round(b.ratio * 10)) add("ratio")
    if (Math.round(a.dose * 10) != Math.round(b.dose * 10)) add("dose")
    if (a.waterSnapshot?.profileId != b.waterSnapshot?.profileId || a.waterSnapshot?.revision != b.waterSnapshot?.revision) add("water")
}

/** Grind steps for one notch: max(1, round half-up(target / µm per step)), 40 µm (15 µm espresso); 1 without a µm model. */
fun grindNotch(entry: JournalEntry, grinders: List<Grinder>): Int {
    val g = entry.entryGrinder(grinders) ?: return 1
    grindStep(entry.grind, g) ?: return 1
    val ups = g.umPerStep ?: g.points?.takeIf { it.size >= 2 }?.let { p -> (p.last().um - p.first().um) / (p.last().step - p.first().step) } ?: return 1
    if (!(ups > 0)) return 1
    return maxOf(1, Math.round((if (entry.method == "espresso") 15.0 else 40.0) / ups).toInt())
}

@Serializable
data class Observation(val kind: String, val code: String, val value: Double? = null, val entry: String? = null)

/** Supporting facts in the record order (taste, time, rating, water, roast, age); [bean] counts only for the entry's beanId. */
fun observations(entry: JournalEntry, bean: Bean?): List<Observation> = buildList {
    val m = tasteModel(entry.taste, entry.tasteDetail)
    (m.defects + m.positives).forEach { add(Observation("taste", it)) }
    val t = timeSignal(entry, entry.strategy())
    if (t.code != "none") add(Observation("time", t.code, t.value?.toDouble()))
    entry.rating?.let { add(Observation("rating", "rating", it.toDouble())) }
    entry.waterSnapshot?.result?.kh?.takeIf { it > 40 }?.let { add(Observation("water", "highKh", it)) }
    val own = bean?.takeIf { it.id == entry.beanId }
    own?.roast?.takeIf { it == "light" || it == "dark" }?.let { add(Observation("roast", it)) }
    own?.let { beanAge(entry.brewedAt, it.roastedOn) }?.takeIf { it.code != null }?.let { add(Observation("age", it.code!!, it.days.toDouble())) }
}

// ENGINE-001: the record

@Serializable
data class RecConstraint(val lever: String, val code: String)

@Serializable
data class RecEquipment(val method: String, val strategy: String, val grinderId: String? = null,
    val grinderInstanceId: String? = null, val calibrationRev: Int? = null)

@Serializable
data class RecInputs(val rating: Int?, val taste: List<String>?, val tasteDetail: List<String>?, val actualSec: Int?)

@Serializable
data class RecEvent(val status: String, val at: Long)

/** recommendation.schema.json revision 1; [previous]/[proposed] are a number or {step, text}. */
@Serializable
data class Recommendation(
    val version: Int = 1, val id: String, val from: String, val engine: Int = DIAL_IN, val rule: String,
    val kind: String, val delta: Double, val reason: String,
    val previous: JsonElement? = null, val proposed: JsonElement? = null,
    val revertTo: String? = null, val rating: Int? = null, val ask: String? = null,
    val confidence: String?, val basis: String? = null,
    val observations: List<Observation>, val constraints: List<RecConstraint>,
    val equipment: RecEquipment, val inputs: RecInputs, val events: List<RecEvent> = emptyList(),
) {
    val change get() = NextChange(kind, delta, reason, rating?.takeIf { reason == "best" || reason == "revert" })
}

fun validRecommendation(r: Recommendation): Boolean = r.version == 1 && r.id.startsWith("rec-") && r.id.length > 4 &&
    r.from.isNotEmpty() && r.engine >= 2 && r.rule.isNotEmpty() && r.kind in REC_KINDS && r.delta.isFinite() && r.reason.isNotEmpty() &&
    listOfNotNull(r.previous, r.proposed).all { it == JsonNull || it is JsonPrimitive && !it.isString && it.doubleOrNull?.isFinite() == true ||
        it is JsonObject && it.keys == setOf("step", "text") && (it["step"] == JsonNull || (it["step"] as? JsonPrimitive)?.intOrNull?.let { s -> s >= 0 } == true) &&
            (it["text"] == JsonNull || (it["text"] as? JsonPrimitive)?.isString == true) } &&
    (r.rating == null || r.rating in 1..5) && (r.ask == null || r.ask in listOf("taste", "time", "rating", "repeat", "flow")) &&
    (r.confidence == null || r.confidence in listOf("high", "medium", "low")) && (r.basis == null || r.basis in listOf("heuristic", "evidence", "personal")) &&
    r.observations.all { it.kind in listOf("taste", "time", "rating", "water", "history", "roast", "age", "equipment") && it.code.isNotEmpty() && it.value?.isFinite() != false } &&
    r.constraints.all { it.lever in LEVER_KINDS && it.code in listOf("equipment", "noValue", "range", "capacity", "notAdjustable", "tried") } &&
    r.equipment.method.isNotEmpty() && r.equipment.strategy in listOf("pourOver", "immersion", "hybrid", "aeropress", "oxo", "espresso", "moka", "coldBrew", "iced", "unknown") &&
    (r.equipment.calibrationRev == null || r.equipment.calibrationRev >= 1) &&
    (r.inputs.rating == null || r.inputs.rating in 1..5) && (r.inputs.actualSec == null || r.inputs.actualSec >= 0) &&
    r.events.all { it.status in listOf("accepted", "dismissed") && it.at >= 0 }

/** A supplied record at a read boundary: JSON types as the schema states them, then the semantic check. */
fun readRecommendation(raw: JsonElement): Recommendation? = runCatching {
    require(strictTypes(Recommendation.serializer().descriptor, raw, emptySet()))
    json.decodeFromJsonElement<Recommendation>(raw).takeIf(::validRecommendation)
}.getOrNull()

// ENGINE-005 / 006: decision

private const val EPS = 1e-9
private val EVIDENCE = setOf("weak", "strong", "sour", "sourFast", "sourSteep", "bitterSteep", "astringent")
private val PERSONAL = setOf("best", "switchLever", "tried", "oscillation", "revert")

private data class Cand(val kind: String, val delta: Double, val reason: String)

private class Decision(val kind: String, val delta: Double, val reason: String, val rule: String, val ask: String? = null,
    val revertTo: String? = null, val rating: Int? = null)

private fun none(reason: String, rule: String, ask: String? = null) = Decision("none", 0.0, reason, rule, ask)

private class Engine(val entry: JournalEntry, val history: List<JournalEntry>, val recipe: Recipe?, val bean: Bean?, val grinders: List<Grinder>) {
    val strategy = entry.strategy()
    val model = tasteModel(entry.taste, entry.tasteDetail)
    val time = timeSignal(entry, strategy)
    val decides = strategy.time.decides
    val slow = decides && time.code == "slow"
    val fast = decides && time.code == "fast"
    val grinder = entry.entryGrinder(grinders)
    val step = grinder?.let { grindStep(entry.grind, it) }
    val notch = grindNotch(entry, grinders)
    val snap = entry.brewSnapshot?.recipe
    val steps = (snap ?: recipe)?.steps
    val roast = bean?.takeIf { it.id == entry.beanId }?.roast
    val constraints = mutableListOf<RecConstraint>()
    val found = mutableListOf<Observation>()
    val earlier = if (entry.beanId == null) emptyList() else sortJournal(history.filter {
        it.brewedAt < entry.brewedAt && it.recipeId == entry.recipeId && it.beanId == entry.beanId
    })

    fun has(tag: String) = tag in model.defects

    fun strengthLever() = when {
        "bypass" in strategy.levers -> "bypass"
        "ice" in strategy.levers -> "ice"
        "ratio" in strategy.levers -> "ratio"
        else -> null
    }

    fun grams(lever: String) = if (lever == "bypass") snap?.bypass else snap?.ice

    /** Rule 10 for one candidate: null when valid, else the constraint code. */
    fun check(c: Cand): String? = when (c.kind) {
        "grind" -> if (step == null) null else (step + Math.round(c.delta).toInt()).let { if (it < 0 || it > (grinder?.let(::maxStep) ?: Int.MAX_VALUE)) "range" else null }
        "temp" -> when {
            "temp" !in strategy.levers -> "notAdjustable"
            entry.tempC == null -> "noValue"
            entry.tempC < 50 -> "equipment"
            else -> (entry.tempC + c.delta).let { t ->
                if (t in 70.0 - EPS..100.0 + EPS && (recipe == null || recipe.steps.all { s -> s.tempC == null || s.tempC + t - recipe.tempC in 0.0 - EPS..100.0 + EPS })) null else "range"
            }
        }
        "ratio" -> {
            val p = if ("ratio" in strategy.levers) ratioPolicy(entry.method, entry.ratio, recipe) else null
            if (p == null) "notAdjustable" else {
                fun distance(r: Double) = maxOf(0.0, p.min - r, r - p.max)
                val next = entry.ratio + c.delta
                val bs = entry.brewSnapshot
                val water = if (bs == null) Math.round(entry.dose * next).toDouble()
                    else bs.replan(bs.recipe, bs.input.brewMode, bs.input.value, next).takeIf { it.ok }?.recipe?.water
                when {
                    !(distance(next) <= EPS || distance(next) < distance(entry.ratio)) || water == null -> "range"
                    recipe?.maxWater != null && water > recipe.maxWater + EPS -> "capacity"
                    else -> null
                }
            }
        }
        "steep" -> {
            val last = steps?.lastOrNull { it.to != null }
            val plan = entry.timeSec
            when {
                "steep" !in strategy.levers -> "notAdjustable"
                last == null || plan == null -> "noValue"
                (plan + c.delta) > (if (strategy.strategy == "coldBrew") 86_400 else 1_200) || plan + c.delta <= last.at ||
                    steps.any { it.at > last.at && it.at + c.delta <= last.at } -> "range"
                else -> null
            }
        }
        "bypass", "ice" -> {
            val g = grams(c.kind)
            when {
                c.kind !in strategy.levers -> "notAdjustable"
                g == null || snap == null -> "noValue"
                g + c.delta < -EPS -> "range"
                (snap.water + (snap.bypass ?: 0.0) + (snap.ice ?: 0.0) + c.delta) / snap.dose > (ratioPolicy(entry.method, entry.ratio, null)?.max ?: 20.0) + EPS -> "range"
                else -> null
            }
        }
        else -> null
    }

    /** The first valid candidate; every rejected one becomes a constraint. */
    fun pick(vararg cs: Cand?): Cand? {
        for (c in cs) if (c != null) { val code = check(c) ?: return c; constraints += RecConstraint(c.kind, code) }
        return null
    }

    fun limit(rule: String = "L10") = none(if (constraints.any { it.code == "range" || it.code == "capacity" }) "atLimit" else "notAdjustable", rule)

    fun strength(sign: Int, reason: String): Cand? {
        val lever = strengthLever() ?: run { constraints += RecConstraint("ratio", "notAdjustable"); return null }
        return when (lever) {
            "ratio" -> {
                val p = ratioPolicy(entry.method, entry.ratio, recipe) ?: run { constraints += RecConstraint("ratio", "notAdjustable"); return null }
                pick(Cand("ratio", sign * p.step, reason))
            }
            else -> {
                val g = grams(lever) ?: run { constraints += RecConstraint(lever, "noValue"); return null }
                val r = when (reason) { "strong" -> "strongBypass"; "weak" -> "weakBypass"; else -> reason }
                    .let { if (lever == "ice") it.replace("Bypass", "Ice") else it }
                pick(Cand(lever, sign * maxOf(1, Math.round(g * 0.1).toInt()).toDouble(), r))
            }
        }
    }

    fun grind(sign: Int, reason: String) = Cand("grind", (sign * notch).toDouble(), reason)

    /** A grind notch, else the paired temperature (R12), else the limit. */
    fun grindOrTemp(sign: Int, reason: String, rule: String): Decision {
        pick(grind(sign, reason))?.let { return it.decide(rule) }
        pick(Cand("temp", if (sign < 0) 2.0 else -2.0, "grindLimit"))?.let { return it.decide("R12") }
        return limit()
    }

    fun Cand.decide(rule: String) = Decision(kind, delta, reason, rule)
    fun Cand.strengthRule() = if (kind == "ratio") "R3" else "R9"

    fun base(): Decision {
        if (model.defects.isEmpty() && model.positives.isEmpty()) return none("noTaste", "R1", "taste")
        if (has("sour") && "acidity" in model.positives) return none("mixedAcidity", "R2", "repeat")
        if (model.defects.isEmpty()) return Decision("keep", 0.0, if ("balanced" in model.positives) "balanced" else "positive", "R2")
        val extraction = has("sour") || has("bitter") || has("astringent")
        when (model.strength) {
            "mixed" -> return none("mixed", "R3", "repeat")
            "strong" -> { strength(1, "strong")?.let { return it.decide(it.strengthRule()) }; if (!extraction) return limit() }
            "weak" -> if (!extraction) return strength(-1, "weak")?.let { it.decide(it.strengthRule()) } ?: limit()
        }
        val s = strategy.strategy
        if (has("astringent")) {
            if (s in PERCOLATION || s == "espresso" || s == "moka" || s == "hybrid" && slow)
                return pick(grind(1, "astringent"))?.decide("R7") ?: limit()
            if (!has("sour") && !has("bitter")) return Decision("keep", 0.0, "astringentBean", "R7")
        }
        if (decides && (has("sour") && slow || has("bitter") && fast || has("sour") && has("bitter"))) return none("uneven", "R6", "flow")
        if (has("sour") && has("bitter")) return none("mixed", "R6", "repeat")
        if (has("sour")) return when (s) {
            in PERCOLATION -> grindOrTemp(-1, if (fast) "sourFast" else "sour", "R4")
            in STEEPED -> pick(Cand("steep", 30.0, "sourSteep"))?.decide("R10") ?: grindOrTemp(-1, "sour", "R10")
            "coldBrew" -> when {
                steps?.any { it.to != null } != true -> { constraints += RecConstraint("steep", "noValue"); grindOrTemp(-1, "sour", "R10") }
                (entry.timeSec ?: 0) >= 25_200 -> none("atEquilibrium", "R10")
                else -> pick(Cand("steep", 3600.0, "sourSteep"))?.decide("R10") ?: grindOrTemp(-1, "sour", "R10")
            }
            "espresso" -> pick(Cand("ratio", 0.2, "sourYield"))?.decide("R8") ?: limit()
            else -> none("notModelled", "R8")
        }
        if (has("bitter")) return when (s) {
            "oxo", "hybrid" -> strength(1, "bitterRatio")?.decide("R5") ?: grindOrTemp(1, if (slow) "bitterSlow" else "bitter", "R5")
            in PERCOLATION -> (if (roast == "dark") strength(1, "bitterDark")?.decide("R5") else null)
                ?: grindOrTemp(1, if (slow) "bitterSlow" else "bitter", "R5")
            in STEEPED -> (pick(Cand("steep", -30.0, "bitterSteep")) ?: strength(1, "bitterRatio"))?.decide("R10") ?: grindOrTemp(1, "bitter", "R10")
            "coldBrew" -> strength(1, "bitterRatio")?.decide("R10") ?: grindOrTemp(1, "bitter", "R10")
            "espresso" -> pick(Cand("ratio", -0.2, "bitterYield"))?.decide("R8") ?: limit()
            else -> pick(grind(1, "bitter"))?.decide("R5") ?: limit()
        }
        if (model.defects == listOf("flat")) {
            if ((entry.waterSnapshot?.result?.kh ?: 0.0) > 40) return none("flatWater", "R11")
            if (bean?.takeIf { it.id == entry.beanId }?.let { beanAge(entry.brewedAt, it.roastedOn) }?.code == "old") return none("flatBean", "R11")
            return none("flat", "R11", "repeat")
        }
        return none("unclear", "R11", "repeat")
    }

    /** The lever value a candidate targets on [e]; null when it cannot be read. */
    fun value(kind: String, e: JournalEntry): Double? = when (kind) {
        "grind" -> grinder?.let { g -> grindStep(e.grind, g)?.toDouble() }
        "temp" -> e.tempC
        "ratio" -> e.ratio
        "steep" -> e.timeSec?.toDouble()
        "bypass" -> e.brewSnapshot?.recipe?.let { it.bypass ?: 0.0 }
        "ice" -> e.brewSnapshot?.recipe?.let { it.ice ?: 0.0 }
        else -> null
    }

    fun target(c: Cand): Double? = value(c.kind, entry)?.let { it + c.delta }

    /** L1: the earlier comparable, rated brew of this coffee at the target that rated lower or swapped the extraction defect. */
    fun blocker(c: Cand): Pair<JournalEntry, String>? {
        val own = entry.rating ?: return null
        val t = target(c) ?: return null
        for (e in earlier) {
            val r = e.rating ?: continue
            val v = value(c.kind, e) ?: continue
            if (Math.abs(v - t) > EPS) continue
            if (!learningComparable(e, entry, c.kind, grinders)) continue
            val theirs = tasteModel(e.taste, e.tasteDetail).extraction
            if (r < own) return e to "tried"
            if (r == own && setOf(model.extraction, theirs) == setOf("under", "over")) return e to "oscillation"
        }
        return null
    }

    fun switched(c: Cand, reason: String) = when (c.kind) {
        "grind" -> Cand("temp", if (c.delta < 0) 2.0 else -2.0, reason)
        "temp" -> grind(if (c.delta > 0) -1 else 1, reason)
        else -> null
    }

    fun decide(): Decision {
        var d = base()
        if (d.kind == "grind") best(d.delta)?.let { return it }
        if (d.kind == "grind" || d.kind == "temp") switchLever(d)?.let { d = it }
        if (d.kind !in LEVER_KINDS) return d
        val c = Cand(d.kind, d.delta, d.reason)
        val (e, code) = blocker(c) ?: return d
        constraints += RecConstraint(c.kind, "tried")
        found += Observation("history", code, e.rating!!.toDouble(), e.id)
        switched(c, code)?.let { s ->
            val bad = check(s)
            if (bad == null && blocker(s) == null) return s.decide("L1")
            constraints += RecConstraint(s.kind, bad ?: "tried")
        }
        val own = entry.rating ?: 0
        earlier.filter { (it.rating ?: 0) > own }.maxByOrNull { it.rating!! }?.let {
            found += Observation("history", "revert", it.rating!!.toDouble(), it.id)
            return Decision("revert", 0.0, "revert", "L2", revertTo = it.id, rating = it.rating)
        }
        return none("explored", "L3", "repeat")
    }

    /**
     * Rule 9 (H9): the highest-rated earlier brew of this coffee on the same grinder model, instance and revision (or both model-only,
     * labelled legacy scope) with the same recorded water and recipe, when its setting lies in the same direction and in range.
     */
    fun best(delta: Double): Decision? {
        val g = grinder ?: return null
        val s = step ?: return null
        val own = entry.rating ?: 0
        val top = earlier.filter { (it.rating ?: 0) > own && learningComparable(it, entry, "grind", grinders, legacyGrinder = true) }
            .mapNotNull { e -> grindStep(e.grind, g)?.let { e to it } }
            .filter { (_, target) -> val d = target - s; d != 0 && (d > 0) == (delta > 0) && check(Cand("grind", d.toDouble(), "best")) == null }
            .sortedWith(compareByDescending<Pair<JournalEntry, Int>> { it.first.rating }.thenByDescending { it.first.brewedAt }.thenBy { it.first.id })
            .firstOrNull() ?: return null
        val diff = top.second - s
        if (diff == 0 || (diff > 0) != (delta > 0) || check(Cand("grind", diff.toDouble(), "best")) != null) return null
        found += Observation("history", "best", top.first.rating!!.toDouble(), top.first.id)
        return Decision("grind", diff.toDouble(), "best", "H9", rating = top.first.rating)
    }

    /** Rule 8 (H8): the same change was applied and the rating did not rise, so the other lever of the grind/temp pair. */
    fun switchLever(d: Decision): Decision? {
        val recorded = entry.suggestion
        val source = (if (recorded != null) earlier.firstOrNull { it.id == recorded.from } else earlier.firstOrNull()) ?: return null
        val shown = recorded?.let { NextChange(it.kind, it.delta, it.reason) } ?: nextChange(source, emptyList(), recipe, grinders)
        if (shown.kind != d.kind || Math.signum(shown.delta) != Math.signum(d.delta)) return null
        val outcome = suggestionOutcome(entry, source, shown, grinders)
        if (outcome.applied != "applied" || outcome.result !in listOf("unchanged", "worsened")) return null
        val s = switched(Cand(d.kind, d.delta, d.reason), "switchLever") ?: return null
        if (check(s) != null) return null
        found += Observation("history", "switchLever", entry = source.id)
        return s.decide("H8")
    }
}

private fun grindValue(step: Int?, text: String?) = buildJsonObject { put("step", step?.let(::JsonPrimitive) ?: JsonNull); put("text", text?.let(::JsonPrimitive) ?: JsonNull) }

/**
 * recommend(entry, history, recipe, context) (dial-in-decision.json): at most one change, explained by its rule and observations.
 * [recipe]: the current recipe for the limits, or null; [bean]: the bean with entry.beanId, or null.
 */
fun recommend(entry: JournalEntry, history: List<JournalEntry> = emptyList(), recipe: Recipe? = null, bean: Bean? = null,
              grinders: List<Grinder> = emptyList()): Recommendation {
    val en = Engine(entry, history, recipe, bean, grinders)
    val d = en.decide()
    val grindText = entry.grind?.takeIf { it.isNotBlank() }
    val (previous, proposed) = when (d.kind) {
        "grind" -> if (en.step != null) grindValue(en.step, entry.grind) to (en.step + Math.round(d.delta).toInt()).let { grindValue(it, grindLabel(it, en.grinder!!)) }
            else (grindText?.let { grindValue(null, it) }) to null
        "temp" -> entry.tempC?.let { JsonPrimitive(it) to JsonPrimitive(it + d.delta) } ?: (null to null)
        "ratio" -> JsonPrimitive(entry.ratio) to JsonPrimitive(entry.ratio + d.delta)
        "steep" -> entry.timeSec?.let { JsonPrimitive(it) to JsonPrimitive(it + d.delta) } ?: (null to null)
        "bypass", "ice" -> en.grams(d.kind)?.let { JsonPrimitive(it) to JsonPrimitive(it + d.delta) } ?: (null to null)
        else -> null to null
    }
    val obs = observations(entry, bean) + en.found +
        (if (d.kind == "grind" && proposed == null) listOf(Observation("equipment", if (grindText == null) "noGrind" else "grindText")) else emptyList())
    val lower = d.kind != "none" && (
        en.roast == "light" && d.reason in setOf("sour", "sourFast", "sourSteep", "sourYield") ||
        en.roast == "dark" && d.reason in setOf("bitter", "bitterSlow", "bitterRatio", "bitterSteep", "bitterYield") ||
        obs.any { it.kind == "age" } || d.kind == "grind" && proposed == null)
    val confidence = when {
        d.kind == "none" -> null
        d.reason in setOf("best", "revert") -> "high"
        d.reason in setOf("switchLever", "tried", "oscillation") || d.kind == "keep" && d.reason != "astringentBean" || d.reason in EVIDENCE -> "medium"
        else -> "low"
    }?.let { if (!lower) it else if (it == "high") "medium" else "low" }
    val basis = when {
        d.kind == "none" -> null
        d.reason in PERSONAL -> "personal"
        d.reason in EVIDENCE -> "evidence"
        else -> "heuristic"
    }
    val ask = d.ask ?: when {
        en.decides && en.time.code == "unknown" && d.rule in setOf("R4", "R5") -> "time"
        d.kind in LEVER_KINDS + "revert" && entry.rating == null -> "rating"
        else -> null
    }
    return Recommendation(
        id = "rec-${entry.id}", from = entry.id, rule = d.rule, kind = d.kind, delta = d.delta, reason = d.reason,
        previous = previous, proposed = proposed, revertTo = d.revertTo, rating = d.rating, ask = ask,
        confidence = confidence, basis = basis, observations = obs, constraints = en.constraints,
        equipment = RecEquipment(entry.method, en.strategy.strategy, entry.grinderId, entry.grinderInstanceId, entry.calibrationRev),
        inputs = entry.recInputs(),
    )
}

private fun JournalEntry.recInputs() = RecInputs(rating, taste?.takeIf { it.isNotEmpty() }, tasteDetail?.takeIf { it.isNotEmpty() }, actualSec)

// Status (recommendation-status.json)

@Serializable
data class RecOutcome(val applied: String, val result: String, val entry: String?)

@Serializable
data class RecStatus(val status: String, val outcome: RecOutcome?)

fun recommendationStatus(record: Recommendation, entries: List<JournalEntry>, grinders: List<Grinder> = emptyList()): RecStatus {
    val source = entries.firstOrNull { it.id == record.from } ?: return RecStatus("superseded", null)
    fun same(a: List<String>?, b: List<String>?) = a.orEmpty().toSet() == b.orEmpty().toSet()
    val now = source.recInputs()
    if (now.rating != record.inputs.rating || now.actualSec != record.inputs.actualSec ||
        !same(now.taste, record.inputs.taste) || !same(now.tasteDetail, record.inputs.tasteDetail)) return RecStatus("superseded", null)
    if (record.events.lastOrNull()?.status == "dismissed") return RecStatus("dismissed", null)
    val order = compareBy<JournalEntry>({ it.brewedAt }, { it.id })
    val follow = entries.filter { it.suggestion?.from == record.from }.minWithOrNull(order)
        ?: source.beanId?.let { bean -> entries.filter { it.brewedAt > source.brewedAt && it.recipeId == source.recipeId && it.beanId == bean }.minWithOrNull(order) }
    if (follow == null) return RecStatus(if (record.events.any { it.status == "accepted" }) "accepted" else "proposed", null)
    if (record.kind !in LEVER_KINDS) return RecStatus("superseded", null)
    val o = suggestionOutcome(follow, source, record.change, grinders)
    val status = when (o.applied) {
        "applied" -> if (o.result == "unknown") "applied" else o.result
        // Unknown application is inconclusive, never a failure (D-29).
        "partial", "mixed", "unknown" -> "inconclusive"
        "ignored" -> "ignored"
        else -> "superseded"
    }
    return RecStatus(status, RecOutcome(o.applied, o.result, follow.id))
}

/** The record the card shows and "Brew with this" applies: the stored one while its inputs hold, else [computed]. */
fun currentRecommendation(entry: JournalEntry, computed: Recommendation, entries: List<JournalEntry>, grinders: List<Grinder> = emptyList()): Recommendation =
    entry.recommendation?.takeIf { recommendationStatus(it, entries, grinders).status != "superseded" } ?: computed

/** The brew a revert record goes back to, or null when that entry was deleted (the action is then disabled). */
fun revertTarget(record: Recommendation, entries: List<JournalEntry>): JournalEntry? =
    record.revertTo?.let { id -> entries.firstOrNull { it.id == id } }

/** Appends a user action (accepted: Brew with this; dismissed) to the entry's stored record, computing [computed] first time. */
fun JournalEntry.withRecommendationEvent(computed: Recommendation, status: String, at: Long): JournalEntry {
    val kept = recommendation?.takeIf { it.id == computed.id && it.inputs == computed.inputs } ?: computed.copy(events = emptyList())
    return copy(recommendation = kept.copy(events = kept.events + RecEvent(status, at)))
}

// ENGINE-007: copy

@Serializable
data class RecText(val title: String, val previous: String?, val reason: String?, val keep: String?, val positives: String?,
    val ask: String?, val confidence: String?, val basis: String?, val observations: List<String>, val rationale: String? = null)

/** ENGINE-008: rule id -> rationale {pl, en} from the knowledge base (shared/data/dial-in-rules.json, bundled as an asset). */
fun parseRuleRationale(text: String): Map<String, Txt> =
    json.parseToJsonElement(text).jsonObject.getValue("rules").jsonArray.associate { r ->
        val o = r.jsonObject
        val t = o.getValue("rationale").jsonObject
        o.getValue("id").jsonPrimitive.content to Txt(t.getValue("pl").jsonPrimitive.content, t.getValue("en").jsonPrimitive.content)
    }

/** Whole hours "N h", whole minutes "N min", else "N s" (web steepSpan). */
private fun steepSpan(s: Int) = if (s >= 3600 && s % 3600 == 0) "${s / 3600} h" else if (s >= 60 && s % 60 == 0) "${s / 60} min" else "$s s"

/** "N klik / kliki / klików", "N click(s)" (web countN). */
/** The unit after a setting: "1 klik", "22 kliki", "25 klików" by the last whole number (grinders revision 5); other labels keep unit. */
fun unitAfter(g: Grinder, last: String, l: String): String {
    val forms = g.unitCount ?: return g.unit.l(l)
    val n = last.takeIf { it.all(Char::isDigit) }?.toIntOrNull() ?: return g.unit.l(l)
    return countN(l, n, forms.pl, forms.en).substringAfter(' ')
}

/** "22–24 kliki", or "21 klików" for one setting. */
fun grindSpan(g: Grinder, lo: String, hi: String, l: String, dash: String = "–") = "${if (lo == hi) lo else "$lo$dash$hi"} ${unitAfter(g, hi, l)}"

private fun countN(l: String, n: Int, pl: List<String>, en: List<String>): String {
    val a = Math.abs(n)
    if (l != "pl") return "$n ${if (a == 1) en[0] else en[1]}"
    val few = a % 10 in 2..4 && (a % 100 < 12 || a % 100 > 14)
    return "$n ${if (a == 1) pl[0] else if (few) pl[1] else pl[2]}"
}

private fun dot(x: Double, digits: Int): String {
    val s = String.format(Locale.ROOT, "%.${digits}f", x)
    return if (digits == 0) s else s.trimEnd('0').trimEnd('.')
}

private fun clock(sec: Int) = if (sec >= 3600) "%d:%02d:%02d".format(Locale.ROOT, sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(Locale.ROOT, sec / 60, sec % 60)

private fun Txt.l(l: String) = if (l == "pl") pl else en

val REC_TASTE = mapOf(
    "sour" to Txt("zbyt kwaśny", "too acidic"), "flat" to Txt("płaski", "flat"), "bitter" to Txt("zbyt gorzki", "too bitter"),
    "astringent" to Txt("cierpki", "astringent"), "weak" to Txt("zbyt słaby", "too weak"), "strong" to Txt("zbyt mocny", "too strong"),
    "hollow" to Txt("pusty", "hollow"), "heavy" to Txt("zbyt ciężki", "too heavy"), "balanced" to Txt("zrównoważony", "balanced"),
    "sweet" to Txt("słodki", "sweet"), "clean" to Txt("czysty", "clean"), "acidity" to Txt("z przyjemną kwasowością", "pleasant acidity"),
)

private val KEEP_POSITIVES = mapOf("balanced" to Txt("równowagę", "balance"), "sweet" to Txt("słodycz", "sweetness"),
    "clean" to Txt("czystość", "clean cup"), "acidity" to Txt("przyjemną kwasowość", "pleasant acidity"))

private val REASONS = mapOf(
    "sour" to Txt("Ostatnie parzenie było zbyt kwaśne.", "Your last brew tasted too acidic."),
    "sourFast" to Txt("Ostatnie parzenie skończyło się wcześnie i było zbyt kwaśne.", "Your last brew finished early and tasted too acidic."),
    "sourSteep" to Txt("Ostatnie parzenie było zbyt kwaśne; dłuższe parzenie więcej ekstrahuje.", "Your last brew tasted too acidic; a longer steep extracts more."),
    "sourYield" to Txt("Espresso było zbyt kwaśne; dłuższa wydajność zwykle pomaga bardziej niż drobniejsze mielenie.", "The shot tasted too acidic; a longer yield usually helps more than a finer grind."),
    "bitter" to Txt("Ostatnie parzenie było zbyt gorzkie.", "Your last brew tasted too bitter."),
    "bitterSlow" to Txt("Ostatnie parzenie trwało dłużej niż plan i było zbyt gorzkie.", "Your last brew ran longer than planned and tasted too bitter."),
    "bitterDark" to Txt("Przy ciemnym paleniu goryczka częściej wynika z mocy niż z mielenia.", "With a dark roast, bitterness is more often strength than grind."),
    "bitterRatio" to Txt("Ostatnie parzenie było zbyt gorzkie; więcej wody obniża moc.", "Your last brew tasted too bitter; more water lowers the strength."),
    "bitterSteep" to Txt("Ostatnie parzenie było zbyt gorzkie; krótsze parzenie mniej ekstrahuje.", "Your last brew tasted too bitter; a shorter steep extracts less."),
    "bitterYield" to Txt("Espresso było zbyt gorzkie; spróbuj krótszej wydajności.", "The shot tasted too bitter; try a shorter yield."),
    "weak" to Txt("Ostatnie parzenie było zbyt słabe.", "Your last brew tasted too weak."),
    "strong" to Txt("Ostatnie parzenie było zbyt mocne.", "Your last brew tasted too strong."),
    "astringent" to Txt("Cierpkość to zwykle drobne frakcje lub kanały, nie za długie parzenie.", "Astringency usually comes from fines or channeling, not from brewing too long."),
    "astringentBean" to Txt("Przy zaparzaniu cierpkość rzadko wynika z parzenia; sprawdź palenie lub ziarno.", "In immersion, astringency rarely comes from brewing; look at the roast or the bean."),
    "uneven" to Txt("Ten smak przy tym czasie wskazuje raczej na nierówny przepływ niż na jedno ustawienie.", "This taste with this time points to uneven flow rather than one setting."),
    "mixed" to Txt("Sygnały smaku są sprzeczne.", "The taste signals contradict each other."),
    "mixedAcidity" to Txt("Zaznaczono naraz zbyt kwaśny smak i przyjemną kwasowość.", "Both too acidic and pleasant acidity were tagged."),
    "flat" to Txt("Płaski smak ma kilka przyczyn: wodę, wiek kawy albo moc.", "A flat cup has several causes: water, bean age or strength."),
    "flatWater" to Txt("Płaski smak przy wysokiej zasadowości wody: spróbuj wody o niższym KH.", "A flat cup with high-alkalinity water: try water with a lower KH."),
    "flatBean" to Txt("Płaski smak przy kawie starszej niż 6 tygodni: mielenie tego nie naprawi.", "A flat cup from coffee older than 6 weeks: the grind will not fix it."),
    "unclear" to Txt("Ten opis smaku nie wskazuje jednej zmiany.", "This taste does not point to one change."),
    "balanced" to Txt("Ostatnie parzenie było zrównoważone.", "Your last brew was balanced."),
    "positive" to Txt("Ostatnie parzenie smakowało dobrze.", "Your last brew tasted good."),
    "grindLimit" to Txt("Młynek jest na skraju zakresu, więc zostaje temperatura.", "The grinder is at the end of its range, so the temperature is left."),
    "atLimit" to Txt("Ta zmiana wyszłaby poza bezpieczny zakres; zostaw ustawienia albo zmień je ręcznie.", "This change would leave the safe range; keep the settings or change them by hand."),
    "notAdjustable" to Txt("W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją.", "In this method strength comes from the dose or dilution, not the ratio."),
    "notModelled" to Txt("W kawiarce kwaśność zależy od ognia i wody na starcie; Dial tego nie modeluje.", "In a moka pot sourness depends on the heat and the starting water; Dial does not model them."),
    "atEquilibrium" to Txt("Po 7 godzinach dłuższe parzenie cold brew już nic nie zmienia.", "After 7 hours, a longer cold brew steep changes nothing."),
    "best" to Txt("Wróć do ustawienia z najlepszego parzenia tej kawy.", "Go back to the setting of your best brew of this coffee."),
    "switchLever" to Txt("Ta sama zmiana już nie pomogła, więc tym razem inny parametr.", "The same change did not help before, so a different setting this time."),
    "tried" to Txt("To ustawienie było już gorsze, więc tym razem inny parametr.", "That setting was worse before, so a different setting this time."),
    "oscillation" to Txt("Powrót do tamtego ustawienia dawał odwrotny problem, więc tym razem inny parametr.", "Going back gave the opposite problem, so a different setting this time."),
    "revert" to Txt("Poprzednie zmiany tej kawy nie poprawiły wyniku.", "Earlier changes to this coffee did not improve the result."),
    "explored" to Txt("Proste zmiany tej kawy są wyczerpane.", "The simple changes for this coffee are used up."),
    "weakBypass" to Txt("Ostatnie parzenie było zbyt słabe.", "Your last brew tasted too weak."),
    "strongBypass" to Txt("Ostatnie parzenie było zbyt mocne.", "Your last brew tasted too strong."),
    "weakIce" to Txt("Ostatnie parzenie było zbyt słabe.", "Your last brew tasted too weak."),
    "strongIce" to Txt("Ostatnie parzenie było zbyt mocne.", "Your last brew tasted too strong."),
)

private val ASKS = mapOf(
    "taste" to Txt("Zaznacz smak, żeby dostać podpowiedź.", "Tag the taste to get a suggestion."),
    "time" to Txt("Następnym razem zmierz czas parzenia.", "Next time, time the brew."),
    "rating" to Txt("Oceń to parzenie, żeby Dial wiedział, czy zmiana pomogła.", "Rate this brew so Dial can tell whether the change helped."),
    "repeat" to Txt("Zaparz jeszcze raz bez zmian i zaznacz smak.", "Brew once more unchanged and tag the taste."),
    "flow" to Txt("Następnym razem sprawdź, czy złoże jest płaskie i czy woda spływa równo.", "Next time, check that the bed is flat and the water drains evenly."),
)

private fun JsonElement?.num() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
private fun JsonElement?.grindStepOf() = ((this as? JsonObject)?.get("step") as? JsonPrimitive)?.intOrNull
private fun JsonElement?.grindTextOf() = ((this as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull

fun recommendationText(r: Recommendation, l: String, units: Units = Units.METRIC, grinders: List<Grinder> = emptyList(), rules: Map<String, Txt> = emptyMap()): RecText {
    val pl = l == "pl"
    fun t(p: String, e: String) = if (pl) p else e
    fun temp(c: Double) = if (units == Units.METRIC) "${dot(c, 0)} °C" else "${dot(c * 9 / 5 + 32, 0)} °F"
    fun mass(g: Double) = if (units == Units.METRIC) "${dot(g, if (g < 100) 1 else 0)} g" else "${dot(g / 28.3495, 2)} oz"
    fun ratio(x: Double) = "1:${dot(x, 1)}"
    val grinder = grinders.firstOrNull { it.id == r.equipment.grinderId }
    // A recognised step on a known grinder shows its label and unit, else the saved text in quotes (web grindText).
    fun grindValue(v: JsonElement?): String? {
        val step = v.grindStepOf()
        if (step != null && grinder != null) return "${grindLabel(step, grinder)} ${unitAfter(grinder, grindLabel(step, grinder), l)}"
        return (v.grindTextOf() ?: step?.toString())?.let { t("„$it”", "“$it”") }
    }
    fun seconds(s: Double) = "${dot(Math.abs(s), 0)} s"
    val prev = r.previous.num()
    val next = r.proposed.num()
    val title = when (r.kind) {
        "grind" -> grindValue(r.proposed)?.let { t("Spróbuj $it", "Try $it") } ?: run {
            val click = grinder?.unit?.en == "clicks"
            val n = countN(l, Math.abs(Math.round(r.delta)).toInt(), if (click) listOf("klik", "kliki", "klików") else listOf("krok", "kroki", "kroków"),
                if (click) listOf("click", "clicks") else listOf("step", "steps"))
            if (pl) "Zmiel o $n ${if (r.delta < 0) "drobniej" else "grubiej"}"
            else "Grind $n ${if (r.delta < 0) "finer" else "coarser"}"
        }
        "temp" -> t("Spróbuj ", "Try ") + temp(next ?: 0.0)
        "ratio" -> t("Spróbuj ", "Try ") + ratio(next ?: 0.0)
        "steep" -> steepSpan(Math.abs(r.delta).toInt()).let { span ->
            if (r.delta > 0) t("Parz $span dłużej: ", "Steep $span longer: ") else t("Parz $span krócej: ", "Steep $span shorter: ")
        } + clock((next ?: 0.0).toInt())
        "bypass" -> t("Spróbuj ${mass(next ?: 0.0)} wody do rozcieńczenia", "Try ${mass(next ?: 0.0)} of bypass water")
        "ice" -> t("Spróbuj ${mass(next ?: 0.0)} lodu", "Try ${mass(next ?: 0.0)} of ice")
        "keep" -> t("Powtórz bez zmian", "Repeat unchanged")
        "revert" -> t("Wróć do najlepszego parzenia (${r.rating}/5)", "Go back to your best brew (${r.rating}/5)")
        else -> if (r.reason == "noTaste") t("Dodaj smak", "Add taste") else t("Bez zmiany", "No change yet")
    }
    val was = t("Wcześniej ", "Previously ")
    val previous = when (r.kind) {
        "grind" -> grindValue(r.previous)?.let { was + it }
        "temp" -> prev?.let { was + temp(it) }
        "ratio" -> prev?.let { was + ratio(it) }
        "steep" -> prev?.let { was + clock(it.toInt()) }
        "bypass", "ice" -> prev?.let { was + mass(it) }
        else -> null
    }
    val model = tasteModel(r.inputs.taste, r.inputs.tasteDetail)
    // A lever change or a revert keeps the positives that came with the defect (spec ENGINE-007).
    val positives = model.positives.takeIf { (r.kind in LEVER_KINDS || r.kind == "revert") && it.isNotEmpty() }
        ?.joinToString(", ") { KEEP_POSITIVES.getValue(it).l(l) }?.let { t("Zachowaj: ", "Keep: ") + it }
    fun days(n: Int) = if (pl) "$n ${if (n == 1) "dzień" else "dni"}" else "$n ${if (n == 1) "day" else "days"}"
    val lines = r.observations.mapNotNull { o ->
        val v = o.value
        when (o.kind) {
            "taste" -> REC_TASTE[o.code]?.let { t("Smak: ", "Taste: ") + it.l(l) }
            // onTarget still says the difference when it is not 0 (within the threshold).
            "time" -> when {
                o.code == "unknown" -> t("Czas: nie zmierzono", "Time: not measured")
                o.code == "onTarget" && (v ?: 0.0) == 0.0 -> t("Czas: zgodnie z planem", "Time: as planned")
                (v ?: 0.0) < 0 -> t("Czas: ${seconds(v ?: 0.0)} krócej niż plan", "Time: ${seconds(v ?: 0.0)} shorter than planned")
                else -> t("Czas: ${seconds(v ?: 0.0)} dłużej niż plan", "Time: ${seconds(v ?: 0.0)} longer than planned")
            }
            "rating" -> t("Ocena: ", "Rating: ") + "${dot(v ?: 0.0, 0)}/5"
            "water" -> t("Woda: KH ${dot(v ?: 0.0, 1)} ppm (wysoka zasadowość)", "Water: KH ${dot(v ?: 0.0, 1)} ppm (high alkalinity)")
            "roast" -> if (o.code == "light") t("Jasne palenie: kwasowość bywa cechą kawy", "Light roast: acidity can be the coffee itself")
                else t("Ciemne palenie: goryczka bywa cechą kawy", "Dark roast: bitterness can be the coffee itself")
            "age" -> (v ?: 0.0).toInt().let { n ->
                if (o.code == "fresh") t("Świeża kawa (${days(n)} od palenia): wynik bywa niestabilny", "Fresh coffee (${days(n)} since roast): results can vary")
                else t("Kawa ${days(n)} od palenia: smak mógł się spłaszczyć", "Coffee ${days(n)} since roast: the flavour may have faded")
            }
            "history" -> when (o.code) {
                "best", "revert" -> t("Najlepsze parzenie tej kawy: ", "Best brew of this coffee: ") + "${dot(v ?: 0.0, 0)}/5"
                "tried" -> t("Ta zmiana była już próbowana: ", "This change was tried before: ") + "${dot(v ?: 0.0, 0)}/5"
                "oscillation" -> t("To ustawienie dało odwrotny problem: ", "That setting gave the opposite problem: ") + "${dot(v ?: 0.0, 0)}/5"
                "switchLever" -> t("Ta sama zmiana nie poprawiła oceny", "The same change did not raise the rating")
                else -> null
            }
            "equipment" -> if (o.code == "noGrind") t("Brak zapisanego mielenia", "No grind recorded")
                else t("Ustawienie młynka zapisane jako tekst: zmień je ręcznie", "Grind saved as text: turn it by hand")
            else -> null
        }
    }
    return RecText(
        title = title, previous = previous,
        reason = r.reason.takeIf { it != "noTaste" }?.let { REASONS[it]?.l(l) },
        keep = when (r.kind) {
            in LEVER_KINDS -> t("Pozostałe parametry bez zmian.", "Keep the remaining parameters unchanged.")
            "revert" -> t("Przywraca wszystkie ustawienia tamtego parzenia.", "Restores every setting of that brew.")
            else -> null
        },
        positives = positives,
        ask = r.ask?.let { ASKS[it]?.l(l) },
        confidence = r.confidence?.let { c -> t("Pewność: ", "Confidence: ") + when (c) { "high" -> t("wysoka", "high"); "medium" -> t("średnia", "medium"); else -> t("niska", "low") } },
        basis = when (r.basis) {
            "evidence" -> t("Oparte na badaniach", "Backed by research")
            "heuristic" -> t("Reguła heurystyczna", "Heuristic rule")
            "personal" -> t("Z Twoich parzeń", "From your brews")
            else -> null
        },
        observations = lines,
        rationale = rules[r.rule]?.l(l),
    )
}

/** The card's actions in order: brewWith, repeat, edit, explain, dismiss (dial-in-copy.json). */
fun recommendationActions(r: Recommendation, recipeExists: Boolean): List<String> = buildList {
    if (recipeExists && r.kind in LEVER_KINDS + "revert") add("brewWith")
    if (recipeExists && r.reason != "noTaste") add("repeat")
    add("edit")
    if (r.observations.isNotEmpty()) add("explain")
    add("dismiss")
}
