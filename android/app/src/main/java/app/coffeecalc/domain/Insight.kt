package app.coffeecalc.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

val TASTES = listOf("sour", "bitter", "weak", "strong", "astringent", "flat", "balanced")

/** [rating] is the best brew's rating, present only for reason "best". */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NextChange(val kind: String, val delta: Int, val reason: String,
                      @EncodeDefault(EncodeDefault.Mode.NEVER) val rating: Int? = null)

/** [grinders] from grinders.json enable rule 9 (back to the best grind); without them it never applies. */
fun nextChange(entry: JournalEntry, history: List<JournalEntry> = emptyList(), grinders: List<Grinder> = emptyList()): NextChange {
    val taste = entry.taste.orEmpty()
    val elapsed = if (entry.actualSec != null && entry.timeSec != null) entry.actualSec.toLong() - entry.timeSec else 0L
    val under = taste.any { it == "sour" || it == "flat" }
    val over = taste.any { it == "bitter" || it == "astringent" }
    val change = when {
        taste.isEmpty() -> NextChange("none", 0, "noTaste")
        taste == listOf("balanced") -> NextChange("keep", 0, "balanced")
        under && over -> NextChange("none", 0, "mixed")
        under && elapsed >= 15 && entry.tempC != null && entry.tempC + 2 > 100 -> NextChange("grind", -1, "sourSlowHot")
        under && elapsed >= 15 -> NextChange("temp", 2, "sourSlow")
        under -> NextChange("grind", -1, if (elapsed <= -15) "sourFast" else "sour")
        over && elapsed <= -15 -> NextChange("temp", -2, "bitterFast")
        over -> NextChange("grind", 1, if (elapsed >= 15) "bitterSlow" else "bitter")
        "weak" in taste && "strong" !in taste -> NextChange("ratio", -1, "weak")
        "strong" in taste && "weak" !in taste -> NextChange("ratio", 1, "strong")
        else -> NextChange("none", 0, "mixed")
    }
    val earlier = sortJournal(history.filter {
        it.brewedAt < entry.brewedAt && it.recipeId == entry.recipeId && it.beanId == entry.beanId
    })
    if (change.kind == "grind") bestGrind(entry, earlier, change.delta, grinders)?.let { return it }
    val previous = earlier.firstOrNull() ?: return change
    if (change.kind !in listOf("grind", "temp") ||
        entry.rating != null && entry.rating > (previous.rating ?: 0)) return change
    val before = nextChange(previous)
    if (before.kind != change.kind || before.delta != change.delta) return change
    return if (change.kind == "grind") NextChange("temp", -change.delta * 2, "switchLever")
    else NextChange("grind", -change.delta / 2, "switchLever")
}

/** Rule 9: the highest-rated earlier brew (newest on a tie, [earlier] is newest first) with the entry's grinder. */
private fun bestGrind(entry: JournalEntry, earlier: List<JournalEntry>, delta: Int, grinders: List<Grinder>): NextChange? {
    val grinder = entry.entryGrinder(grinders) ?: return null
    val step = grindStep(entry.grind, grinder) ?: return null
    val own = entry.rating ?: 0
    val best = earlier.filter { (it.rating ?: 0) > own && (it.grinderId == null || it.grinderId == grinder.id) }
        .mapNotNull { e -> grindStep(e.grind, grinder)?.let { e to it } }
        .maxByOrNull { it.first.rating ?: 0 } ?: return null
    val diff = best.second - step
    return if (diff != 0 && (diff > 0) == (delta > 0)) NextChange("grind", diff, "best", best.first.rating) else null
}

fun previousEntry(entries: List<JournalEntry>, entry: JournalEntry): JournalEntry? = sortJournal(entries.filter {
    it.brewedAt < entry.brewedAt && it.recipeId == entry.recipeId && (entry.beanId == null || it.beanId == entry.beanId)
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
    return av.mapNotNull { (field, value) -> if (value == bv.getValue(field)) null else EntryDiff(field, value, bv.getValue(field)) }
}

fun Recipe.forJournalRepeat(entry: JournalEntry, change: NextChange? = null): Recipe {
    val delta = if (change?.kind == "temp") change.delta else 0
    val temperature = (entry.tempC ?: tempC) + delta
    return copy(tempC = temperature,
        steps = steps.map { step -> step.copy(tempC = step.tempC?.plus(temperature - tempC)) })
}

/** The grind a repeat carries into the recipe screen, its journal form and the session: only for the entry's own
 *  grinder, and none once the user picked a bean (that bean's best brew replaces the repeated one). */
fun JournalEntry.repeatGrindFor(grinders: List<Grinder>, selected: String, change: NextChange?, l: String, beanPicked: Boolean): String? =
    if (beanPicked || entryGrinder(grinders)?.id != selected) null
    else repeatGrind(grinders.firstOrNull { it.id == selected }, change, l)

/** Unknown free text stays intact; numeric settings move by the grinder's actual step. */
fun JournalEntry.repeatGrind(grinder: Grinder?, change: NextChange? = null, l: String): String? {
    if (change?.kind != "grind" || change.delta == 0 || grinder == null) return grind
    val step = grindStep(grind, grinder) ?: return grind
    val target = (step + change.delta).coerceIn(0, maxStep(grinder) ?: Int.MAX_VALUE)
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
