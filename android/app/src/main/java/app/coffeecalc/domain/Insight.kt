package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

val TASTES = listOf("sour", "bitter", "weak", "strong", "astringent", "flat", "balanced")

@Serializable
data class NextChange(val kind: String, val delta: Int, val reason: String)

fun nextChange(entry: JournalEntry, history: List<JournalEntry> = emptyList()): NextChange {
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
    val previous = sortJournal(history.filter {
        it.brewedAt < entry.brewedAt && it.recipeId == entry.recipeId && it.beanId == entry.beanId
    }).firstOrNull() ?: return change
    if (change.kind !in listOf("grind", "temp") ||
        entry.rating != null && entry.rating > (previous.rating ?: 0)) return change
    val before = nextChange(previous)
    if (before.kind != change.kind || before.delta != change.delta) return change
    return if (change.kind == "grind") NextChange("temp", -change.delta * 2, "switchLever")
    else NextChange("grind", -change.delta / 2, "switchLever")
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
    val label = grind?.trim()?.split(Regex("\\s+"), limit = 2)?.first() ?: return null
    val maxStep = if (grinder.firstUm != null) (grinder.numbers!! - 1) * grinder.subLabels!!.size else null
    val step = if (maxStep != null) (0..maxStep).firstOrNull { grindLabel(it, grinder) == label }
        else label.toIntOrNull()?.takeIf { it >= 0 }
    step ?: return grind
    val target = (step + change.delta).coerceIn(0, maxStep ?: Int.MAX_VALUE)
    return "${grindLabel(target, grinder)} ${grinder.unit.of(l)}"
}
