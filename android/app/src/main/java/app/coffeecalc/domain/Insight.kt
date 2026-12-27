package app.coffeecalc.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

val TASTES = listOf("sour", "bitter", "weak", "strong", "astringent", "flat", "balanced")

/** [rating] is the best brew's rating, present only for reason "best". [delta]: grind steps (negative = finer), °C, or ratio units. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NextChange(val kind: String, val delta: Double, val reason: String,
                      @EncodeDefault(EncodeDefault.Mode.NEVER) val rating: Int? = null) {
    constructor(kind: String, delta: Int, reason: String, rating: Int? = null) : this(kind, delta.toDouble(), reason, rating)
}

/** The suggestion a journal entry records, while it is still applied (journal schema revision 5). */
fun NextChange.recorded(from: String) = takeIf { kind in listOf("grind", "temp", "ratio") }?.let { JournalSuggestion(kind, delta, reason, from) }

@Serializable
data class RatioPolicy(val step: Double, val min: Double, val max: Double)

private val POUR_OVER = setOf("v60", "kalita", "chemex", "origami", "orea", "april", "melitta")
private val IMMERSION = setOf("aeropress", "frenchpress", "clever", "switch", "siphon", "phin")

/** Heuristic ratio lever per method (spec, Ratio policy); null = not adjustable. */
fun ratioPolicy(method: String, ratio: Double, recipe: Recipe?): RatioPolicy? {
    if ((recipe?.bypass ?: 0.0) > 0 || (recipe?.ice ?: 0.0) > 0) return null
    val step = if (ratio < 10) 0.5 else 1.0
    return when (method) {
        in POUR_OVER -> RatioPolicy(step, 12.0, 20.0)
        in IMMERSION -> RatioPolicy(step, 3.0, 20.0)
        "oxo" -> RatioPolicy(step, 3.0, 12.0)
        "espresso" -> RatioPolicy(0.2, 1.0, 5.0)
        "coldbrew" -> RatioPolicy(step, 4.0, 20.0)
        else -> null
    }
}

private const val EPS = 1e-9

/** Rule 10: every value the apply path would produce stays within limits; nothing is clamped afterwards. */
private fun valid(entry: JournalEntry, change: NextChange, recipe: Recipe?, grinders: List<Grinder>): Boolean = when (change.kind) {
    "temp" -> entry.tempC != null && entry.tempC >= 50 && (entry.tempC + change.delta).let { t ->
        t in 70.0 - EPS..100.0 + EPS && (recipe == null || recipe.steps.all { s -> s.tempC == null || s.tempC + t - recipe.tempC in 0.0 - EPS..100.0 + EPS })
    }
    "grind" -> {
        val grinder = entry.entryGrinder(grinders)
        val step = grinder?.let { grindStep(entry.grind, it) }
        if (grinder == null || step == null) true
        else (step + Math.round(change.delta).toInt()).let { it >= 0 && it <= (maxStep(grinder) ?: Int.MAX_VALUE) }
    }
    "ratio" -> ratioPolicy(entry.method, entry.ratio, recipe)?.let { p ->
        fun distance(r: Double) = maxOf(0.0, p.min - r, r - p.max)
        val next = entry.ratio + change.delta
        val inRange = distance(next) <= EPS || distance(next) < distance(entry.ratio)
        // The planned water is what the apply path produces: a snapshot replans with its input mode fixed (dose may move).
        val snap = entry.brewSnapshot
        val water = if (snap == null) Math.round(entry.dose * next).toDouble()
        else snap.replan(snap.recipe, snap.input.brewMode, snap.input.value, next).takeIf { it.ok }?.recipe?.water
        inRange && water != null && (recipe?.maxWater == null || water <= recipe.maxWater + EPS)
    } ?: false
    else -> true
}

/** Same coffee: both have a beanId and the ids are equal; without one an entry has no history. */
private fun sameCoffee(entry: JournalEntry, history: List<JournalEntry>) = if (entry.beanId == null) emptyList() else sortJournal(history.filter {
    it.brewedAt < entry.brewedAt && it.recipeId == entry.recipeId && it.beanId == entry.beanId
})

