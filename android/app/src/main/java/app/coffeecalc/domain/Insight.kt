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
    // R3 (1.17.0): about 6 % of the current ratio, at least 0.1.
    val step = maxOf(0.1, Math.round(ratio * 0.6) / 10.0)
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

/** [recipe]: the current recipe of the entry, or null when it no longer exists (limits on its steps and maxWater skipped).
 *  [grinders] from grinders.json enable rule 9 and the grind limits. The change of [recommend] without a bean (1.17.0). */
fun nextChange(entry: JournalEntry, history: List<JournalEntry> = emptyList(), recipe: Recipe? = null, grinders: List<Grinder> = emptyList()): NextChange =
    recommend(entry, history, recipe, null, grinders).change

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
        "steep" -> if (entry.timeSec != null && source.timeSec != null) (entry.timeSec - source.timeSec).toDouble() else null
        "bypass" -> entry.brewSnapshot?.recipe?.let { a -> source.brewSnapshot?.recipe?.let { b -> (a.bypass ?: 0.0) - (b.bypass ?: 0.0) } }
        "ice" -> entry.brewSnapshot?.recipe?.let { a -> source.brewSnapshot?.recipe?.let { b -> (a.ice ?: 0.0) - (b.ice ?: 0.0) } }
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
    val r = copy(tempC = temps.tempC, steps = steps.zip(temps.steps) { step, t -> step.copy(tempC = t) })
    return change?.takeIf { it.kind == "steep" }?.let { r.shiftSteep(Math.round(it.delta).toInt()) } ?: r
}

/** The steep lever's apply path: timeSec and every step after the last pour (the end marker included) move by [delta];
 *  null when there is no pour or a moved step would no longer follow it. */
fun Recipe.shiftSteep(delta: Int): Recipe? {
    if (delta == 0) return null
    val last = steps.lastOrNull { it.to != null } ?: return null
    if (steps.any { it.at > last.at && it.at + delta <= last.at } || timeSec + delta <= last.at) return null
    return copy(timeSec = timeSec + delta, steps = steps.map { if (it.at > last.at) it.copy(at = it.at + delta) else it })
}

/** The grind a repeat carries into the recipe screen, its journal form and the session: only for the entry's own
 *  grinder, and none once the user picked a bean (that bean's best brew replaces the repeated one). */
fun JournalEntry.repeatGrindFor(grinders: List<Grinder>, selected: String, change: NextChange?, l: String, beanPicked: Boolean,
    instances: List<GrinderInstance> = emptyList()): String? =
    if (beanPicked || restoreGrinder(grinders, "", instances) != selected) null
    else repeatGrind(modelOf(grinders, instances, selected), change, l)

/** Unknown free text stays intact; numeric settings move by the grinder's actual step. */
fun JournalEntry.repeatGrind(grinder: Grinder?, change: NextChange? = null, l: String): String? = shiftGrind(grind, grinder, change, l)

/** [grind] moved by a grind change on [grinder]; unchanged when the grinder is unknown, the text is not a setting, or the step clamps. */
fun shiftGrind(grind: String?, grinder: Grinder?, change: NextChange?, l: String): String? {
    if (change?.kind != "grind" || change.delta == 0.0 || grinder == null) return grind
    val step = grindStep(grind, grinder) ?: return grind
    val target = (step + Math.round(change.delta).toInt()).coerceIn(0, maxStep(grinder) ?: Int.MAX_VALUE)
    return "${grindLabel(target, grinder)} ${grinder.unit.of(l)}"
}