/** Rules 1–7 and 10 (spec, Next-brew suggestion). */
private fun baseChange(entry: JournalEntry, recipe: Recipe?, grinders: List<Grinder>): NextChange {
    val taste = entry.taste.orEmpty()
    val elapsed = if (entry.actualSec != null && entry.timeSec != null) entry.actualSec.toLong() - entry.timeSec else 0L
    val under = taste.any { it == "sour" || it == "flat" }
    val over = taste.any { it == "bitter" || it == "astringent" }
    fun ok(c: NextChange) = valid(entry, c, recipe, grinders)
    val change = when {
        taste.isEmpty() -> return NextChange("none", 0, "noTaste")
        taste == listOf("balanced") -> return NextChange("keep", 0, "balanced")
        under && over -> return NextChange("none", 0, "mixed")
        under && elapsed >= 15 -> NextChange("temp", 2, "sourSlow").takeIf(::ok) ?: NextChange("grind", -1, "sourSlowHot")
        under -> NextChange("grind", -1, if (elapsed <= -15) "sourFast" else "sour")
        over && elapsed <= -15 -> NextChange("temp", -2, "bitterFast").takeIf(::ok) ?: NextChange("grind", 1, "bitterFastCool")
        over -> NextChange("grind", 1, if (elapsed >= 15) "bitterSlow" else "bitter")
        ("weak" in taste) != ("strong" in taste) -> {
            val policy = ratioPolicy(entry.method, entry.ratio, recipe) ?: return NextChange("none", 0, "notAdjustable")
            if ("weak" in taste) NextChange("ratio", -policy.step, "weak") else NextChange("ratio", policy.step, "strong")
        }
        else -> return NextChange("none", 0, "mixed")
    }
    if (ok(change)) return change
    if (change.kind == "grind" && change.reason !in listOf("sourSlowHot", "bitterFastCool"))
        NextChange("temp", if (change.delta < 0) 2 else -2, "grindLimit").takeIf(::ok)?.let { return it }
    return NextChange("none", 0, "atLimit")
}

/** [recipe]: the current recipe of the entry, or null when it no longer exists (limits on its steps and maxWater skipped).
 *  [grinders] from grinders.json enable rule 9 and the grind limits. */
fun nextChange(entry: JournalEntry, history: List<JournalEntry> = emptyList(), recipe: Recipe? = null, grinders: List<Grinder> = emptyList()): NextChange {
    val change = baseChange(entry, recipe, grinders)
    if (change.kind !in listOf("grind", "temp")) return change
    val earlier = sameCoffee(entry, history)
    if (change.kind == "grind") bestGrind(entry, earlier, change.delta, grinders)?.let { return it }
    // Rule 8: switch the lever only when the earlier suggestion was made as shown and the rating did not rise.
    val recorded = entry.suggestion
    val source = if (recorded != null) earlier.firstOrNull { it.id == recorded.from } else earlier.firstOrNull()
    source ?: return change
    val shown = recorded?.let { NextChange(it.kind, it.delta, it.reason) } ?: nextChange(source, emptyList(), recipe, grinders)
    if (shown.kind != change.kind || Math.signum(shown.delta) != Math.signum(change.delta)) return change
    val outcome = suggestionOutcome(entry, source, shown, grinders)
    if (outcome.applied != "applied" || outcome.result !in listOf("unchanged", "worsened")) return change
    val switched = if (change.kind == "grind") NextChange("temp", if (change.delta < 0) 2 else -2, "switchLever")
        else NextChange("grind", if (change.delta > 0) -1 else 1, "switchLever")
    return if (valid(entry, switched, recipe, grinders)) switched else change
}

@Serializable
data class SuggestionOutcome(val applied: String, val result: String)

/** Whether a brew made the [shown] change computed for [source], and whether the rating rose (suggestion-outcome.json). */
fun suggestionOutcome(entry: JournalEntry, source: JournalEntry, shown: NextChange, grinders: List<Grinder>): SuggestionOutcome {
    val grinder = entry.entryGrinder(grinders)?.takeIf { source.grinderId == entry.grinderId }
    fun steps() = grinder?.let { g -> grindStep(entry.grind, g)?.let { a -> grindStep(source.grind, g)?.let { b -> a - b } } }
    val d: Double? = when (shown.kind) {
        "grind" -> steps()?.toDouble()
        "temp" -> if (entry.tempC != null && source.tempC != null) entry.tempC - source.tempC else null
        "ratio" -> entry.ratio - source.ratio
        else -> null
    }
    fun r1(x: Double) = Math.round(x * 10)
    val grindSame = steps()?.let { it == 0 } ?: (entry.grind.orEmpty().trim() == source.grind.orEmpty().trim())
    val others = buildList {
        if (shown.kind != "grind") { add(grindSame); add(entry.grinderId == source.grinderId) }
        if (shown.kind != "temp") add(entry.tempC == source.tempC)
        if (shown.kind != "ratio") add(r1(entry.ratio) == r1(source.ratio))
        add(r1(entry.dose) == r1(source.dose))
    }
    val sameSize = if (shown.kind == "grind") d == shown.delta else d != null && Math.abs(d - shown.delta) <= 0.05 + EPS
    val applied = when {
        d == null -> "unknown"
        Math.abs(d) <= EPS || Math.signum(d) != Math.signum(shown.delta) -> "ignored"
        !others.all { it } -> "mixed"
        sameSize -> "applied"
        else -> "partial"
    }
    val result = if (entry.rating == null || source.rating == null) "unknown"
        else if (entry.rating > source.rating) "improved" else if (entry.rating == source.rating) "unchanged" else "worsened"
    return SuggestionOutcome(applied, result)
}

/** Rule 9: the highest-rated earlier brew (newest on a tie, [earlier] is newest first) with the entry's grinder. */
private fun bestGrind(entry: JournalEntry, earlier: List<JournalEntry>, delta: Double, grinders: List<Grinder>): NextChange? {
    val grinder = entry.entryGrinder(grinders) ?: return null
    val step = grindStep(entry.grind, grinder) ?: return null
    val own = entry.rating ?: 0
    val best = earlier.filter { (it.rating ?: 0) > own && (it.grinderId == null || it.grinderId == grinder.id) }
        .mapNotNull { e -> grindStep(e.grind, grinder)?.let { e to it } }
        .maxByOrNull { it.first.rating ?: 0 } ?: return null
    val diff = best.second - step
    return if (diff != 0 && (diff > 0) == (delta > 0)) NextChange("grind", diff, "best", best.first.rating) else null
}

/** Descriptive, never a recommendation: the same bean state (the same beanId, or none on both). */
fun previousEntry(entries: List<JournalEntry>, entry: JournalEntry): JournalEntry? = sortJournal(entries.filter {
    it.brewedAt < entry.brewedAt && it.recipeId == entry.recipeId && it.beanId == entry.beanId
}).firstOrNull()

@Serializable
data class EntryDiff(val field: String, val a: JsonElement, val b: JsonElement)

fun diffEntries(a: JournalEntry, b: JournalEntry): List<EntryDiff> {
    fun values(e: JournalEntry): Map<String, JsonElement> {
        fun text(s: String?) = s?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull
        return linkedMapOf(
            "bean" to text(e.beanId ?: e.bean), "grinder" to text(e.grinderId), "grind" to text(e.grind),
            "dose" to JsonPrimitive(Math.round(e.dose * 10) / 10.0),
            "water" to JsonPrimitive(Math.round(e.water)),
            "ratio" to JsonPrimitive(Math.round(e.ratio * 10) / 10.0),
            "tempC" to (e.tempC?.let(::JsonPrimitive) ?: JsonNull),
            "actualSec" to (e.actualSec?.let(::JsonPrimitive) ?: JsonNull),
            "rating" to (e.rating?.let(::JsonPrimitive) ?: JsonNull),
            "taste" to JsonArray(e.taste.orEmpty().distinct().sorted().map(::JsonPrimitive)),
        )
    }
    val av = values(a)
    val bv = values(b)
    return av.mapNotNull { (field, value) -> if (value == bv.getValue(field)) null else EntryDiff(field, value, bv.getValue(field)) } +
        waterDiff(a.waterSnapshot, b.waterSnapshot)
}

@Serializable
data class RepeatTemps(val tempC: Double, val steps: List<Double?>)

/** The temperatures "Brew again" applies (repeat-temp.json): the change is dropped, then the entry temp, when a value
 *  would leave 0–100 °C. */
fun repeatTemps(entry: JournalEntry, recipe: Recipe, change: NextChange? = null): RepeatTemps {
    fun attempt(delta: Double) = shiftTemps(recipe, (entry.tempC ?: recipe.tempC) + delta)?.let { r -> RepeatTemps(r.tempC, r.steps.map { it.tempC }) }
    return change?.takeIf { it.kind == "temp" }?.let { attempt(it.delta) } ?: attempt(0.0)
        ?: RepeatTemps(recipe.tempC, recipe.steps.map { it.tempC })
}

/** [recipe] at overall temperature [t], every explicit step temperature moved by the same amount; null when any leaves 0–100 °C. */
fun shiftTemps(recipe: Recipe, t: Double): Recipe? {
    val steps = recipe.steps.map { it.copy(tempC = it.tempC?.plus(t - recipe.tempC)) }
    return recipe.copy(tempC = t, steps = steps).takeIf { (listOf(t) + steps.mapNotNull { it.tempC }).all { it in 0.0..100.0 } }
}

fun Recipe.forJournalRepeat(entry: JournalEntry, change: NextChange? = null): Recipe {
    val temps = repeatTemps(entry, this, change)
    return copy(tempC = temps.tempC, steps = steps.zip(temps.steps) { step, t -> step.copy(tempC = t) })
}

/** The grind a repeat carries into the recipe screen, its journal form and the session: only for the entry's own
 *  grinder, and none once the user picked a bean (that bean's best brew replaces the repeated one). */
fun JournalEntry.repeatGrindFor(grinders: List<Grinder>, selected: String, change: NextChange?, l: String, beanPicked: Boolean): String? =
    if (beanPicked || entryGrinder(grinders)?.id != selected) null
    else repeatGrind(grinders.firstOrNull { it.id == selected }, change, l)

/** Unknown free text stays intact; numeric settings move by the grinder's actual step. */
fun JournalEntry.repeatGrind(grinder: Grinder?, change: NextChange? = null, l: String): String? = shiftGrind(grind, grinder, change, l)

/** [grind] moved by a grind change on [grinder]; unchanged when the grinder is unknown, the text is not a setting, or the step clamps. */
fun shiftGrind(grind: String?, grinder: Grinder?, change: NextChange?, l: String): String? {
    if (change?.kind != "grind" || change.delta == 0.0 || grinder == null) return grind
    val step = grindStep(grind, grinder) ?: return grind
    val target = (step + Math.round(change.delta).toInt()).coerceIn(0, maxStep(grinder) ?: Int.MAX_VALUE)
    return "${grindLabel(target, grinder)} ${grinder.unit.of(l)}"
}

private fun maxStep(grinder: Grinder) = if (grinder.firstUm != null) (grinder.numbers!! - 1) * grinder.subLabels!!.size else null

/** The grinder step a free-text grind names (its first word), or null when it is not recognised (repeat-grind.json). */
fun grindStep(grind: String?, grinder: Grinder): Int? {
    val label = grind?.trim()?.split(Regex("\\s+"), limit = 2)?.first() ?: return null
    val max = maxStep(grinder)
    return if (max != null) (0..max).firstOrNull { grindLabel(it, grinder) == label }
        else label.toIntOrNull()?.takeIf { it >= 0 }
}
